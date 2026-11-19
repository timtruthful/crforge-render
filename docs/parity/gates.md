# Parity and determinism gates (W-20)

W-20 holds two promises from the first slice: the battle is the same with the plugin attached as
with none (principle 1, "100% parity with the simulation"), and the same trace gives the same output
run to run (principle 2, "Tick-perfect and deterministic"). This page lists every gate that holds
them today, where each runs, and what none of them proves yet. Provenance: `w20-gates` in
[`../provenance/w20-gates.md`](../provenance/w20-gates.md).

"Every committed trace" means `traces/*.json` and every `traces/<folder>/*.json`: today the Archer
duel, the multi-unit battle, the MinionGiant battle (`minion-giant`, the first 3D actor), the battle of the 3D forms that followed (`3d-forms`), the battle of the Ronin and the hero Goblins, whose attacks are ASM `Random` states (`3d-random`), the battle of the hero Berserker and the hero Bowler, whose attacks the battle's attack sequence index picks (`3d-sequences`), the battle of the hero Wizard on the ground, whose wings are effect materials (`3d-wings`), the battle of the hero Knight, whose states are ASM `Selector`s on `EquipState`, with and without its shield (`3d-shield`), the battle of the evolved Angry Barbarians and the hero Barbarian Barrel, whose states are ASM `Selector`s on `PropState`, the value the battle sets (`3d-props`), and the 25 sweep battles. `SimTracesTest`, `:harness:simTraces` and
`audioReplay` enumerate `traces/` themselves, so they pick up any new trace. The render gates
(`renderSlice`, `renderBattle`, `rosterSweep`, `renderActor`, `renderForms3d`, `renderRandom3d`, `renderSequences3d`, `renderWings3d`, `renderShield3d`, `renderProps3d`) are named trace by trace in `tools/staging/validate.sh`,
so a new top-level trace is not plugin-gated until it is added there.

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
| `:harness:simTraces`, twice | 1 and 2 (simulation) | As `SimTracesTest` | Every committed trace | Staging (`tools/staging/validate.sh`): two fresh JVMs, whose hash files must be equal | None |
| `renderSlice`, `renderBattle`, `rosterSweep`, `renderActor`, `renderForms3d`, `renderRandom3d`, `renderSequences3d`, `renderWings3d`, `renderShield3d`, `renderProps3d` | 1 | The plugin itself, through crforge's real `PresentationHost`, painting | The duel, the battle, the sweep, the MinionGiant battle, the 3D forms' battle, the Ronin's and hero Goblins' battle, the hero Berserker's and hero Bowler's battle, the hero Wizard's battle, the hero Knight's battle, the evolved Angry Barbarians' and hero Barbarian Barrel's battle: every committed trace | Staging | Yes: GL, the bake (`renderActor`, `renderForms3d`, `renderRandom3d`, `renderSequences3d`, `renderWings3d`, `renderShield3d` and `renderProps3d` the 3D bake too) |
| The same four, scene hash | 2 (presentation) | The plugin | Every committed trace | Staging: regenerated, then confirmed in a fresh JVM | Yes |
| `audioReplay` | 1, and 2 (sound) | The plugin's sound (`BattleAudio`) through the host's tick path | Every committed trace | Staging | No; needs the sound bake |
| Pixels and PCM | 3 | — | — | Reported only | `pixel-determinism`, `audio-pcm-determinism`: tracked gaps |

A pull request carries only the rows that run in `:harness:test` ([`../staging.md`](../staging.md)):
the plugin itself needs the baked art, which a PR does not make. Staging runs all of them.

## What remains unproven

Each is also a row of [`README.md`](README.md) or [`audio.md`](audio.md).

- **New traces are not plugin-gated automatically.** The render gates name traces in
  `tools/staging/validate.sh`; a new top-level trace is not played with the plugin attached until it
  is added there.
- **Not every simulator field.** The comparison reads the conformance schema's fields only. A
  change to state outside them (a buff's timer, a projectile's target, a pathfinding cache) is caught
  only once it moves something the schema reads. This is the same bound crforge's own conformance
  runs have.
- **Not crforge's conformance suite.** The gates play this repository's committed replays. crforge's
  reference scenarios (`ReplaySmokeRun`, `ReferenceComparison`) are not run with the plugin
  attached: the conformance runner has no presentation seam, and this repository does not edit the
  fork.
- **On PRs, the host's tick path, not the plugin.** Without the bake the plugin refuses to start, so
  a PR's gate 1 attaches the host's tick path with a sink that keeps nothing. The plugin's own tick
  and present code is held to gate 1 on staging only.
- **`HostTicks` copies the host's order.** It repeats `PresentationHost.follow`'s sequence because
  the host itself needs a renderer and so a GL context. If the fork's host changes that sequence,
  `HostTicks` does not follow on its own.
- **One view, one refresh schedule.** Scene hashes are held for the bottom side 0 only, at 3
  refreshes a tick (1 in the sweep). `-Pcrforge.bottomSide=1` runs the battle gate but holds no hash.
- **The scene text stands for the draw commands.** Gate 2 hashes what the plugin decided to draw, not
  the GL calls made from it; the calls' output is pixels, reported only (gate 3).
- **The window is not gated.** Step back, restart, speed changes and the wall clock's sub-tick time
  are not exercised by any gate (`sub-tick-time`, `step-back-history`, `window-pixels`).
- **One machine, one JVM.** Every run-to-run check so far ran on one Linux x86-64 machine with one JDK
  (21.0.12.1). Another OS, CPU or JDK is not tried.
- **Parity is not met.** W-20's bar is not met while the parity list holds any `unknown` entry, and
  it does ([`README.md`](README.md)).

## Changing an expectation

A scene hash or cue log changes only on staging, after review ([`../staging.md`](../staging.md)).
The simulation traces have no committed expectation: the gates hold them equal to the battle alone
and to themselves, so no change to the renderer can alter them. A new or rewritten trace, a crforge
change or a game-table bump does, and the gates then hold the new battle the same way.
