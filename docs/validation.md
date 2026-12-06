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
   also holds the version pins (`checkPins`), the committed baked assets to their baseline entries
   in `tools/migration/outputs/` (`committed.py check`, which reads git-lfs pointers as the content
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
| A render gate's name: any of [`parity/gates.md`](parity/gates.md), "The render gates" (`renderBattle`, `rosterSweep`, ...) | That scene gate: the battle gate on every tick, the scenes held to `traces/<trace>.scenes.sha256`, its stills written to `DIR/<task>/frames/` (`--frames`, below) |
| `rosterSweep:<battle>[,...]` | The sweep gate on only those battles of `traces/sweep/` (`rosterSweep:sweep-03,sweep-11`, `-Pcrforge.battles`), each held to its own file, `traces/sweep.scenes/<battle>.sha256`. Not with `--update`, which writes every battle's file and so plays every battle |
| `cues:<name>[,...]` | `:harness:audioReplay -Pcrforge.only=<names>`: those traces' cue logs (`traces/<name>.cues.txt`), or a sweep folder's hashes (`sweep` for `traces/sweep.cues/`, one file a battle); no other trace is played |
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

The sweep's scene hashes are one file per battle, `traces/sweep.scenes/sweep-NN.sha256`, each one
line `<sha256>  sweep-NN.json`, and its `--update` plays every battle. A battle whose file the update
left as it was has given the same scenes twice already, the committed run's and the author's, so the
test step confirms only the battles whose files the diff changes (`rosterSweep:<those battles>`),
unless the diff also changes `traces/sweep/` or the gate's code, when it runs the whole sweep
(`.no-mistakes.yaml`). The sweep's cues are held the same way, one file per battle in
`traces/sweep.cues/` (`cues:sweep` plays all 25, with no window).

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

### Shared result files, and pull requests in flight together

The result files a pull request rewrites are split so that two changes moving different things
rewrite different files, and the second to land merges without a conflict and without a new run
([#222](https://github.com/timtruthful/crforge-render/issues/222)):

| Result | Where | One file per |
|---|---|---|
| The sweep's scene hashes | `traces/sweep.scenes/<battle>.sha256` | sweep battle |
| The sweep's cue hashes | `traces/sweep.cues/<battle>.sha256` | sweep battle |
| The bakes' baseline | `tools/migration/outputs/<bake>.json`, with `baseline.json` for the data version, package and modules every entry was made with | bake |
| A single trace's scene hash and cue log | `traces/<trace>.scenes.sha256`, `traces/<trace>.cues.txt` | trace (as before) |

Each file still holds exactly what its line or entry held, and every gate holds the same values:
`cat traces/sweep.scenes/*` is the old `traces/sweep.scenes.sha256` byte for byte; a run of the
whole sweep still fails on a battle's file that is missing, extra or different; the cue gate's
output prints, beside each battle's hash, the hash of all 25 battles' cues in order, which is the
old single `traces/sweep.cues.sha256` (`f2d8c40b…` when the split was made, unchanged); and
`committed.py check` and `rehearse.py` read the folder as the one baseline they read before.

**What was measured.** Each of the last 39 merges into `main` was replayed onto the commit before
the merge just ahead of it, as if the two had been in flight together (`git merge-tree`,
2026-11-29): 21 would have conflicted (some of them because the later one was built on the earlier,
so the count is an upper bound). By
file: `README.md` and `docs/parity/README.md` 9 each; `traces/sweep.scenes.sha256`,
`traces/roster-battle.scenes.sha256`, `traces/archer-duel.scenes.sha256` and `docs/staging.md` 5
each; `tools/migration/outputs.json`, `docs/parity/gates.md`, `docs/findings/README.md`,
`docs/provenance/README.md` and `Scene.java` 4 each; the effects bake's `effects.json` and
`effects-manifest.json` 2 each; `traces/sweep.cues.sha256` once. The sweep's 25 lines sat next to
each other in one file, so two changes moving different battles collided on neighbouring lines, and
its one cue hash collided on any two changes to the sweep's sound. `outputs.json` held every bake's
entry, so a HUD change and an effects change collided there too (#198 and #199).

**What is not split, and why.**

- **One bake's own output.** Every merge that moved the effects bake's output also changed that
  bake's scripts or lock, so its code sha (`outputs/effects.json`, `code`) moves with every such
  change, whatever the layout of `effects.json`. When two such changes land one after the other,
  the second's committed output was baked from scripts that no longer exist on `main`: it has to be
  baked again from the merged scripts, and `committed.py check` fails until it is. That conflict is
  the real dependency, so `effects.json` and `effects-manifest.json` (git-lfs objects, never merged
  line by line) stay one file each. The same holds for the roster, HUD and sound bakes.
- **The same battle, or the same single trace.** Two changes that move one battle's scenes or
  cues still rewrite the same file, and the second must run that gate's update again on the merged
  code: neither committed value is what the merged code gives.
- **The same entry's same paragraph.** Two changes to one paragraph of one document still meet
  on its line, as they would in any layout: the documents below are laid out so that only this
  case conflicts.

### The documents, and pull requests in flight together

Git merges two changes cleanly only when at least one unchanged line lies between them: two edits
to neighbouring lines, or two lines added at the same place, conflict. The documents every change
touches are laid out so that independent changes touch lines with a blank line between them
([#230](https://github.com/timtruthful/crforge-render/issues/230)):

| Document | Layout |
|---|---|
| The parity lists (`docs/parity/README.md`, `effects.md`, `audio.md`) | One entry a row: its heading, then its state and each column as a paragraph, a blank line between each ([`parity/README.md`](parity/README.md), "Format"). A paragraph that lists many things, such as `3d-forms` and `3d-remaining`, and the 3D section's list of rows and traces, take one paragraph or item a sentence or a group. The summary at the top is one item an area, with no counts the entries already hold |
| The render gates | Listed once, one item a gate in the order of their names, with each gate's trace, in [`parity/gates.md`](parity/gates.md), "The render gates". `README.md`, this page and `.no-mistakes.yaml` point there instead of naming every gate on one line |
| The findings and provenance indexes | One item a file, in the order of the file names, a blank line between each |

`tools/status/status.py` reads the parity entries as it read the table rows: the same 221 rows,
each with the same state and the same issues, when the tables were turned into entries.

**What was measured.** Each merge into `main`, to `08e7cc8` (#243), replayed as above onto the
commit before the merge just ahead of it (`git merge-tree`, then `git diff -U0` of each change to
see what the two met on, 2026-11-29; an upper bound again, as some were built on the one before):

- `docs/parity/README.md`, 10 conflicts: in 8 the two changes edited the same row, most often the
  census row `3d-forms`, whose one cell listed every 3D form, then `camera`, `hand-input` and
  `tower-bars-under-panels` twice each; in the other 2 they edited neighbouring rows only
  (`3d-riders` added at the end of its table beside a change to `3d-migration`; `area-effects`
  beside `3d-forms`). The 3D section's paragraph naming every row (3), the summary paragraph,
  which counted the 3D forms again (1), and the line naming the provenance files (1) met too, each
  in a pair that also met on a row. In the new layout two
  changes to different rows, or to different paragraphs or sentences of one census row, merge;
  two to the same paragraph of a row still meet.
- `docs/parity/gates.md`, 4, and `README.md`, 9 (2 of those on the gates): the lines naming every
  render gate and every committed trace on one line, which each new gate rewrote; they are now one
  list. `README.md`'s others met on its layout block (4), its fork line (2) and its command list
  and build notes.
- `docs/findings/README.md` and `docs/provenance/README.md`, 7 each: items added at the end of the
  index, or edited beside one another.
- **Held on synthetic pairs.** Six pairs of changes made on `main` and on the new layout and
  merged with `git merge-tree` (2026-11-29): edits to the neighbouring rows `3d-migration` and
  `3d-remaining`, to two sentences of `3d-forms`, to `camera`'s two columns, two new findings items
  each placed as its layout places it, edits to the neighbouring findings items `area-scale.md` and
  `aim-angles.md`, and two new render gates. All six conflicted on `main` and merged on the new
  layout.
- What stays shared: `README.md`'s layout block and fork line (the commit the build needs, a real
  dependency), the
  same sentence of one entry, and the lists that are code (`SCENE_GATES` in
  `tools/validate/validate.sh`, `sceneGate` in `harness/build.gradle.kts`), where two new gates
  still add a line each at the same place: a hand resolution, keeping both.

After a rebase, a conflict in a split result file means the two changes moved the same battle or
the same bake: run that gate's `--update`, or the bake and `committed.py write --only <bake>`, on
the rebased branch. A clean merge of different battles' files needs no new run beyond the test
step's, which holds each changed battle's file in a fresh JVM as before. That rests on the two
changes not moving each other's battles once combined; nothing between full validations checks
it, as nothing checked a battle's line a rebase left alone before. The full validation (#175)
plays every battle on the merged code.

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

### What the roster sweep's time goes to

`rosterSweep` writes no PNG. It plays 25 battles, 91,324 ticks in all, makes every tick's scene and
paints, reads back and hashes one tick in eight (11,429 paints), at one refresh a tick
([#185](https://github.com/timtruthful/crforge-render/issues/185), measured 2026-11-28 and -29 on the
same 8 shared cores, load average 4 to 15, so each figure is one run and moves with the load):

- **Where the time went** on `main` (`5d85783`), timed inside the run with a `glFinish` after each
  paint, 888 s in all: painting 546 s, the pixel SHA-256 150 s, each battle's setup (the tables, the
  plugin's bakes) 43 s, the scenes of the unpainted ticks 37 s, the framebuffer read 35 s, the two
  battles' steps 39 s (the shown one 31 s, with the plugin's tick), the comparison of their lines
  6 s, the scenes' hash and the coverage 29 s.
- **Inside the painting**, a Java Flight Recorder profile of two battles: half the painting thread's
  native samples were decoding atlas PNGs (`SceneRenderer.texture`), all through each battle, not
  only at its start. `sweep-01` loaded 63 atlases: 40 distinct ones, 944 MB as RGBA against the 720 MB
  the plugin holds, so it let the least recently drawn go and decoded them again. 8 of the 40 were the
  effects bake's byte-for-byte copies of roster atlases under another name (`fx_chr_..._0.png`),
  227 MB decoded and held twice.
- **The pixel hash did not repeat.** Two runs on `main` gave the same scenes and different pixel
  hashes, `b684ac36…` and `0e1df5ba…`: the deploy-area overlay's fades and hold and a hand card's
  raise read the wall clock, so an offline run's pixels depended on its speed.
- **What changed**, none of it in what the gate holds: the offline clock times those fades, 50 ms a
  tick (`SubTickClock.nanos`); the plugin keeps one texture per atlas content, whatever name it is
  baked under; the sweep held 2 GB of atlases (`crforgerender.atlasMegabytes`, set by the sweep's
  Gradle tasks only; the window and the other gates keep 720 MB; 1 GB since #204, below); the sweep loads the tables once and
  hashes the pixels on another thread, in order, as the other gates do; and its scenes are held battle
  by battle, one line each in `traces/sweep.scenes.sha256` (since #222, one file each in
  `traces/sweep.scenes/`).
- **Before and after**, the gate as the test step runs it:

  | Run | Before (`main` `5d85783`) | After |
  |---|---|---|
  | The whole sweep, the JVM's run (the whole command) | about 935 s (18m13s, with a compile), load 4 to 11 | 686 s (11m43s), load 8 to 11 |
  | Peak resident memory of the run | not measured | 1.73 GB |
  | Two battles, `rosterSweep:sweep-01,sweep-15` (whole command) | not possible: every battle or none | 1m40s |

  The 25 battles' scenes, in order, hash to `ac42a266…` before and after, so the scenes are `main`'s.
  With the fixed clock, four fresh-JVM runs of the whole sweep (the update and its confirming run at
  720 MB held, one at 2 GB, and the last with one texture per atlas content) gave the same pixel
  hash, `f293d1eb…`. Moving the pixel hash and the tables alone did not move the time at load 12
  (about 16.5 min for each of the update's two runs): the cores were busy, so the other thread found
  no free one. Holding more atlases, and each once, is what cut the run, by cutting the decoding.

What was left was mostly painting in software GL (the framebuffer read waits for it), and each
battle's first decode of the atlases it draws: each battle starts a new plugin, so the HUD's and
the arena's atlases were decoded again 25 times.

**Cut further** ([#204](https://github.com/timtruthful/crforge-render/issues/204), measured
2026-11-29 on the same machine, shared with other runs: load average 6 to 13). Wall times move with
the load, so each run also gives the sweep JVM's CPU time (user and system, its llvmpipe threads
among them) and its peak resident memory (`VmHWM`), sampled every 2 s:

- **What changed**, none of it in what the gate holds:
  - The sweep's plugins share one `CrForgeRenderPlugin.Kept`: the bakes' tables (roster, HUD,
    effects, 3D actors, arena), parsed once, the art read from the bake, and one set of atlases,
    which belong to the GL context and outlive the plugins. Every table field is final; outside its
    parser the plugin writes none of their collections or arrays, and the three it could reach
    (`Roster.rows`, a parsed file's maps, `EffectTable.owners`) are now held unmodifiable in their
    order (`ScArtTest`, `EffectTableTest`). The window and the single-replay gates still make their
    own each battle.
  - On the seven ticks in eight it does not paint, the sweep tells the host the tick's refresh, which
    makes its scene, but no longer binds and clears the framebuffer: the plugin draws nothing then.
  - A painted tick is read back just before the next painted one is cleared (or at the battle's
    end), not at once, after a `glFlush`: llvmpipe draws it on its own threads while the ticks
    between are stepped and their scenes made. Nothing else draws into the framebuffer in between,
    and the reads go to the hash in the same order.
  - The sweep holds 1 GB of atlases (it held 2 GB). Kept across battles, 2 GB stayed full for the
    whole run.
- **Before and after**, the whole sweep:

  | Run | `main` (`df48732`) | Shared, 2 GB held | Shared, 1 GB held (this) |
  |---|---|---|---|
  | The JVM's run (the whole command) | 618 s (11m35s), load 9 to 7 | 444 s (8m59s), load 7 to 9 | 479 s (8m12s), load 6 to 13 |
  | The JVM's CPU time | 1,858 s | 1,794 s | 1,823 s |
  | Peak resident memory | 1.91 GB | 3.35 GB | 2.26 GB |
  | Atlases decoded | not counted | 179 (2,969 MB as RGBA) | 203 (3,410 MB as RGBA) |

  All three gave the 25 battles' scenes in order `b74f859d…` and the pixel hash `8a86f8b1…`, so
  the scenes and the pixels are `main`'s; each battle's line was the same. (`main` itself failed
  the gate on `sweep-03`, whose committed line #218 left behind; #220's update of the sweep's lines
  rewrote it.)
- **What the time went to.** The CPU time hardly moved, about 2 percent: the decodes saved are a
  small part of the work. The run's time fell about a fifth because llvmpipe now draws a paint while
  the next ticks run, which needs free cores; on a busy machine the gain is smaller. The sweep
  reports its atlases decoded in `summary.txt`.

What is left is painting itself, in software GL. Options not done, and why:

- Reading the framebuffer through a pixel buffer object would need a GL 3 context; the read is
  already deferred to the next paint, by which time llvmpipe has drawn it, so it would gain little.
- Sharding the battles across JVMs is faster on idle cores only: each JVM holds its own tables,
  atlases and llvmpipe threads, and this machine's cores are shared.
- Painting fewer ticks than one in eight would weaken what the gate proves.
- Changing the pixel hash from SHA-256 (no SHA instructions on this CPU) would change the value
  reported; it runs on its own thread already.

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
  name `version.properties` gives (today `clash-royale-cdn-17.456.261206.xapk`, which `tools/migration/cdn_package.py` assembles from the CDN: [`migration.md`](migration.md), step 2). It never fetches the
  package; put it, or a symlink to it, in `$CRFORGE_HOME/assets-src/` once per machine:

  ```
  mkdir -p ~/.local/share/crforge-render/assets-src
  ln -s "<checkout>/assets-src/clash-royale-cdn-17.456.261206.xapk" ~/.local/share/crforge-render/assets-src/
  ```

Before any gate it exits 1, naming the missing input and how to supply it. The tables default to
the committed `tables/<dataVersion>`, or `CRFORGE_TABLES`.

The JDK and the fork are per-user too, so neither the script nor the `test` command in
`.no-mistakes.yaml` names a user or a home path; both expand `$HOME` at run time, and a `JAVA_HOME`
or `CRFORGE_FORK` that is already set wins:

- **The JDK.** `JAVA_HOME` defaults to `$HOME/tools/jdk-21.0.12.1+1`.
- **The fork.** `CRFORGE_FORK` defaults to `$CRFORGE_HOME/fork` (the `test` command spells it
  `${XDG_DATA_HOME:-$HOME/.local/share}/crforge-render/fork`, the same place unless
  `CRFORGE_HOME` is set). A no-mistakes run works in a worktree under `~/.no-mistakes/worktrees/`, where `settings.gradle.kts`'s own default,
  the sibling `../crforge-fork`, is not the fork, so point that path at the fork checkout once per
  machine, the way `assets-src/` is:

  ```
  mkdir -p ~/.local/share/crforge-render
  ln -s "<fork checkout>" ~/.local/share/crforge-render/fork
  ```

`ORG_GRADLE_PROJECT_crforge.*` environment variables do not work, because gradlew's `sh` drops
dotted names; that is why the script takes `CRFORGE_PYTHON` and `CRFORGE_XAPK`.

## The staging branch, retired

Until 2026-11-28, pull requests went to a `staging` branch with the unit tests only, and staging ran
the full validation (`tools/staging/validate.sh`, now `tools/validate/validate.sh full`) for each
batch before one pull request took the batch into `main`. Batch 5
([#174](https://github.com/timtruthful/crforge-render/pull/174)) was the last. The branch is kept as
it is and takes no new work; its validation gate is gone from `.no-mistakes.yaml`. Findings and
provenance written before then say "staging" for that flow.
