# Provenance: sim events and state

Decisions about which simulation signals drive presentation, from [`../findings/events-the-sim-does-not-expose.md`](../findings/events-the-sim-does-not-expose.md).

**Sources for every entry.** Crforge paths are relative to `core/src/main/java/org/crforge/core/` unless they start `desktop:` (`desktop/src/main/java/org/crforge/desktop/`), at commit `4256de7987cf977216c656db7725dd7e6b40425f`. Assets are paths inside `split_3.apk` of `Clash Royale_160635007.xapk`. No entry rests on a code read of `libg`.

**Version for every entry.** Crforge data 16.635.3; assets from client 16.635.7, fingerprint 16.635.1 (`e48cc6ab…`). Nothing was run: crforge claims are from reading source.

### sim-events-001: Attack animation is driven by exposed sim timers, never re-simulated
- decision: the renderer takes attack phase from new read-only per-tick fields, and does not compute attack timing itself.
- source:
    - crforge: pathfinding/target/TargetingState.java:109-231 (the timers exist)
    - crforge: desktop:battle/EntityView.java:66-104 (the view has none)
    - crforge: pathfinding/target/AttackTimerAdvance.java:107-112 (load-time credit)
    - table: csv_logic/characters/{archer,knight,musketeer,hogrider,pekka,giant,wizard,prince}.toml: `LoadTime`, `HitSpeed`
    - asset: sc/chr_{archer,knight,musketeer,hog_rider,pekka,giant,wizard,prince}.sc, `*_attack1_5` clips: `fps`, `action_frame` label, frame count
- version: as above; held on data 17.456.261206 (`move-recheck`)
- method: read source; decoded TOML with LZMA (`FORMAT_ALONE`, size field padded); read clips with `clash-royale-rl/tools/sc_render.py` `ScFile`.
- confidence: Known for the measurements and the missing fields; Believed for the first-hit times.
- notes: the clip warp rule is Unknown (W-05, W-13). Sample is eight units in one direction.

### sim-events-002: Attack start and attack fired need new events
- decision: per-cycle wind-up and direct strikes are presented from new attack-started and attack-fired events, keyed by attacker.
- source:
    - crforge: pathfinding/target/TargetingVisit.java:602-604 (attack start hook, no event)
    - crforge: pathfinding/target/TargetingVisit.java:690,729 (hit sink, no event)
    - crforge: battle/unit/WorldEntity.java:317-320,819 (route to the hit queue)
    - crforge: battle/unit/HitQueue.java:496-498,610 (`damageDealt` has no source)
    - crforge: battle/unit/HitQueue.java:1583,1706 (`typedHitDealt` has one)
    - crforge: battle/unit/WorldObserver.java:76-83 (default forwards to `damageDealt`)
- version: as above.
- method: traced the call path by reading source; grepped `WorldObserver.java` for attack hooks.
- confidence: Known.
- notes: `damageDealt` overriders also hear typed hits. Sequences not confirmed at runtime.

### sim-events-003: Death is presented from one new normalised event
- decision: `DeathEffect` and death sounds key on a new died event carrying last position, attacker and cause, not on `entityRemoved`.
- source:
    - crforge: battle/unit/WorldEntity.java:610-612 (the seam)
    - crforge: battle/unit/EntityDeaths.java:258,294 (`deathHooksScheduled` only for rows with hooks)
    - crforge: battle/unit/WorldObserver.java:112,883,897,923,989,1366 (scattered kinds; leaving is not dying)
    - crforge: desktop:battle/BattleAdapter.java:98 (the frame walks the holder)
    - table: csv_logic TOML: `DeathEffect`, 307 non-empty cells
- version: as above.
- method: read source; line-based count over 311 TOML files.
- confidence: Known for the scatter; Believed that a dying entity has no final frame.
- notes: W-04 also needs a final state for entities that leave during the tick.

