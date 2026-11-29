import java.util.Properties

plugins {
    application
}

dependencies {
    implementation(project(":plugin"))
    implementation(project(":audio"))
    implementation("org.crforge:presentation-api:1.0-SNAPSHOT")
    implementation("org.crforge:core:1.0-SNAPSHOT")
    implementation("org.crforge:desktop:1.0-SNAPSHOT")
    // crforge's conformance observation, the simulation trace W-20 gate 1 compares (SimTrace).
    implementation("org.crforge:conformance:1.0-SNAPSHOT")
    implementation("com.badlogicgames.gdx:gdx:1.14.2")
    implementation("com.badlogicgames.gdx:gdx-backend-lwjgl3:1.14.2")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.22.2")

    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The game version under work (version.properties at the root, read by the root build).
val gameVersion = rootProject.extra["gameVersion"] as java.util.Properties

/**
 * The folder of built game tables, as crforge's build makes them: by default the copy committed under
 * tables/<dataVersion>/, so a clone needs neither crforge's cache nor a fetch from the game's CDN.
 */
val gameTables =
    (findProperty("crforge.gameTables") as String?)
        ?: rootProject.file("tables/${gameVersion.getProperty("dataVersion")}").path

/** The crforge checkout, as settings.gradle.kts finds it. */
val forkDir =
    rootProject.file(
        (findProperty("crforge.fork") as String?) ?: providers.environmentVariable("CRFORGE_FORK").getOrElse("../crforge-fork"),
    )

/**
 * A Python to run the migration tools with: -Pcrforge.python, else the first of python3 and python
 * that runs. None on a machine without Python (a plain Windows clone, say): then the checks that need
 * one are skipped, each saying so, and checkTables still holds the tables to the version.
 */
val toolPython: String? by lazy {
    val named = findProperty("crforge.python") as String?
    if (named != null) return@lazy named
    listOf("python3", "python").firstOrNull { candidate ->
        try {
            val run =
                providers.exec {
                    commandLine(candidate, "-I", "-c", "import sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)")
                    isIgnoreExitValue = true
                }
            run.result.get().exitValue == 0
        } catch (e: Exception) {
            false
        }
    }
}

fun Exec.runsPython(vararg arguments: String) {
    val python = toolPython
    onlyIf("a Python 3 is on PATH or named with -Pcrforge.python") {
        if (python == null) logger.warn("$path skipped: no Python 3 found (python3, python or -Pcrforge.python)")
        python != null
    }
    commandLine(listOf(python ?: "python3", "-I") + arguments)
}

// The tables' own build.properties must name the data version and content sha version.properties
// names (their folder name alone decides nothing). Needs no Python: pins.py checks the same and more
// when there is one.
val checkTables = tasks.register("checkTables") {
    group = "verification"
    description = "Holds the game tables' build.properties to version.properties."
    val tables = File(gameTables)
    val dataVersion = gameVersion.getProperty("dataVersion")
    val contentSha = gameVersion.getProperty("contentSha")
    inputs.property("tables", tables.path)
    doLast {
        val built = tables.resolve("build.properties")
        if (!built.isFile) return@doLast
        val properties = Properties().apply { built.inputStream().use { load(it) } }
        val problems =
            listOf("data_version" to dataVersion, "content_sha" to contentSha).mapNotNull { (key, want) ->
                val have = properties.getProperty(key)
                if (have == want) null else "$built names $key=$have, version.properties names $want"
            }
        if (problems.isNotEmpty()) throw GradleException("the game tables are for another version: " + problems.joinToString("; "))
    }
}

// Holds the version inputs to version.properties before anything reads the tables: every lock's
// data version, the tables' build.properties and the fork's crforge-data.lock (tools/migration/pins.py;
// docs/migration.md). Reads no game package.
val checkPins = tasks.register<Exec>("checkPins") {
    group = "verification"
    description = "Holds the locks, crforge's tables and the fork to version.properties (needs Python)."
    dependsOn(checkTables)
    val tables = File(gameTables)
    val arguments = mutableListOf(rootProject.file("tools/migration/pins.py").path, "check", "--fork", forkDir.path)
    if (tables.isDirectory) arguments += listOf("--tables", tables.path)
    runsPython(*arguments.toTypedArray())
}

// Holds the committed baked assets to the bakes' baseline, tools/migration/outputs/, file by file
// (tools/migration/committed.py). Reads git-lfs pointers as the content they name, so it needs no
// LFS download.
val checkCommitted = tasks.register<Exec>("checkCommitted") {
    group = "verification"
    description = "Holds plugin/baked and audio/baked to tools/migration/outputs/ (needs Python)."
    runsPython(rootProject.file("tools/migration/committed.py").path, "check")
}

// The migration tools' own tests (tools/migration/test_migration.py): no game data, a few seconds.
val migrationTests = tasks.register<Exec>("migrationTests") {
    group = "verification"
    description = "Runs the version-move tools' unit tests (needs Python)."
    runsPython(rootProject.file("tools/migration/test_migration.py").path)
}

// The status summary's own tests (tools/status/test_status.py): no game data or network, under a second.
// They also hold every committed parity row's state to the list's states.
val statusTests = tasks.register<Exec>("statusTests") {
    group = "verification"
    description = "Runs the status summary's unit tests (needs Python)."
    runsPython(rootProject.file("tools/status/test_status.py").path)
}

/** The committed baked folders the window, renders and sound read, by module. */
val bakedFolders =
    listOf("plugin/baked/roster", "plugin/baked/hud", "plugin/baked/effects", "plugin/baked/3d", "audio/baked")
        .map { rootProject.file(it) }

// A clone that skipped the git-lfs download holds pointer files where the art is; the plugin would
// then fail on its first image. Say so before anything starts.
val checkBaked = tasks.register("checkBaked") {
    group = "verification"
    description = "Fails, naming git lfs pull, when the committed baked art or sound is missing or not downloaded."
    val folders = bakedFolders
    doLast {
        val pointer = "version https://git-lfs.github.com/spec/v1".toByteArray()
        val missing = folders.filter { !it.isDirectory }
        if (missing.isNotEmpty()) throw GradleException("no committed baked assets at ${missing.joinToString()}")
        val pointers =
            folders.flatMap { folder -> folder.walkTopDown().filter { it.isFile && it.length() < 1024 }.toList() }
                .filter { file -> file.inputStream().use { it.readNBytes(pointer.size) }.contentEquals(pointer) }
        if (pointers.isNotEmpty()) {
            throw GradleException(
                "${pointers.size} committed baked files are git-lfs pointers, not their content " +
                    "(for example ${pointers.first()}). Download them: git lfs install, then git lfs pull",
            )
        }
    }
}

tasks.withType<JavaExec>().configureEach { dependsOn(checkPins) }

/** Reads the committed baked art or sound, so it first checks that they are downloaded. */
fun JavaExec.readsBaked() {
    dependsOn(checkBaked)
}

val replay = rootProject.file("traces/archer-duel.json")

// The headless W-20 gates on every committed trace (SimTracesTest): no window, no bake, no sound.
// They need the game tables; with none at the configured folder the tests are skipped, and say so.
tasks.test {
    dependsOn(checkPins, checkCommitted, migrationTests, statusTests)
    systemProperty("crforge.gameTables", gameTables)
    systemProperty("crforgerender.traces", rootProject.file("traces").path)
    maxHeapSize = "768m"
}

// Plays every committed trace with the host's tick path attached, checks the battle against the
// same battle alone on every tick, and writes each trace's simulation-trace hash to a file. The
// validation (docs/validation.md, `sim`) runs it twice and holds the two files equal (W-20 gate 2 on
// the simulation).
tasks.register<JavaExec>("simTraces") {
    group = "verification"
    description = "Writes every committed trace's simulation-trace hash, the battle gate on (no window)."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.SimTraces")
    systemProperty("crforge.gameTables", gameTables)
    maxHeapSize = "768m"
    args(
        rootProject.file("traces").path,
        (findProperty("crforge.simOut") as String?) ?: layout.buildDirectory.file("sim-traces.txt").get().asFile.path,
    )
}

// Writes traces/archer-duel.json anew: the Archer duel's fixed replay.
tasks.register<JavaExec>("writeTrace") {
    group = "application"
    description = "Plays the scripted Archer battle on the battle core and writes it as a replay."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.WriteTrace")
    systemProperty("crforge.gameTables", gameTables)
    args(replay.path)
}

// Writes traces/roster-battle.json and traces/sweep/ anew, from the committed roster.
tasks.register<JavaExec>("writeRosterTraces") {
    group = "application"
    description = "Plays the scripted roster battles on the battle core and writes them as replays."
    readsBaked()
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.WriteRosterTraces")
    systemProperty("crforge.gameTables", gameTables)
    maxHeapSize = "512m"
    args(rootProject.file("traces").path)
}

// Has OpenAL Soft write its log to a file, where the sound's device report reads which backend it
// played through (AlsoftLog): its API does not say. A log the caller names is left alone.
fun JavaExec.logsOpenAl() {
    if (!providers.environmentVariable("ALSOFT_LOGFILE").isPresent) {
        environment("ALSOFT_LOGFILE", layout.buildDirectory.file("tmp/$name/alsoft.log").get().asFile.path)
        environment("ALSOFT_LOGLEVEL", "3")
        doFirst { layout.buildDirectory.dir("tmp/$name").get().asFile.mkdirs() }
    }
}

fun JavaExec.renders(trace: String, golden: String, defaultOut: String, update: Boolean = project.hasProperty("crforge.updateGolden")) {
    readsBaked()
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.RenderReplay")
    systemProperty("crforge.gameTables", gameTables)
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    systemProperty("java.awt.headless", "true")
    (findProperty("crforge.bottomSide") as String?)?.let { systemProperty("crforgerender.bottomSide", it) }
    if (update) systemProperty("crforgerender.updateGolden", "true")
    // Which refreshes are written as PNG (RenderReplay.frames): all by default; every refresh is
    // painted, read back and hashed whatever this says.
    (findProperty("crforge.frames") as String?)?.let { systemProperty("crforgerender.frames", it) }
    maxHeapSize = "768m"
    args(
        rootProject.file(trace).path,
        (findProperty("crforge.renderOut") as String?) ?: layout.buildDirectory.dir(defaultOut).get().asFile.path,
        rootProject.file(golden).path,
    )
}

/**
 * Registers a scene gate and its update twin, `<name>Update`, which writes the committed hash as
 * -Pcrforge.updateGolden does. Each runs in its own fresh JVM, so `<name>Update <name>` in one Gradle
 * invocation writes the value and then holds it in a second JVM, with one configuration of the
 * build instead of two (tools/validate/validate.sh --update).
 */
fun sceneGate(name: String, what: String, trace: String, golden: String, defaultOut: String) {
    val update =
        tasks.register<JavaExec>("${name}Update") {
            group = "application"
            description = "Writes the scene hash of $trace, as $name -Pcrforge.updateGolden (needs a GL context)."
            renders(trace, golden, defaultOut, update = true)
        }
    tasks.register<JavaExec>(name) {
        group = "application"
        description = what
        renders(trace, golden, defaultOut)
        mustRunAfter(update)
    }
}

// Renders the Archer duel to PNG frames.
sceneGate("renderSlice", "Renders traces/archer-duel.json to PNG frames (needs a GL context).", "traces/archer-duel.json", "traces/archer-duel.scenes.sha256", "render")

// Renders the multi-unit battle to PNG frames, with the same gates as renderSlice.
sceneGate("renderBattle", "Renders traces/roster-battle.json to PNG frames (needs a GL context).", "traces/roster-battle.json", "traces/roster-battle.scenes.sha256", "render-battle")

// Renders the first 3D actor's battle (a MinionGiant meeting a Musketeer and the towers) to PNG
// frames, with the same gates as renderSlice.
sceneGate("renderActor", "Renders traces/minion-giant.json to PNG frames (needs a GL context).", "traces/minion-giant.json", "traces/minion-giant.scenes.sha256", "render-actor")

// Renders the battle of the 3D forms that followed (an evolved ElectroGiant, the hero IceWizard,
// Valkyrie and Tombstone's skeletons) to PNG frames, with the same gates.
sceneGate("renderForms3d", "Renders traces/3d-forms.json to PNG frames (needs a GL context).", "traces/3d-forms.json", "traces/3d-forms.scenes.sha256", "render-forms-3d")

// Renders the battle of the 3D forms whose attack is an ASM Random state (the Ronin and the hero
// Goblins) to PNG frames, with the same gates. Like the other 3D gates it reads the committed 3D
// bake (plugin/baked/3d) and runs no bake of its own.
sceneGate("renderRandom3d", "Renders traces/3d-random.json to PNG frames (needs a GL context).", "traces/3d-random.json", "traces/3d-random.scenes.sha256", "render-random-3d")

// Renders the battle of the 3D forms whose attacks the battle's attack sequence index picks (the
// hero Berserker, through its bear form, and the hero Bowler, with and without its siege) to PNG
// frames, with the same gates.
sceneGate("renderSequences3d", "Renders traces/3d-sequences.json to PNG frames (needs a GL context).", "traces/3d-sequences.json", "traces/3d-sequences.scenes.sha256", "render-sequences-3d")

// Renders the battle of the hero Wizard on the ground, whose wings are effect materials, to PNG
// frames, with the same gates.
sceneGate("renderWings3d", "Renders traces/3d-wings.json to PNG frames (needs a GL context).", "traces/3d-wings.json", "traces/3d-wings.scenes.sha256", "render-wings-3d")

// Renders the battle of the hero Knight, whose states are ASM Selectors on EquipState, shown with
// its shield while the shield is up, to PNG frames, with the same gates.
sceneGate("renderShield3d", "Renders traces/3d-shield.json to PNG frames (needs a GL context).", "traces/3d-shield.json", "traces/3d-shield.scenes.sha256", "render-shield-3d")

// Renders the battle of the evolved Angry Barbarians and the hero Barbarian Barrel, whose states are
// ASM Selectors on PropState, the value the battle sets, to PNG frames, with the same gates.
sceneGate("renderProps3d", "Renders traces/3d-props.json to PNG frames (needs a GL context).", "traces/3d-props.json", "traces/3d-props.scenes.sha256", "render-props-3d")

// Renders the battle of the hero Electro Wizard, the hero Elite Archer and the hero Mega Minion to
// PNG frames, with the same gates.
sceneGate("renderHeroes3d", "Renders traces/3d-heroes.json to PNG frames (needs a GL context).", "traces/3d-heroes.json", "traces/3d-heroes.scenes.sha256", "render-heroes-3d")

// Renders the battle of the hero Dark Prince, which gets off its rhino, on foot without its shield,
// to PNG frames, with the same gates.
sceneGate("renderDarkPrince3d", "Renders traces/3d-darkprince.json to PNG frames (needs a GL context).", "traces/3d-darkprince.json", "traces/3d-darkprince.scenes.sha256", "render-darkprince-3d")

// Renders the card plays' battle (both sides' Lightning, and a Mirror that repeats one) to PNG
// frames, with the same gates: a play's spell effect in each side's version, and a Mirror's two.
sceneGate("renderCardPlays", "Renders traces/card-plays.json to PNG frames (needs a GL context).", "traces/card-plays.json", "traces/card-plays.scenes.sha256", "render-card-plays")

// Writes traces/minion-giant.json, traces/3d-forms.json, traces/3d-random.json,
// traces/3d-sequences.json, traces/3d-wings.json, traces/3d-shield.json, traces/3d-props.json,
// traces/3d-heroes.json and traces/3d-darkprince.json anew: the 3D actors' fixed replays.
tasks.register<JavaExec>("writeActorTrace") {
    group = "application"
    description = "Plays the scripted 3D actor battles on the battle core and writes them as replays."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.WriteActorTrace")
    systemProperty("crforge.gameTables", gameTables)
    maxHeapSize = "512m"
    args(rootProject.file("traces").path)
}

// Writes traces/card-plays.json anew: both sides' Lightning and a Mirror repeating one, the card
// plays' fixed replay (docs/findings/effects.md, "A card play").
tasks.register<JavaExec>("writeCardPlayTrace") {
    group = "application"
    description = "Plays the scripted card-play battle on the battle core and writes it as a replay."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.WriteCardPlayTrace")
    systemProperty("crforge.gameTables", gameTables)
    maxHeapSize = "512m"
    args(rootProject.file("traces").path)
}

// Writes chosen ticks of one replay, the battle gate on: -Pcrforge.trace=<file> -Pcrforge.ticks=<a,b,...>.
tasks.register<JavaExec>("renderStills") {
    group = "application"
    description = "Renders the chosen ticks of a replay to PNG (needs a GL context)."
    renders(
        (findProperty("crforge.trace") as String?) ?: "traces/roster-battle.json",
        "traces/stills-have-no-hash",
        "render-stills",
    )
    systemProperty("crforgerender.ticks", (findProperty("crforge.ticks") as String?) ?: "0")
}

// Plays every sweep battle with the gates on, and reports what the scenes showed. Each battle's scenes
// are held to a file of their own, traces/sweep.scenes/<battle>.sha256, so changes that move different
// battles touch different files; -Pcrforge.battles=sweep-03,sweep-11 plays and holds only those
// battles (the update twin refuses it: an update writes every battle's file).
sceneGate("rosterSweep", "Checks traces/sweep/ and reports which rows showed art (needs a GL context).", "traces/sweep", "traces/sweep.scenes", "render-sweep")
// A sweep battle draws more atlases than the plugin holds by default (sweep-01: 40 atlases, 944 MB
// as RGBA, against 720 MB), so with the default it decodes the same ones again and again. The
// sweep's battles share one set of atlases (CrForgeRenderPlugin.Kept), and it holds 1 GB of them:
// 2 GB decoded a few fewer but held 1.1 GB more for the whole run. What is held changes no pixel
// (docs/validation.md).
tasks.matching { it.name == "rosterSweep" || it.name == "rosterSweepUpdate" }.configureEach {
    (this as JavaExec).systemProperty("crforgerender.atlasMegabytes", "1024")
}
tasks.named<JavaExec>("rosterSweep") {
    (findProperty("crforge.battles") as String?)?.let { systemProperty("crforgerender.battles", it) }
}

// Draws every row alone, and says which drew nothing.
tasks.register<JavaExec>("rosterSheet") {
    group = "application"
    description = "Draws each row of the roster alone to small images (needs a GL context)."
    readsBaked()
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.RosterSheet")
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    systemProperty("java.awt.headless", "true")
    maxHeapSize = "768m"
    args((findProperty("crforge.renderOut") as String?) ?: layout.buildDirectory.dir("render-sheet").get().asFile.path)
}

// Opens crforge's own replay viewer with the plugin on the classpath, in a window: the wall clock's
// path, with crforge's screen as the host, the committed art and the committed sound. With no
// audio device the viewer plays the battle silent.
tasks.register<JavaExec>("runWindow") {
    group = "application"
    description = "Plays traces/roster-battle.json in crforge's replay viewer, drawn by the plugin."
    readsBaked()
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("org.crforge.desktop.DesktopLauncher")
    systemProperty("crforge.tablesRoot", File(gameTables).parent)
    systemProperty("crforge.dataVersion", File(gameTables).name)
    systemProperty("crforge.lockVersion", File(gameTables).name)
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    logsOpenAl()
    maxHeapSize = "768m"
    args("--replay", rootProject.file("traces/roster-battle.json").path)
}

// Plays every replay in traces/ with no window and no audio device, checks that the battle is
// unchanged and that the cues match the committed logs. -Pcrforge.mixdown=<dir> also writes the mix.
// -Pcrforge.only=<name>,... plays and holds only those traces or sweep folders (docs/validation.md).
tasks.register<JavaExec>("audioReplay") {
    group = "application"
    description = "Holds each trace's sound cues to the committed logs (reads the committed sound)."
    readsBaked()
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.AudioReplay")
    systemProperty("crforge.gameTables", gameTables)
    if (project.hasProperty("crforge.updateGolden")) systemProperty("crforgerender.updateGolden", "true")
    (findProperty("crforge.mixdown") as String?)?.let { systemProperty("crforgerender.mixdown", it) }
    (findProperty("crforge.only") as String?)?.let { systemProperty("crforgerender.only", it) }
    maxHeapSize = "768m"
    args(rootProject.file("traces").path)
}

// Plays a trace's sound on the machine's audio device, with no picture: the path no gate covers.
// Names the device that opened and fails, saying why, when none did or it reaches no speaker.
tasks.register<JavaExec>("audioDeviceCheck") {
    group = "application"
    description = "Runs the live audio path on a trace; fails when no real output device opens (needs a display)."
    readsBaked()
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.AudioDeviceCheck")
    systemProperty("crforge.gameTables", gameTables)
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    logsOpenAl()
    maxHeapSize = "512m"
    args(replay.path, (findProperty("crforge.lastTick") as String?) ?: "640")
}
