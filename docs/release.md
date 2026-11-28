# Releasing the plugin file

The renderer is released as one file, `crforge-render-plugin-<version>.jar`, attached to a GitHub release of this repository, which crforge loads at launch with `--plugin <jar>` (README, "Run with a downloaded plugin"). This repository has no CI, so a release is made by hand from a clone, by the steps below.

## What the file is

`./gradlew :plugin:pluginJar` writes it to `plugin/build/release/`, with `crforge-render-plugin-<version>.jar.sha256` beside it. It holds:

- the plugin's classes and its service file (`META-INF/services/org.crforge.presentation.PresentationPlugin`, which names `crforgerender.CrForgeRenderPlugin`);
- the sound module's classes;
- every committed baked file: `plugin/baked/roster`, `hud`, `effects` and `3d` (under `crforge-render/<dataVersion>/`) and `audio/baked` (under `crforge-render-audio/<dataVersion>/`). 1,319 files for 16.635.3 when measured for issue #68; 1,864 committed after the tower skins (#133) and issue #116's sound files.

It does not hold the presentation API or libGDX: crforge provides both, and the plugin is compiled against them without bundling them. Its entries are stored, not compressed, as the plugin's jar always was: the art is PNGs and the sound WAVs, so it is about 1.5 GB (1.39 GiB for 0.1.0), under GitHub's 2 GiB limit for a release asset. One file was chosen over a code jar plus an asset download, because crforge's `--plugin` takes one jar and the plugin reads its art and sound from its own class path.

Its manifest says what it is:

| Attribute | Value | From |
|---|---|---|
| `Crforge-Presentation-Api` | the presentation API version it was compiled against, `<major>.<minor>` | `org.crforge.presentation.PresentationApi.VERSION` of the fork it was built with, read by the task from the compile class path, so it cannot drift from the API the code was compiled against |
| `Crforge-Render-Data-Version` | the data version its art and sound are for | `dataVersion` in [`version.properties`](../version.properties) |
| `Implementation-Version` | this repository's version | `version` in [`build.gradle.kts`](../build.gradle.kts) |

crforge reads `Crforge-Presentation-Api` and refuses the jar unless it is crforge's own major version and its own minor version or an older one. The other two are for people: crforge does not read them.

Under `--plugin`, the jar is a class loader below crforge's own. The plugin reads its art through its own classes, and its sound through `OwnResource` (the sound module), never through libGDX's `Gdx.files.classpath`, which reads through libGDX's class loader and would not see the jar.

## Steps

1. **Choose the commit.** A commit of `main` whose full validation passed (`tools/validate/validate.sh full`, [`validation.md`](validation.md)), so no committed hash or cue log is outdated. Check it out in a clone with git-lfs, and `git lfs pull`, so the baked folders hold files, not pointers. The build needs the fork beside it, as for any build here (README, "Build and run"): the fork commit it is built with sets the API version the jar declares, so use the fork's `main` at the commit the release notes will name.
2. **Name the version.** Raise `version` in `build.gradle.kts` in a commit of its own when the release is not the first of that version. The tag is `v<version>`.
3. **Build it.** `./gradlew --no-daemon :plugin:pluginJar`. It prints the presentation API version, the data version and the jar's SHA-256.
4. **Run it in crforge.** From the fork's clone, with a display: `./gradlew :desktop:run -Pcrforge.assetSource=cdn --args="--plugin <jar> --replay $PWD/examples/replays/ladder.json"`: the replay path must be absolute, since `:desktop:run` runs in `desktop/` and a relative path is read from there. The log says `Presentation plugin: crforge-render` and, once the battle starts, the sound line (`crforge-render: sound plays on OpenAL device ...`). Close the window.
5. **Publish.** With the notes below in a file:

   ```
   gh release create v<version> \
     plugin/build/release/crforge-render-plugin-<version>.jar \
     plugin/build/release/crforge-render-plugin-<version>.jar.sha256 \
     --repo timtruthful/crforge-render --target <full commit SHA> \
     --title "crforge-render <version>" --notes-file <notes>
   ```

   `--target` takes the full 40-character SHA; GitHub refuses a short one. The upload is about 1.5 GB (0.1.0 was 1,495,707,809 bytes).

The notes name, from the build's output:

- the presentation API version the jar declares, and the oldest fork commit that runs it (`686bc1d2` for API 1.0, the commit that added `--plugin`);
- the data version its art and sound are for, and that crforge must build that data version's tables (the fork's lock names it; `-Pcrforge.dataVersion=<v>` chooses another);
- the commit of this repository it was built from, and the fork commit;
- the SHA-256;
- how to run it: a link to the README's "Run with a downloaded plugin".

## What is not checked

- **The data version.** Nothing compares the jar's `Crforge-Render-Data-Version` with the tables crforge opens: `BattleStart` names no data version (`version-lock`, `plugin-file` in [`parity/README.md`](parity/README.md)).
- **The API version's minor.** The fork raises `PresentationApi.MINOR` by hand with each addition. If an addition lands without it, a plugin that uses the addition declares a version an older crforge accepts, and fails when it calls what that crforge does not have (`plugin-file`).