### sim-events-004: Action-VM presentation rows are reported from the sim's own schedule
- decision: `ActionPlayEffect`, forced-animation and animation-modifier rows are presented from new action started and finished events, at the sim's ticks.
- source:
    - crforge: battle/data/ActionRows.java:1791-1793,1814 (rows build `InertAction`)
    - crforge: battle/action/InertAction.java:13-20 (scheduled and started like any row, changing nothing the sim reads)
    - crforge: battle/action/ActionHolder.java:227; battle/unit/TowerEntity.java:162 (single listener slot, used for activation)
    - table: csv_logic and csv_client TOML, `ClassType` cells: `ActionPlayEffect` 173, `ClientActionAddHealthBarPart` 33, `ActionRunForcedAnimationOnce` 21, `ClientActionAnimatorLayer` 11, `ActionSetAnimationModifier` 6, `ActionStopForcedAnimation` 1, `ActionPlayAnimationIfHasTarget` 1
- version: as above.
- method: read source; line-based count over 311 TOML files.
- confidence: Known for the rows and the gap; Believed for the event design.
- notes: `OnStartingClientActions` start semantics stay open (battle/data/UnitRecords.java:158-161).

### sim-events-005: Plugins receive values, never live sim objects
- decision: the renderer consumes a value-only event layer, not `WorldObserver` directly.
- source:
    - crforge: battle/unit/WorldObserver.java (188 of 190 `default` hooks take mutable sim types)
    - crforge: battle/Battle.java:115-129 (tick numbering)
    - crforge: battle/unit/BattleWorld.java:615,1386,3729 (registration; listening cost)
    - crforge: desktop:battle/BattleSession.java:142 (the only attach)
    - crforge: desktop:replay/ReplayPlayer.java:122 (step back)
- version: as above.
- method: regex over `default` hook parameters, counting entity, buff, host and `ChampionController` types; read source.
- confidence: Known for the count and seams; Believed for tick offset. Run proof belongs to W-20.
- notes: API shape is W-04's decision.

### sim-events-006: Height, projectile, match and cosmetic state come from new read-only fields
- decision: jump and arc height, projectile details, match section state, evolution count and cosmetics are read from additive fields or a static header, never inferred.
- source:
    - crforge: pathfinding/GridEntity.java:60,66,172 (height; deploy countdown)
    - crforge: battle/projectile/ProjectileEntity.java:219-258
    - crforge: battle/match/Timeline.java:52,260; battle/match/LadderMatch.java:779,794
    - crforge: battle/match/MatchSide.java:156
    - crforge: battle/replay/ReplayScenario.java:621,874 (carried, no battle input)
    - crforge: battle/unit/TowerEntity.java:345 (king inactive)
- version: as above.
- method: read source and compared with `EntityView` and `BattleFrame`.
- confidence: Known for the fields; Believed that cosmetics reach neither frame nor observer.

### sim-events-007: These moments use signals already available
- decision: unit play, spawns, launches, victim-side hits, abilities, buffs, hide, crown count and clock use the existing frame and events; crown moments and rate changes come from per-step frame diffs.
- source:
    - crforge: battle/unit/WorldObserver.java:63,90,101,424,487,620,638,757,1075,1232,1265,1305
    - crforge: desktop:battle/BattleFrame.java:31-38,54-61
    - crforge: battle/match/LadderMatch.java:812-830 (a crown can trail the tower's death)
    - crforge: desktop:battle/BattleAdapter.java:204-205,303-325
    - table: csv_logic TOML: `SpawnEffect` 264, `HitEffect` 156, `DamageEffect` 144, `ContinuousEffect` 68, `MarkEffect` 23, `DeployedEffect` 29, `AbilityPendingEffect` 20
- version: as above.
- method: read source; line-based count over 311 TOML files.
- confidence: Known.
- notes: which effect fires at which tick is often still Unknown (W-05, W-06).

### sim-events-008: libg string names from the older build stay unverified
- decision: no renderer decision relies on libg-derived `clash-royale-rl` names until W-05 settles why they are absent.
- source:
    - libg: `libg-readable/libg.decrypted.so` and `libg.strings.txt` (sha256 `8fb84151…`), plain-string search only, no code read; question: are the older build's names present?
- version: the libg copy's version is unestablished; the notes are 16.402.20.
- method: `grep -a -c` for `ANIMATION_STATE_ATTACK`, `first_crown`, `action_frame`, `legacy_vfx/effects.json`: 0 in both files.
- confidence: Known for the counts; the reason is open.
