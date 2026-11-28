# Validation: how changes reach main

Every change goes to `main` in its own pull request, through no-mistakes, and is validated once: in
that run's test step, for what the change itself touches. Regenerating everything else is pending
work, done on demand ([#175](https://github.com/timtruthful/crforge-render/issues/175)).

## One pull request, one validation

`.no-mistakes.yaml` sets `pr.base_branch: main`, so `no-mistakes axi run` rebases onto `main`,
reviews the diff from `main` (each review also against [`vision.md`](../vision.md)) and opens the
pull request into `main`. The `Closes #N` lines of its body close issues when it merges.

Its test step is the change's one validation:

1. **The unit tests**, always:
   `./gradlew --no-daemon --console=plain :plugin:test :audio:test :harness:test`. `:harness:test`
   also holds the version pins (`checkPins`), the committed baked assets to
   `tools/migration/outputs.json` (`committed.py check`, which reads git-lfs pointers as the content
   they name), the migration and status tools' own tests, and plays every committed trace on the
   battle core with the host's tick path, twice, for W-20's battle and repeat gates
   ([`parity/gates.md`](parity/gates.md)).
2. **The gates the change touches, and no others,** run by
   [`tools/validate/validate.sh`](../tools/validate/validate.sh), one Gradle job at a time. The test
   step works out from the diff and the pull request's intent which scene gates, cue logs, bakes
   and `sim` the change touches (the rule is in `.no-mistakes.yaml`, `test.instructions`), runs each
   once in a fresh JVM against its committed value, and looks at the stills.

```
tools/validate/validate.sh [--update] [--out DIR] [--frames SPEC] ITEM...
```

| Item | What it runs |
|---|---|
| `renderSlice`, `renderBattle`, `rosterSweep`, `renderActor`, `renderForms3d`, `renderRandom3d`, `renderSequences3d`, `renderWings3d`, `renderShield3d`, `renderProps3d`, `renderHeroes3d` | That scene gate: the battle gate on every tick, the scenes held to `traces/<trace>.scenes.sha256`, its stills written to `DIR/<task>/frames/` (`--frames`, below) |
| `cues:<name>[,...]` | `:harness:audioReplay -Pcrforge.only=<names>`: those traces' cue logs (`traces/<name>.cues.txt`), or a sweep folder's hash (`sweep` for `traces/sweep.cues.sha256`); no other trace is played |
| `sim` | `:harness:simTraces` twice, in fresh JVMs; the two files must be equal |
| `bake:<bake>[,...]` | `rehearse.py --only`: those bakes must reproduce their committed baseline entry. Needs the raw package (below) |
| `full` | The full validation (below) |

Without `--update` a gate runs once and must give the committed value. With `--update` it writes
the value (`-Pcrforge.updateGolden`) and then runs again without the flag in a fresh JVM. A scene
gate's two runs are one Gradle invocation, `:harness:<gate>Update :harness:<gate>`, each task in its
own fresh JVM, so the build is configured and checked up to date once instead of twice.

A scene gate paints, reads back and hashes every refresh of its battle, but writes as PNG only the
refreshes `--frames` names (`-Pcrforge.frames`): by default `every:10`, each tenth tick at its last
refresh, the whole tick as a still, and `all`, every refresh, under `full`, since
`tools/render/make_*.py` read every refresh. `SPEC` is `all`, `none`, or a comma list of `every:N`
and tick numbers (`every:10,215,216` adds the ticks a change is about). What is written changes
nothing a gate holds or reports: the scenes, their hash, the pixel hash and the summary are the
same, and each still kept is byte for byte the one a full run writes (measured below).

### What the author runs, and what the pull request commits

While working, run only the small checks the change needs: its unit tests, and the one or two gates
it touches. A change meant to alter a battle's scenes or sound runs
`tools/validate/validate.sh --update <its gates>` once, looks at the frames, and commits the
rewritten hash or cue log. The pull request's test step then holds that value in a fresh JVM: the
author's run and the test step's are the two runs that hold the output the same twice, so neither
side repeats the other's work. Do not run `full`, or regenerate `docs/renders/`, before or after
the pull request.

A pull request updates the committed hash or cue log **only of the gates it touches**. Updating a
touched gate also brings in any older change that had left it outdated; say so in the pull request,
and take it off #175's list. **Anything else the change makes outdated is not rerun:** a scene hash,
cue log, render or clip under `docs/renders/` whose battle the change alters but does not intend to
show. The pull request names each one in its body and in a comment on #175, so that `main` may hold
outdated values, but each is recorded. A change to shared drawing code that would move every
battle's scenes names every scene gate it moves.

**A change that moves a bake's output commits it.** The renderer loads the art and sound committed
under `plugin/baked/` and `audio/baked/` (git-lfs), not a build-time bake. A change to a bake's
scripts or lock, or one that adds what a bake covers, runs that bake's Gradle task (which
regenerates its committed folder in place), then `python3 -I tools/migration/committed.py write
--only <bake>` for its baseline entry, and commits both, with the LFS objects pushed
(`git lfs push origin <branch>`) before the pull request, since no-mistakes does not upload them.
`committed.py check` fails a pull request whose bake's scripts or lock moved without its committed
output; the test step holds the bake to reproduce it (`bake:<bake>`).

### The status report

`python3 -I tools/status/status.py` (rows by state, open issues by milestone and label, the link
checks; [`map.md`](map.md)) is optional per pull request: run it, and put its output in the body,
when a change adds, closes or relinks issues or parity rows. `full` prints it too, and it can be run
on demand at any time. Each pull request's own `Closes #N` lines close its issues when it merges, so
no batch pull request is needed to carry them.

## The full validation, on demand

`tools/validate/validate.sh full` runs everything, one job at a time, for #175 or a release
([`release.md`](release.md)), when the captain asks or at the end; never for a single change:

- `pins.py check`: the package, the tables and the fork are the version `version.properties` names
  ([`migration.md`](migration.md), "What pins a version");
- `rehearse.py --refresh`: every bake but the 3D bake reproduces its committed baseline entry, or
  has its entry rewritten when its scripts or lock changed (about 9 minutes, at most about 0.9 GB);
  then `committed.py check`;
- every scene gate, `sim`, and the cue gate on every trace;
- last, the status report, saved as `DIR/status.md`.

With `--update` (`validate.sh --update full`) it regenerates every scene hash and cue log, then
confirms each in a fresh JVM: the regeneration #175 tracks. Review and commit what it rewrote. The
renders and clips under `docs/renders/` are made from the frames by `tools/render/make_*.py`; #175
regenerates them too.

The scene gates are the slow part: each paints, reads back and hashes every refresh of its battle
(three a tick). In the staging run of 2026-11-14, when each also wrote every refresh, a scene gate
run took 4 to 12 minutes, about 1.9 hours for the update and confirm runs of the eight gates there
were then, against about 25 seconds for each `simTraces` run and for the cue gate on every trace.

### What a scene gate's time goes to

Measured on `renderSlice` (641 ticks, 1923 refreshes, 720x1280, software GL) on 2026-11-28, with
three other workers building on the same 8 cores (load average 7 to 14), so each figure is one run
and moves with the load ([#176](https://github.com/timtruthful/crforge-render/issues/176)):

- **Where the time went** when every refresh was written, timed inside the run with a `glFinish`
  before each read: PNG encoding 252 s (`PixmapIO.writePNG`, compression 1), the pixel SHA-256 32 s,
  painting 73 s (34 s issuing the frame, 40 s for software GL to finish it), the framebuffer read
  7 s, the battle's steps 2 s. Painting is a fifth of the run; writing the PNGs is two thirds.
- **What changed:** the single-trace gates write the stills `--frames` names, and the pixel hash
  and the PNG encoding run on other threads while the next refreshes are painted (one thread
  hashes, in order; two encode).
- **Before and after**, the JVM's run (Gradle's own part, about 15 s when nothing is to compile, is
  apart), at a load average of 12 to 16:

  | Run | Before (`main` `7c329ba`) | After |
  |---|---|---|
  | The gate as the test step runs it (`every:10` after; 65 stills) | 364 s (whole command 396 s) | 88 s (104 s) |
  | `--frames all`, every refresh written (`full`, #175) | 364 s | 191 s |
  | `--update`, update then confirm | two Gradle invocations, each a run like the first row (not timed) | one invocation, both runs: 182 s, with a compile |

  The scenes, the scene hash, the pixel hash and `summary.txt` were the same in every run; the 65
  stills of the `every:10` run and all 1923 frames of the `all` runs were byte for byte `main`'s.
- **Gradle's locks:** an `--info` run of the gate logged no wait for a lock, and Gradle's part of a
  run with nothing to compile was about 15 s, so lock waits cost these runs little or nothing. The
  figure that suggested them, 7m42s of wall time against 1m21s of user CPU for `:harness:test
  --tests AudioReplayTest`, is not evidence of waiting if it was taken on `./gradlew`: that leaves
  out the CPU of the JVMs Gradle forks (timed that way here, a 6m44s render showed 3 s of user CPU).
  How it was taken is not recorded, so that run's gap stays unexplained; the shared cores' load
  (average 7 to 16 during these runs) is the slowing seen here.

What is left of a gate's time is painting in software GL (about 73 s of `renderSlice`), which every
refresh still needs for the pixel hash.

`rosterSweep` is unchanged: it writes no PNG, and plays 25 battles of about 90,000 ticks in all,
making every tick's scene and painting, reading back and hashing one tick in eight. Its run took
1127 s on 2026-11-28 (load 10 to 13). Hashing its pixels on another thread, as the other gates now
do, gave 1036 s, within what the load moves, and another pixel hash with the same scenes: the plugin
reads the wall clock for some of what it paints (the deploy-area overlay's fade and the hand card's
raise, `System.nanoTime`), so whether the sweep's pixel hash is the same from run to run on `main`
is not established, and the sweep was left as it was. Where its time goes, and that question, are
[#185](https://github.com/timtruthful/crforge-render/issues/185).

## The bake's Python and the raw package

Only `bake:` items and `full` need them. The script passes them to every Gradle call as
`-Pcrforge.python` and `-Pcrforge.xapk`, so it runs in a disposable worktree that holds neither.
Both live in a per-user home that outlives the worktrees: `$CRFORGE_HOME`, by default
`${XDG_DATA_HOME:-$HOME/.local/share}/crforge-render`.

- **The Python.** Unless `CRFORGE_PYTHON` is set, the script makes the venv itself, the way `run.sh`
  makes `build/bake-venv`: with uv if there is one (on `PATH` or `~/.local/bin/uv`), else
  `python3 -m venv` and pip, from `tools/bake/requirements.txt` and `requirements-3d.txt`, into
  `$CRFORGE_HOME/bake-venv/<first 12 hex of the two files' sha256>/`, so a pin change makes a new
  venv. It writes `.complete` there last, and reuses the venv only when that marker is present and
  the Python imports `texture2ddecoder`, `PIL`, `zstandard`, `flatbuffers`, `numpy` and `orjson`.
- **The package.** Unless `CRFORGE_XAPK` is set, the script takes the first of
  `<repo>/assets-src/<package>` and `$CRFORGE_HOME/assets-src/<package>`, where `<package>` is the
  name `version.properties` gives (today `Clash Royale_160635007.xapk`). It never fetches the
  package; put it, or a symlink to it, in `$CRFORGE_HOME/assets-src/` once per machine:

  ```
  mkdir -p ~/.local/share/crforge-render/assets-src
  ln -s "<checkout>/assets-src/Clash Royale_160635007.xapk" ~/.local/share/crforge-render/assets-src/
  ```

Before any gate it exits 1, naming the missing input and how to supply it. The tables default to
the committed `tables/<dataVersion>`, or `CRFORGE_TABLES`; JDK and fork default to
`/home/user/tools/jdk-21.0.12.1+1` and `/home/user/firstmate/projects/crforge-fork` unless
`JAVA_HOME` and `CRFORGE_FORK` are set. `ORG_GRADLE_PROJECT_crforge.*` environment variables do not
work, because gradlew's `sh` drops dotted names; that is why the script takes `CRFORGE_PYTHON` and
`CRFORGE_XAPK`.

## The staging branch, retired

Until 2026-11-28, pull requests went to a `staging` branch with the unit tests only, and staging ran
the full validation (`tools/staging/validate.sh`, now `tools/validate/validate.sh full`) for each
batch before one pull request took the batch into `main`. Batch 5
([#174](https://github.com/timtruthful/crforge-render/pull/174)) was the last. The branch is kept as
it is and takes no new work; its validation gate is gone from `.no-mistakes.yaml`. Findings and
provenance written before then say "staging" for that flow.
