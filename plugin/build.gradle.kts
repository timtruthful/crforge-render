plugins {
    `java-library`
}

// Matches the fork's gradle/libs.versions.toml: at run time the host's libGDX is the one used.
val gdxVersion = "1.14.2"

// The game version under work (version.properties at the root, read by the root build).
val gameVersion = rootProject.extra["gameVersion"] as java.util.Properties
val dataVersion: String = gameVersion.getProperty("dataVersion")
val defaultXapk: String = rootProject.file("assets-src/" + gameVersion.getProperty("package")).path

dependencies {
    implementation(project(":audio"))

    // The host provides both at run time.
    compileOnly("org.crforge:presentation-api:1.0-SNAPSHOT")
    compileOnly("com.badlogicgames.gdx:gdx:$gdxVersion")

    testImplementation("org.crforge:presentation-api:1.0-SNAPSHOT")
    testImplementation("com.badlogicgames.gdx:gdx:$gdxVersion")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The roster's art, baked from the raw game package (tools/bake). Not in the repository: the jar
// carries it once `bake` has run, and without it the plugin refuses to start. About 700 MB, of PNGs
// that are already compressed, so the jar stores them.
val bakedRoot = layout.buildDirectory.dir("baked")
val bakedArt = bakedRoot.map { it.dir("crforge-render/$dataVersion") }
val bakeWork = layout.buildDirectory.dir("bake-work")
// The effects' art and table, baked apart so that neither bake touches the other's output.
val bakedEffectsRoot = layout.buildDirectory.dir("baked-effects")
val bakedEffects = bakedEffectsRoot.map { it.dir("crforge-render/$dataVersion") }

// The HUD's art, baked apart: the roster's bake owns its own output folder.
val bakedHudRoot = layout.buildDirectory.dir("baked-hud")
val bakedHud = bakedHudRoot.map { it.dir("crforge-render/$dataVersion") }

// The 3D actors' meshes, clips and textures, baked apart (tools/bake/bake_3d.py). Optional: without
// them the plugin draws the 3D forms as stand-ins and says so.
val baked3dRoot = layout.buildDirectory.dir("baked-3d")
val baked3d = baked3dRoot.map { it.dir("crforge-render/$dataVersion") }

sourceSets.main {
    resources.srcDir(bakedRoot)
    resources.srcDir(baked3dRoot)
    resources.srcDir(bakedHudRoot)
    resources.srcDir(bakedEffectsRoot)
}

tasks.jar {
    entryCompression = ZipEntryCompression.STORED
    isZip64 = true
}

val bakeEffects = tasks.register<Exec>("bakeEffects") {
    group = "build"
    description = "Bakes the 2D effects from the raw game package (-Pcrforge.xapk, -Pcrforge.python)."
    val xapk =
        (findProperty("crforge.xapk") as String?)
            ?: defaultXapk
    val python = (findProperty("crforge.python") as String?) ?: "python3"
    inputs.files(
        rootProject.file("tools/bake/bake_effects.py"),
        rootProject.file("tools/bake/bake_roster.py"),
        rootProject.file("tools/bake/effects.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(bakedEffects)
    commandLine(
        python,
        "-I",
        rootProject.file("tools/bake/bake_effects.py").path,
        "--xapk",
        xapk,
        "--lock",
        rootProject.file("tools/bake/effects.lock.json").path,
        "--work",
        bakeWork.get().asFile.path,
        "--out",
        bakedEffects.get().asFile.path,
    )
}

tasks.register<Exec>("bake") {
    dependsOn(bakeEffects)
    group = "build"
    description = "Bakes the 2D roster from the raw game package (-Pcrforge.xapk, -Pcrforge.python)."
    val xapk =
        (findProperty("crforge.xapk") as String?)
            ?: defaultXapk
    val python = (findProperty("crforge.python") as String?) ?: "python3"
    inputs.files(
        rootProject.file("tools/bake/bake_roster.py"),
        rootProject.file("tools/bake/roster.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(bakedArt)
    commandLine(
        python,
        "-I",
        rootProject.file("tools/bake/bake_roster.py").path,
        "--xapk",
        xapk,
        "--lock",
        rootProject.file("tools/bake/roster.lock.json").path,
        "--work",
        bakeWork.get().asFile.path,
        "--out",
        bakedArt.get().asFile.path,
    )
}

tasks.register<Exec>("bakeHud") {
    group = "build"
    description = "Bakes the HUD from the raw game package (-Pcrforge.xapk, -Pcrforge.python)."
    val xapk =
        (findProperty("crforge.xapk") as String?)
            ?: defaultXapk
    val python = (findProperty("crforge.python") as String?) ?: "python3"
    inputs.files(
        rootProject.file("tools/bake/bake_hud.py"),
        rootProject.file("tools/bake/bake_roster.py"),
        rootProject.file("tools/bake/hud.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(bakedHud)
    commandLine(
        python,
        "-I",
        rootProject.file("tools/bake/bake_hud.py").path,
        "--xapk",
        xapk,
        "--lock",
        rootProject.file("tools/bake/hud.lock.json").path,
        "--work",
        bakeWork.get().asFile.path,
        "--out",
        bakedHud.get().asFile.path,
    )
}

tasks.named("bake") {
    dependsOn("bakeHud")
}

tasks.register<Exec>("bake3d") {
    group = "build"
    description =
        "Bakes the 3D actors from the raw game package (-Pcrforge.xapk, -Pcrforge.python with " +
            "tools/bake/requirements.txt and requirements-3d.txt). Fetches the pinned converter once."
    val xapk =
        (findProperty("crforge.xapk") as String?)
            ?: defaultXapk
    val python = (findProperty("crforge.python") as String?) ?: "python3"
    inputs.files(
        rootProject.file("tools/bake/bake_3d.py"),
        rootProject.file("tools/bake/bake_roster.py"),
        rootProject.file("tools/bake/3d.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(baked3d)
    commandLine(
        python,
        "-I",
        rootProject.file("tools/bake/bake_3d.py").path,
        "--xapk",
        xapk,
        "--lock",
        rootProject.file("tools/bake/3d.lock.json").path,
        "--work",
        bakeWork.get().asFile.path,
        "--out",
        baked3d.get().asFile.path,
        "--python",
        python,
    )
}

// A build without the bake takes what is there; one that asks for it packs the fresh output.
tasks.processResources {
    mustRunAfter("bake", "bakeHud", "bake3d", bakeEffects)
}
