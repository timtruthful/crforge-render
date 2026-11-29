# Parity and determinism gates (W-20)

W-20 holds two promises from the first slice: the battle is the same with the plugin attached as
with none (principle 1, "100% parity with the simulation"), and the same trace gives the same output
run to run (principle 2, "Tick-perfect and deterministic"). This page lists every gate that holds
them today, where each runs, and what none of them proves yet. Provenance: `w20-gates` in
[`../provenance/w20-gates.md`](../provenance/w20-gates.md).

"Every committed trace" means `traces/*.json` and every `traces/<folder>/*.json`: today the traces
of the render gates below, and the 25 sweep battles. `SimTracesTest`, `:harness:simTraces` and
`audioReplay` enumerate `traces/` themselves, so they pick up any new trace. The render gates are
named trace by trace in `tools/validate/validate.sh` (`SCENE_GATES`), so a new top-level trace is
not plugin-gated until it is added there and to [the list below](#the-render-gates).

## What "the same battle" means

Each gate compares the battle with presentation attached against the same replay played alone, in
step, on tick 0 and after every step ([`Lockstep`](../../harness/src/main/java/crforgerender/harness/Lockstep.java)).
The compared value is crforge's own conformance observation of the battle
(`SmokeObserver`, in the fork's `conformance/src/main/java/org/crforge/conformance/`,
terminal-aware schema `crforge.native-battle-smoke.v2`), written as crforge's conformance run writes
it, one line of sorted-key JSON a tick
([`SimTrace`](../../harness/src/main/java/crforgerender/harness/SimTrace.java)). The two lines must be
the same bytes: the tick, the battle stream's RNG state, the match's end state and timer, every live
entity's id, side and position, and each character's row, state and hit points, each side's elixir,
hand, queue and refill cooldown, and the battle's stop predicate. Both battles must also stop on the
same step. The shown battle's lines, hashed, are its **simulation trace**.

## The gates

| Gate | W-20 | Attached to the shown battle | Traces | Where it runs | Rendering |
|---|---|---|---|---|---|
| `SimTracesTest`, the battle half | 1 | The host's tick path ([`HostTicks`](../../harness/src/main/java/org/crforge/desktop/presentation/HostTicks.java)): the world observer and step listener, and each tick's `TickFrame` built and handed on | Every committed trace | `:harness:test`, every PR | None. Needs the game tables; skipped, and reported as skipped, without them |
| `SimTracesTest`, the repeat half | 2 (simulation) | As above | Every committed trace | `:harness:test`, every PR | None |
| `SimTracesTest`, the gate's own tests | 1 | A step listener that draws from the battle's RNG; a shown battle stepped ahead | The first committed trace | `:harness:test`, every PR | None |
| `:harness:simTraces`, twice | 1 and 2 (simulation) | As `SimTracesTest` | Every committed trace | `tools/validate/validate.sh sim`: two fresh JVMs, whose hash files must be equal. A PR that touches a trace or the battle gate; the full validation | None |
| Every render gate ([below](#the-render-gates)) | 1 | The plugin itself, through crforge's real `PresentationHost`, painting | Each gate's own trace (below): every committed trace | A PR, for the gates it touches; the full validation, for all | Yes: GL, the bake (a gate marked 3D below, the 3D bake too) |
| The same gates, scene hash | 2 (presentation) | The plugin | Every committed trace; the sweep's hashes are one file per battle (`traces/sweep.scenes/`) | A PR, for the gates it touches: the author's `--update` run, then its test step's in a fresh JVM (for the sweep, the battles whose files the PR changed: an update plays every battle, so a file it left unchanged was given twice). The full validation, for all | Yes |
| `audioReplay` | 1, and 2 (sound) | The plugin's sound (`BattleAudio`) through the host's tick path | Every committed trace; `-Pcrforge.only` names some | A PR, for the cue logs it touches (`cues:<trace>`); the full validation, for all | No; needs the sound bake |
| Pixels and PCM | 3 | — | — | Reported only | `pixel-determinism`, `audio-pcm-determinism`: tracked gaps |

## The render gates

One item a gate, in the order of their task names, each with its trace (`harness/build.gradle.kts`,
`sceneGate`; `tools/validate/validate.sh`, `SCENE_GATES`). Each holds its scenes to
`traces/<trace>.scenes.sha256` beside its trace. A new gate takes its place in this order, so two
new gates in flight together rarely meet on one line.

- `renderActor`: `traces/minion-giant.json`, the MinionGiant battle, the first 3D actor. 3D.

- `renderBattle`: `traces/roster-battle.json`, the multi-unit battle.

- `renderCardPlays`: `traces/card-plays.json`, both sides' Lightning and a Mirror repeating one, their spell effects.

- `renderDarkPrince3d`: `traces/3d-darkprince.json`, the battle of the hero Dark Prince, on foot and its rhino after its ability, which gets it off its rhino. 3D.

- `renderForms3d`: `traces/3d-forms.json`, the battle of the 3D forms that followed the first. 3D.

- `renderHeroes3d`: `traces/3d-heroes.json`, the battle of the hero Electro Wizard, the hero Elite Archer and the hero Mega Minion. 3D.

- `renderProps3d`: `traces/3d-props.json`, the battle of the evolved Angry Barbarians and the hero Barbarian Barrel, whose states are ASM `Selector`s on `PropState`, the value the battle sets. 3D.

- `renderRandom3d`: `traces/3d-random.json`, the battle of the Ronin and the hero Goblins, whose attacks are ASM `Random` states. 3D.

- `renderSequences3d`: `traces/3d-sequences.json`, the battle of the hero Berserker and the hero Bowler, whose attacks the battle's attack sequence index picks. 3D.

- `renderShield3d`: `traces/3d-shield.json`, the battle of the hero Knight, whose states are ASM `Selector`s on `EquipState`, with and without its shield. 3D.

- `renderSlice`: `traces/archer-duel.json`, the Archer duel.

- `renderWings3d`: `traces/3d-wings.json`, the battle of the hero Wizard on the ground, whose wings are effect materials. 3D.

- `rosterSweep`: `traces/sweep/`, the 25 sweep battles, every roster trace, its scene hashes one file a battle (`traces/sweep.scenes/<battle>.sha256`).

"3D" marks a gate that needs the 3D bake as well as the others.

Every pull request runs the rows of `:harness:test`, and of the others only those it touches
([`../validation.md`](../validation.md)). The full validation runs all of them, on demand
([#175](https://github.com/timtruthful/crforge-render/issues/175)).

## What remains unproven

Each is also a row of [`README.md`](README.md) or [`audio.md`](audio.md).

- **New traces are not plugin-gated automatically.** The render gates name traces in
  `tools/validate/validate.sh`; a new top-level trace is not played with the plugin attached until it
  is added there.
- **Main may hold outdated values.** A pull request runs only the gates it touches, so a scene hash
  or cue log another change moved without touching it can be outdated on `main` until the full
  validation regenerates it. Each such value is named on
  [#175](https://github.com/timtruthful/crforge-render/issues/175); until then its gate would fail.
- **Not every simulator field.** The comparison reads the conformance schema's fields only. A
  change to state outside them (a buff's timer, a projectile's target, a pathfinding cache) is caught
  only once it moves something the schema reads. This is the same bound crforge's own conformance
  runs have.
- **Not crforge's conformance suite.** The gates play this repository's committed replays. crforge's
  reference scenarios (`ReplaySmokeRun`, `ReferenceComparison`) are not run with the plugin
  attached: the conformance runner has no presentation seam, and this repository does not edit the
  fork.
- **In the unit tests, the host's tick path, not the plugin.** `:harness:test` attaches the host's
  tick path with a sink that keeps nothing. The plugin's own tick and present code is held to gate 1
  by the scene and cue gates, which a PR runs only for what it touches.
- **`HostTicks` copies the host's order.** It repeats `PresentationHost.follow`'s sequence because
  the host itself needs a renderer and so a GL context. If the fork's host changes that sequence,
  `HostTicks` does not follow on its own.
- **One view, one refresh schedule.** Scene hashes are held for the bottom side 0 only, at 3
  refreshes a tick (1 in the sweep). `-Pcrforge.bottomSide=1` runs the battle gate but holds no hash.
  The offline clock times the plugin's timed fades (the deploy-area overlay, a hand card's raise) at
  50 ms a tick; the window's wall clock is not exercised (`sub-tick-time`).
- **The scene text stands for the draw commands.** Gate 2 hashes what the plugin decided to draw, not
  the GL calls made from it; the calls' output is pixels, reported only (gate 3).
- **The window is not gated.** Step back, restart, speed changes and the wall clock's sub-tick time
  are not exercised by any gate (`sub-tick-time`, `step-back-history`, `window-pixels`).
- **One machine, one JVM.** Every run-to-run check so far ran on one Linux x86-64 machine with one JDK
  (21.0.12.1). Another OS, CPU or JDK is not tried.
- **Parity is not met.** W-20's bar is not met while the parity list holds any `unknown` entry, and
  it does ([`README.md`](README.md)).

## Changing an expectation

A scene hash or cue log changes only in a pull request that touches its gate, after review of its
frames, or in the full validation ([`../validation.md`](../validation.md)).
The simulation traces have no committed expectation: the gates hold them equal to the battle alone
and to themselves, so no change to the renderer can alter them. A new or rewritten trace, a crforge
change or a game-table bump does, and the gates then hold the new battle the same way.
