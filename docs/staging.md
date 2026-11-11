# Staging: how changes reach main

Render checks are heavy and memory-hungry, so they run once, on a `staging` branch, instead of on
every pull request and every fix round.

## 1. Pull request to `staging`: the light run

Feature PRs target `staging` by default: `.no-mistakes.yaml` sets `pr.base_branch: staging`, so a
plain `no-mistakes axi run` rebases onto `staging`, reviews only the diff from `staging`, and opens
the PR against it. Its test step runs the unit tests only:

```
./gradlew --no-daemon --console=plain :plugin:test :audio:test :harness:test
```

It does not bake, render, open a viewer, or check or regenerate scene hashes. A PR does not commit
`traces/*.scenes.sha256`: only staging regenerates them. On green, the PR merges to `staging`.

## 2. Staging: the full validation

Staging runs one full validation at a time, one Gradle job at a time
([`tools/staging/validate.sh`](../tools/staging/validate.sh)). For each scene gate it regenerates
the hash, then confirms it in a fresh JVM without the flag:

```
./gradlew --no-daemon --console=plain :harness:renderSlice  -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderSlice  -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderBattle -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderBattle -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:rosterSweep  -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:rosterSweep  -Pcrforge.renderOut=<dir>
```

then the sound cue gate:

```
./gradlew --no-daemon --console=plain :harness:audioReplay
```

These need what the README's "Build and run" lists: the fork, the raw package, the bake's Python
and the game tables. Review the regenerated `traces/*.scenes.sha256` and commit them on `staging`.

## 3. Staging to main

Green staging merges to main, with no-mistakes' full run, which names main explicitly:

```
no-mistakes axi run --base-branch main --intent "..."
```

`--base-branch` overrides `pr.base_branch` for that run only, so it rebases onto, reviews against and
opens its PR into `main`. The full run is review plus the same unit tests, then the staging
validation above as a command gate. That gate is a deliberate no-op on a task branch, so
the staging-to-main run does not validate again: the full validation is run locally on the staging
snapshot by the staging task (`CRFORGE_STAGING_FORCE=1`), and its green log is what a PR into main
cites.

## How no-mistakes runs both

no-mistakes reads `.no-mistakes.yaml` only from main, so the feature-to-staging run and the
staging-to-main run use the same file:

- `pr.base_branch: staging` makes `staging` the base of every run that does not pass
  `--base-branch`. This needs no-mistakes 1.86 or later: 1.84 and 1.85 use it for the rebase and
  the PR but still scope the review diff against `main`, so a review there also sees every change
  staging holds ahead of main (fixed upstream in no-mistakes #1267).
- `commands.test` is the unit-test command above, and `test.instructions` keep the test agent to
  it on every branch.
- The `staging-validation` gate (`after: test`) runs `tools/staging/validate.sh` on every run. The
  script finds the branch with `git rev-parse --abbrev-ref HEAD`; in a detached run worktree it
  falls back to `$NO_MISTAKES_BRANCH`, then to whether `HEAD` is the tip of `staging` or
  `origin/staging`. On any branch but `staging` it exits 0 at once; `CRFORGE_STAGING_FORCE=1`
  runs it anyway. The gate stays a no-op on every other branch, including the staging-to-main
  run from a task branch; its pass there is not a second validation. The full validation is run
  locally on the staging snapshot (`CRFORGE_STAGING_FORCE=1`) and its green log is what a PR into
  main cites.
- On staging, each failing gate becomes a finding naming its trace, printed to stderr, and the
  script exits non-zero. no-mistakes 1.84 judges the gate by its exit code and hands its output to
  the fixing agent. It sets no `$NO_MISTAKES_FINDINGS_FILE`; if a later version does, the script
  also writes the findings there as `{"findings": [{"id", "severity", "file", "description"}]}`,
  with stable ids such as `staging-roster-battle-renderBattle-confirm`.
- no-mistakes 1.84 loads `commands` and `gates` from the default branch's `.no-mistakes.yaml` by
  default ("repo commands/agent loaded from default branch, not pushed branch"); no operator
  setting is needed. `allow_repo_commands` would instead honour the pushed branch's copy, and is
  not wanted here.

JDK and fork default to `/home/user/tools/jdk-21.0.12.1+1` and
`/home/user/firstmate/projects/crforge-fork` unless `JAVA_HOME` and `CRFORGE_FORK` are set.

The script passes the bake's Python and the raw package to every Gradle call as
`-Pcrforge.python` and `-Pcrforge.xapk`. `CRFORGE_PYTHON` defaults to
`/home/user/firstmate/data/crv-staging-1/bake-venv/bin/python` (a venv with
`tools/bake/requirements.txt`) and `CRFORGE_XAPK` to
`/home/user/firstmate/projects/crforge-render/assets-src/Clash Royale_160635007.xapk`. Before any
gate it exits 1 naming the missing input and how to supply it, if the Python is not executable or
cannot import `texture2ddecoder`, `PIL` and `zstandard`, or the package is not a file.
`ORG_GRADLE_PROJECT_crforge.*` environment variables do not work, because gradlew's `sh` drops
dotted names; that is why the script takes `CRFORGE_PYTHON` and `CRFORGE_XAPK`.
