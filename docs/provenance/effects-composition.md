# Provenance: effects composition

Decisions and facts from [`../findings/effects-composition.md`](../findings/effects-composition.md).

**Data source.** Paths are inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`: client 16.635.7, `assets/fingerprint.json` version 16.635.1. `scdb:` means a row of `assets/assets.scdb`. Hashes are the first 16 hex digits of the file's sha256.

| File | Hash |
|---|---|
| `legacy_vfx/effects.json` | `e044e257dd096a29` |
| `legacy_vfx/emitters.json` | `90deb601b83443a5` |
| `assets.scdb` | `1bac8864ece57cf1` |
| `sc/effects.sc` | `70eee48fb29ffa35` |
| `sc/vfx_hero_generic.sc` | `f95f131eb5b36e83` |
| `sc/chr_mighty_monk_dl.sc` | `125dd320b1d5b9c1` |

**Code source for every `libg` entry.** The prior analysed Ghidra project of `clash-royale-rl/captured/libg.decrypted.so`, client 16.402.20. Read-only queries with `clash-royale-rl/tools/ghidra/q.sh`, on a private copy of `~/tools/cr-ghidra-proj`, because the brief's project path holds only a stub ([W-15](sc-decode-prototype.md)). Locations are given as stable string anchors and behaviour, never addresses, per the [rules](README.md). To find one again, look up the anchor string and follow its references.

**Version caveat for every `libg` entry.** The rule was observed on 16.402.20 and applied to 16.635 data. Nothing was seen running. A migration must re-check them.

**Method for data entries.** `python3 -I` with `json`, `sqlite3`, `zipfile`; `.sc` exports with `clash-royale-rl/tools/sc2_inspect.py`. Pool from W-06's working set ([method](data-triggers.md)). Scripts are not tracked.

**To re-run on a new version:** re-run the censuses and export check, and diff against these entries. Any new component `Type`, `Layer` value or emitter field needs a fresh look.

### fx-001: The 2D effect is a flat list of typed, timed components
- decision: model an effect as `RenderableComponents` of `SWF`, `ParticleEmitter`, `Effect`, `Filter`, `Prefab`, each with its own start time.
- source:
    - table: `legacy_vfx/effects.json`, all 2,443 entries; `ArcherDeploy`, `Deploy_ground_fX_mediumSize`
    - libg: effect loader, anchors `RenderableComponents`, `ParticleEmitterName`. Question: which component types and fields exist? It showed `SWF`, `Filter`, `ParticleEmitter`, `Effect`.
- version: 16.635.3 data; 16.402.20 code; held on data 17.456.261206 (`move-recheck`)
- method: field census by type; decompile.
- confidence: Known
- notes: the loader read has no `Prefab` branch, recorded as gap G3.

### fx-002: `Time` is a millisecond start delay, and an effect's end rule is data
- decision: start each component when elapsed ≥ `Time`; finish by `Loop`, then `ForcedLength`, then all components done.
- source:
    - libg: effect instance update and is-finished methods (reached from the effect class, whose loader uses anchors `ForcedLength`, `Time`). Question: what do `Time`, `Loop`, `ForcedLength` do at runtime?
    - table: `effects.json` `Time` values: 1,708 components, including negatives
- version: 16.635.3 data; 16.402.20 code; held on data 17.456.261206 (`move-recheck`)
- method: decompile; census.
- confidence: Known for the old build; Believed for 16.635

### fx-003: Scene layers stack in a fixed order
- decision: draw 14 layers in this order: `Background1`, `Background2`, `Background3`, `Base`, `Shadow`, `ShadowGameObjects`, `Reflection`, `IllegalPlace`, `Ground`, `GroundAbility`, `Object`, `Above`, `HealthBars`, `Overlay`. Unknown or blank names use `Ground`.
- source:
    - libg: layer name parser, anchors `GroundAbility`, `HealthBars`, `Background3`, `IllegalPlace`. Question: what value does each name take? It also showed the fallback to the `Ground` value.
    - libg: scene constructor and its attach method, which create 14 child sprites and add them in index order. Question: how do layers stack?
- version: 16.635.3 data for names used; 16.402.20 code
- method: decompile; layer counts from `effects.json`.
- confidence: Known for order of attachment on the old build; Believed that later draws on top
- notes: order inside a layer is not established (gap G1). This narrows CRRL `sprite-animation-zorder` and supersedes that part of W-05 question 12.

### fx-004: Layer is ignored on nested effects and filters
- decision: do not place `Effect` or `Filter` components in a layer themselves.
- source:
    - libg: component factory on the effect instance. Question: which types use the layer? `SWF` and `ParticleEmitter` look up the layer sprite and pass it; `Effect` and `Filter` constructors do not receive it.
- version: 16.402.20 code
- method: decompile.
- confidence: Known for the old build; Believed for 16.635

### fx-005: `Filter` recolours the parent's render parts
- decision: apply a filter clip's first-child colour to each render part of the parent; do not draw the clip.
- source:
    - libg: filter renderable update, reached from the `Filter` type branch. Question: W-15's `filter_*` handoff.
    - table: `effects.json` `Filter` components (123), such as `filter_target` from `sc/effects.sc`
- version: 16.635.3 data; 16.402.20 code; held on data 17.456.261206 (`move-recheck`)
- method: decompile.
- confidence: Known for the old build; Believed for 16.635
- notes: `Filterable` loads, and its consumer was not read (gap G7).

### fx-006: Emitter rules for lifetime, count, interval and stepping
- decision: spawn and step as in the findings table, using W-13's stream for every random draw.
- source:
    - libg: emitter constructor and spawn methods, whose field getters use anchors `ParticleCount`, `MinLife`, `MaxLife`, `ParticleMinInterval`, `ParticleMaxInterval`, `ParticleMinLife`, `ParticleRandomAngle`, `ParticleStartXYAreaRadius`, `NoLowEndOptimization`, `SpecialEffect`. Question: how do fields become particles, and where is randomness?
    - libg: particle update dispatcher, anchor `Inertia`. Question: is stepping dependent on delta? It showed 16 ms substeps when `Inertia` is set.
    - table: `legacy_vfx/emitters.json`, all 2,465 entries
- version: 16.635.3 data; 16.402.20 code; held on data 17.456.261206 (`move-recheck`)
- method: decompile; census.
- confidence: Known for the old build; Believed for 16.635
- notes: the quality flag behind the divide-by-4 was not traced (gap G9). `ParticleSpecificEmitter` has no reader in this build, on 1 row.

### fx-007: Export references resolve except 15
- decision: use the list in the findings as the unresolved set; show a visible placeholder if one is requested.
- source:
    - table: `effects.json` `FileName`/`ExportName`; `emitters.json` `ParticleResource`/`ParticleExportName`
    - asset: 117 `.sc` files named there
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: parsed all named `.sc`; compared exports to references.
- confidence: Known
- notes: corrects the composition of W-06's 10 unresolved effect clips. Monk's prefix path is from W-06 and stays gap G5.

### fx-008: Tower ruins are long-lived particles
- decision: keep the ruin particle for its data lifetime, rather than treat it as special.
- source:
    - table: `emitters.json` `Tower_destroyed_ground`, `KingTower_destroyed_ground` (800,000 ms, 1 particle)
    - table: `effects.json` `TowerExplode`
    - asset: `sc/building_tower.sc` exports `Tower_destroyed_ground1`, `Tower_destroyed_ground2`
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: read rows; re-check of CRRL `findings/arena-art.md` `arena-art-tower-ruins`.
- confidence: Known

### fx-009: `MovieClipEmitterData` is reached only through scenes, and 27 from battle
- decision: treat 3D particles as part of prefab rendering, scoped to the reached set.
- source:
    - table: `scdb:` 1,683 rows of type `MovieClipEmitterData`
    - table: `scdb:` `ScrollRuntimeScene`, `AssetPrefabTimeline`, `AssetASMData` contents, followed as `sc3d/...` references
    - table: pool rows' `PrefabAsset`, `effects.json` `PrefabAsset`
    - libg: anchor `MovieClipEmitterData`, registration only. Question: is the runtime quickly readable? Not pursued.
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: closure walk from seeds, with `HighresImageFilename` seeds counted separately (219 rows).
- confidence: Known for reference shape and counts; Believed that 27 approximates the battle set
- notes: scene component meanings are read from field names only. The 3D runtime is gap G4.

### fx-010: Per-component overrides exist, with an unknown source
- decision: record the slots and do not invent a filler.
- source:
    - libg: component factory, with per-component file and export replacements on the effect instance; anchor `EmitterReplaceType`. Question: what does `EmitterReplaceType` do? Stored at load; the code that fills the slots was not found.
    - table: 18 `EmitterReplaceType` values, `Base` and `Debris`, on tower death effects
- version: 16.635.3 data; 16.402.20 code
- method: decompile.
- confidence: Known that slots exist; Believed tower skins
- notes: gap G6.
