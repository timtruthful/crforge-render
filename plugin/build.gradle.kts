plugins {
    `java-library`
}

// Matches the fork's gradle/libs.versions.toml: at run time the host's libGDX is the one used.
val gdxVersion = "1.14.2"

dependencies {
    // The host provides both at run time.
    compileOnly("org.crforge:presentation-api:1.0-SNAPSHOT")
    compileOnly("com.badlogicgames.gdx:gdx:$gdxVersion")

    testImplementation("org.crforge:presentation-api:1.0-SNAPSHOT")
    testImplementation("com.badlogicgames.gdx:gdx:$gdxVersion")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The unit's art, baked from the raw game package (tools/bake). Not in the repository for this
// slice: the jar carries it once `bake` has run, and without it the plugin refuses to start.
val bakedRoot = layout.buildDirectory.dir("baked")
val bakedUnit = bakedRoot.map { it.dir("crforge-render/16.635.3/chr_archer") }

sourceSets.main {
    resources.srcDir(bakedRoot)
}

tasks.register<Exec>("bake") {
    group = "build"
    description = "Bakes the Archer from the raw game package (-Pcrforge.xapk, -Pcrforge.python)."
    val xapk =
        (findProperty("crforge.xapk") as String?)
            ?: rootProject.file("assets-src/Clash Royale_160635007.xapk").path
    val python = (findProperty("crforge.python") as String?) ?: "python3"
    inputs.files(rootProject.file("tools/bake/bake_unit.py"), rootProject.file("tools/bake/archer.lock.json"))
    inputs.property("xapk", xapk)
    outputs.dir(bakedUnit)
    commandLine(
        python,
        "-I",
        rootProject.file("tools/bake/bake_unit.py").path,
        "--xapk",
        xapk,
        "--lock",
        rootProject.file("tools/bake/archer.lock.json").path,
        "--out",
        bakedUnit.get().asFile.path,
    )
}

// A build without the bake takes what is there; one that asks for it packs the fresh output.
tasks.processResources {
    mustRunAfter("bake")
}
