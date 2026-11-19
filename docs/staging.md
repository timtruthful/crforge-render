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

It does not bake, render, open a viewer, or check or regenerate scene hashes. `:harness:test` does
hold the committed baked assets to `tools/migration/outputs.json` (`committed.py check`, which reads
git-lfs pointers as the content they name, so a run worktree needs no LFS download for it). `:harness:test` does
play every committed trace on the battle core, with no window and no art, to hold W-20's battle and
repeat gates ([`parity/gates.md`](parity/gates.md)); it needs the game tables. A PR does not commit
`traces/*.scenes.sha256`: only staging regenerates them. On green, the PR merges to `staging`.

**A PR that adds or moves baked assets commits them.** The renderer loads the art and sound
committed under `plugin/baked/` and `audio/baked/` (git-lfs), not a build-time bake, so a change to
a bake's scripts or lock, or one that adds what a bake covers, runs that bake's Gradle task (which
regenerates its committed folder in place), then `python3 -I tools/migration/committed.py write
--only <bake>` for its baseline entry, and commits both. That bake may be run in the PR for this; the
renders and scene hashes stay staging's. `committed.py check` fails a PR whose bake's scripts or lock
moved without its committed output. Staging then holds the bake to reproduce the committed bytes.

## 2. Staging: the full validation

Staging runs one full validation at a time, one Gradle job at a time
([`tools/staging/validate.sh`](../tools/staging/validate.sh)). It first holds the version inputs to
`version.properties` and the bakes' output to its committed baseline
([`migration.md`](migration.md), "What pins a version"):

```
python3 -I tools/migration/pins.py check --xapk <package> --tables <tables> --fork <fork>
python3 -I tools/migration/rehearse.py --xapk <package> --python <bake python> --scratch <dir>/rehearse --refresh
```

The first refuses a package that is not the content `version.properties` names, client-bound files
that are not `package.lock.json`'s, and tables or a fork for another version. The second runs the
roster, HUD, effects and sound bakes into scratch, one at a time (about 9 minutes, at most about
0.9 GB), and holds each to `tools/migration/outputs.json` file by file. A bake whose scripts, lock
and pinned modules are unchanged must reproduce its entry, or the gate fails: the pipeline does not
reproduce. A bake whose scripts or lock changed has its entry rewritten and each moved file listed
in the log, so a pull request that moves a bake's output needs no bake of its own: its output is
reviewed here, in `outputs.json`'s diff. Then `committed.py check` holds the committed baked
folders to that baseline, so what was just reproduced is what a clone loads. The 3D bake is not held yet (`3d-migration` in
[`parity/README.md`](parity/README.md)).

Then, for each scene gate, it regenerates the hash, then confirms it in a fresh JVM without the
flag:

```
./gradlew --no-daemon --console=plain :harness:renderSlice  -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderSlice  -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderBattle -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderBattle -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:rosterSweep  -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:rosterSweep  -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderActor  -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderActor  -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderForms3d -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderForms3d -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderRandom3d -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderRandom3d -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderSequences3d -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderSequences3d -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderWings3d -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderWings3d -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderShield3d -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderShield3d -Pcrforge.renderOut=<dir>
./gradlew --no-daemon --console=plain :harness:renderProps3d -Pcrforge.renderOut=<dir> -Pcrforge.updateGolden
./gradlew --no-daemon --console=plain :harness:renderProps3d -Pcrforge.renderOut=<dir>
```

then every committed trace's simulation trace, twice, in fresh JVMs; the two files must be equal
(W-20 gate 2 on the simulation, [`parity/gates.md`](parity/gates.md)):

```
./gradlew --no-daemon --console=plain :harness:simTraces -Pcrforge.simOut=<dir>/sim-1.txt
./gradlew --no-daemon --console=plain :harness:simTraces -Pcrforge.simOut=<dir>/sim-2.txt
```

