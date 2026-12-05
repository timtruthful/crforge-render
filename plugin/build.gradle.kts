import java.net.URLClassLoader
import java.security.MessageDigest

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

// The baked art the plugin loads, committed under plugin/baked/ via git-lfs (vision principle 10:
// a clone is usable as it is). Each bake owns one folder, a classpath root holding
// crforge-render/<dataVersion>/: the roster's (about 700 MB, of PNGs that are already compressed, so
// the jar stores them), the HUD's, the 2D effects' and the 3D actors'. The bakes below regenerate
// them in place from the raw game package (tools/bake), and tools/migration/committed.py holds each
// committed file to the bake's baseline, tools/migration/outputs/<bake>.json. Without the roster's,
// HUD's and effects' art the plugin refuses to start; without the 3D actors' it draws the 3D forms as stand-ins.
val bakedRoot = layout.projectDirectory.dir("baked/roster")
val bakedArt = bakedRoot.dir("crforge-render/$dataVersion")
val bakeWork = layout.buildDirectory.dir("bake-work")
val bakedEffectsRoot = layout.projectDirectory.dir("baked/effects")
val bakedEffects = bakedEffectsRoot.dir("crforge-render/$dataVersion")
val bakedHudRoot = layout.projectDirectory.dir("baked/hud")
val bakedHud = bakedHudRoot.dir("crforge-render/$dataVersion")
val baked3dRoot = layout.projectDirectory.dir("baked/3d")
val baked3d = baked3dRoot.dir("crforge-render/$dataVersion")

// The jar carries the committed art; the unit tests' classpath does not, so they run as they would
// on a clone that skipped the LFS download.
tasks.jar {
    entryCompression = ZipEntryCompression.STORED
    isZip64 = true
    from(bakedRoot, baked3dRoot, bakedHudRoot, bakedEffectsRoot)
}

// A bake writes its whole folder anew, so a file the new bake does not write is not left behind.
fun Exec.clearsBeforeBaking(folder: Directory) {
    doFirst { delete(folder) }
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
        rootProject.file("tools/bake/package_tables.py"),
        rootProject.file("tools/bake/effects.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(bakedEffects)
    clearsBeforeBaking(bakedEffects)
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
        bakedEffects.asFile.path,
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
        rootProject.file("tools/bake/package_tables.py"),
        rootProject.file("tools/bake/roster.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(bakedArt)
    clearsBeforeBaking(bakedArt)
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
        bakedArt.asFile.path,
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
        rootProject.file("tools/bake/package_tables.py"),
        rootProject.file("tools/bake/hud.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(bakedHud)
    clearsBeforeBaking(bakedHud)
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
        bakedHud.asFile.path,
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
        rootProject.file("tools/bake/package_tables.py"),
        rootProject.file("tools/bake/3d.lock.json"),
        rootProject.file("version.properties"),
    )
    inputs.property("xapk", xapk)
    outputs.dir(baked3d)
    clearsBeforeBaking(baked3d)
    doFirst {
        val probe = ProcessBuilder(python, "-I", "-c", "import flatbuffers, numpy, orjson").redirectErrorStream(true).start()
        probe.inputStream.readBytes()
        if (probe.waitFor() != 0) {
            throw GradleException(
                "$python cannot import the converter's modules: install tools/bake/requirements-3d.txt, " +
                    "or name another Python with -Pcrforge.python",
            )
        }
    }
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
        baked3d.asFile.path,
        "--python",
        python,
    )
}

// A build without the bake packs what is committed; one that asks for it packs the fresh output.
tasks.jar {
    mustRunAfter("bake", "bakeHud", "bake3d", bakeEffects)
}

// The renderer as one downloadable file (README, "Run with a downloaded plugin"; docs/release.md):
// the plugin's and the sound module's classes, all the committed art, effects, 3D and sound, and
// in its manifest the presentation API version it was compiled against, which crforge's
// `--plugin <jar>` holds to its own before loading anything of it. The host provides the API and
// libGDX, so neither is inside. About 1.3 GB, stored, as the jar's art is.
val compileClasspath: FileCollection = configurations.compileClasspath.get()

tasks.register<Jar>("pluginJar") {
    group = "build"
    description = "Builds the downloadable plugin jar crforge loads with --plugin <jar> (build/release/)."
    archiveBaseName.set("crforge-render-plugin")
    destinationDirectory.set(layout.buildDirectory.dir("release"))
    entryCompression = ZipEntryCompression.STORED
    isZip64 = true
    duplicatesStrategy = DuplicatesStrategy.FAIL
    from(sourceSets.main.map { it.output })
    from(bakedRoot, baked3dRoot, bakedHudRoot, bakedEffectsRoot)
    // The sound module's jar, its classes and the committed sound, unpacked into this one.
    val runtimeJars = configurations.runtimeClasspath.get()
    from(runtimeJars.elements.map { jars -> jars.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF")
    }
    mustRunAfter("bake", "bakeHud", "bake3d", bakeEffects, ":audio:bake")
    inputs.files(compileClasspath).withPropertyName("compileClasspath")
    val api = compileClasspath
    val data = dataVersion
    val renderVersion = project.version.toString()
    doFirst {
        // Read from the API this build compiles against, so the declaration cannot drift from it.
        val declared =
            URLClassLoader(api.files.map { it.toURI().toURL() }.toTypedArray(), null).use { loader ->
                loader.loadClass("org.crforge.presentation.PresentationApi").getField("VERSION").get(null).toString()
            }
        manifest.attributes(
            mapOf(
                "Crforge-Presentation-Api" to declared,
                "Implementation-Title" to "crforge-render",
                "Implementation-Version" to renderVersion,
                "Crforge-Render-Data-Version" to data,
            ),
        )
        logger.lifecycle("crforge-render plugin $renderVersion: presentation API $declared, data version $data")
    }
    doLast {
        // A checksum beside it, for the release (docs/release.md).
        val jar = archiveFile.get().asFile
        val digest = MessageDigest.getInstance("SHA-256")
        jar.inputStream().use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val hex = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        File(jar.path + ".sha256").writeText("$hex  ${jar.name}\n")
        logger.lifecycle("${jar.path}\n  sha256 $hex")
    }
}
