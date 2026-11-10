# Provenance: W-20, the parity and determinism gates

The gate set: [`../parity/gates.md`](../parity/gates.md). Rows: `sim-parity`, `sim-determinism` and `scene-determinism` in [`../parity/README.md`](../parity/README.md). crforge paths are at fork commit `d12a73e1`.

### w20-gates: every committed trace is held to the battle alone and to itself, in crforge's conformance observation
- decision: W-20 gate 1 compares the battle with presentation attached and the same replay alone on tick 0 and after every step, by crforge's own conformance observation written as one sorted-key JSON line, byte for byte, and requires both to stop on the same step (`Lockstep`, `SimTrace`). Gate 2 on the simulation hashes those lines and holds two plays equal: in one JVM in `:harness:test` on every PR, and in two fresh JVMs (`:harness:simTraces`, twice) on staging. The render and sound gates use the same `Lockstep`. `SimTracesTest` fails when a trace or folder under `traces/` is not played by `tools/staging/validate.sh`.
- source:
    - map: W-20's three gates and the captain's ruling that they hold strict from the first slice, in the wayfinder report
    - crforge: conformance/src/main/java/org/crforge/conformance/SmokeObserver.java, the observation and its fields; conformance/src/main/java/org/crforge/conformance/SmokeSchema.java, `V2`; conformance/src/main/java/org/crforge/conformance/ReplaySmokeRun.java:79-89, the sorted-key line writer `SimTrace` repeats
    - crforge: desktop/src/main/java/org/crforge/desktop/presentation/PresentationHost.java:107-129, the order `HostTicks` repeats (first tell, then the event log and step listener)
    - crforge: desktop/src/main/java/org/crforge/desktop/battle/BattleSession.java, `step()`: the step listener runs after a step completes
- version: data 16.635.3
- method: `:harness:test` on this branch, 31 tests, none skipped, about 90 s: every committed trace (the duel, 0..640; the battle, 0..1400; 25 sweep traces) equal to itself alone on every tick and the same on a second play. The gate's own tests show it catching a step listener that draws once from the battle's RNG, and a shown battle one step ahead. `:harness:simTraces` run twice in fresh JVMs (JDK 21.0.12.1, Linux x86-64) gave byte-identical files of 27 hashes. The render gates with the plugin attached were not run here (PRs carry unit tests only, [`../staging.md`](../staging.md)): their conformance-observation form first runs on staging.
- confidence: Known, for the schema's fields on these traces on this machine. Not established: fields outside the schema, crforge's conformance suite with the plugin attached, other machines or JDKs.
- notes: the previous gate 1 compared each entity's id, name, position, hit points and state, from step 1 on, and the render gates did not check that the battle alone stopped no later than the shown one. Tick 0, the RNG state, both sides' elixir, hand and queue, the match's end state and the stop predicate are now compared too.
