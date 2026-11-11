plugins {
    `java-library`
}

// Matches the fork's gradle/libs.versions.toml: at run time the host's libGDX is the one used.
val gdxVersion = "1.14.2"
// The LWJGL that libGDX 1.14.2's desktop backend brings, asked which OpenAL device opened.
val lwjglVersion = "3.3.3"

// The game version under work (version.properties at the root, read by the root build).
val gameVersion = rootProject.extra["gameVersion"] as java.util.Properties
val dataVersion: String = gameVersion.getProperty("dataVersion")

dependencies {
    // The host provides both at run time.
    compileOnly("org.crforge:presentation-api:1.0-SNAPSHOT")
    compileOnly("com.badlogicgames.gdx:gdx:$gdxVersion")
    compileOnly("org.lwjgl:lwjgl:$lwjglVersion")
    compileOnly("org.lwjgl:lwjgl-openal:$lwjglVersion")

    testImplementation("org.crforge:presentation-api:1.0-SNAPSHOT")
    testImplementation("com.badlogicgames.gdx:gdx:$gdxVersion")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The battle's sound, baked from the raw game package (tools/audio). Not in the repository: the jar
// carries it once `bake` has run, and this module's own tests never see it. About 90 MB of WAVs, so
// the jar stores them. A build without the bake packs what is there; one that asks for it packs the
// fresh output.
val bakedRoot = layout.buildDirectory.dir("baked")
val bakedAudio = bakedRoot.map { it.dir("crforge-render-audio/$dataVersion") }

tasks.jar {
    entryCompression = ZipEntryCompression.STORED
    from(bakedRoot)
    mustRunAfter("bake")
}

tasks.register<Exec>("bake") {
    group = "build"
    description = "Bakes the battle's sound from the raw game package (-Pcrforge.xapk, -Pcrforge.python)."
    val xapk =
        (findProperty("crforge.xapk") as String?)
            ?: rootProject.file("assets-src/" + gameVersion.getProperty("package")).path
    val python = (findProperty("crforge.python") as String?) ?: "python3"
    inputs.files(
        rootProject.file("tools/audio/bake_audio.py"),
        rootProject.file("tools/audio/audio.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(bakedAudio)
    commandLine(
        python,
        "-I",
        rootProject.file("tools/audio/bake_audio.py").path,
        "--xapk",
        xapk,
        "--lock",
        rootProject.file("tools/audio/audio.lock.json").path,
        "--work",
        layout.buildDirectory.dir("bake-work").get().asFile.path,
        "--out",
        bakedAudio.get().asFile.path,
    )
}