then the sound cue gate, which holds every trace to its committed log (a new trace's cue log is committed with it):

```
./gradlew --no-daemon --console=plain :harness:audioReplay
```

and last, where the renderer stands ([`map.md`](map.md)), printed and saved as `<dir>/status.md`:

```
python3 -I tools/status/status.py
```

It counts the parity rows by state and the open issues by milestone and label, lists the open
issues a commit on staging closes, and checks that every open fidelity issue (label `gaps`) and its
parity row name each other and that every open issue has a milestone. It is a report, not a gate:
what it finds does not fail the validation. It reads the issues through `gh`; without `gh` it says
so and reports the parity rows alone.

The renders, traces and cue gate read the committed art, sound and tables, so the run worktree needs
its git-lfs files downloaded. The pins check and the rehearsal need the raw package and the bake's
Python (below).
Review the regenerated `traces/*.scenes.sha256`, any new `traces/*.cues.txt` and a refreshed
`tools/migration/outputs.json`, and commit them on `staging`.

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

The PR into main carries the validation's `status.md` in its body, or the output of
`python3 -I tools/status/status.py` run again on the staging snapshot if issues changed since. Its
`Closes #N` lines are what close, at the merge, the issues the batch fixed. GitHub closes an issue
only when its closing line reaches main, and the PRs into main have been squash-merged, so the
staging commits' own `Closes #N` lines never reach it: issue #28, fixed in the first batch, stayed
open until the second batch's PR into main named it.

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

## The bake's Python and the raw package

The script passes the bake's Python and the raw package to every Gradle call as
`-Pcrforge.python` and `-Pcrforge.xapk`, so it runs unattended in a disposable run worktree, which
holds neither. Both live in a per-user home that outlives the worktrees: `$CRFORGE_HOME`, by
default `${XDG_DATA_HOME:-$HOME/.local/share}/crforge-render`.

- **The Python.** Unless `CRFORGE_PYTHON` is set, the script makes the venv itself, the way
  `run.sh` makes `build/bake-venv`: with uv if there is one (on `PATH` or `~/.local/bin/uv`), else
  `python3 -m venv` and pip, from `tools/bake/requirements.txt` and `requirements-3d.txt`, into
  `$CRFORGE_HOME/bake-venv/<first 12 hex of the two files' sha256>/`. Naming the directory by the
  pins means a pin change makes a new venv instead of reusing one with the old pins. It writes
  `.complete` there last, and reuses the venv only when that marker is present and the Python
  imports `texture2ddecoder`, `PIL`, `zstandard`, `flatbuffers`, `numpy` and `orjson`; otherwise it installs again. The first run, and
  each pin change, installs (seconds with uv's cache; the network otherwise).
- **The package.** Unless `CRFORGE_XAPK` is set, the script takes the first of
  `<repo>/assets-src/<package>` (a full checkout) and `$CRFORGE_HOME/assets-src/<package>`, where
  `<package>` is the name `version.properties` gives (today `Clash Royale_160635007.xapk`). It never fetches the package; put it, or a
  symlink to it, in `$CRFORGE_HOME/assets-src/` once per machine:

  ```
  mkdir -p ~/.local/share/crforge-render/assets-src
  ln -s "<checkout>/assets-src/Clash Royale_160635007.xapk" ~/.local/share/crforge-render/assets-src/
  ```

The tables default to the committed `tables/<dataVersion>`, or `CRFORGE_TABLES`.

Before any gate it exits 1, naming the missing input and how to supply it, if there is no package,
`CRFORGE_XAPK` is not a file, `CRFORGE_PYTHON` is set but is not executable or cannot import the
six modules, or the venv cannot be made. It prints the Python and package it chose before the
first Gradle call. This resolution was checked against a stub `gradlew` (every path above, including
a failed install); its first full live use is the next staging batch.

`ORG_GRADLE_PROJECT_crforge.*` environment variables do not work, because gradlew's `sh` drops
dotted names; that is why the script takes `CRFORGE_PYTHON` and `CRFORGE_XAPK`.
