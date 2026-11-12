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

/** The folder of built game tables: crforge's cache, as its build makes them. */
val gameTables =
    (findProperty("crforge.gameTables") as String?)
        ?: "${System.getProperty("user.home")}/.crforge/tables/${gameVersion.getProperty("dataVersion")}"

/** The crforge checkout, as settings.gradle.kts finds it. */
val forkDir =
    rootProject.file(
        (findProperty("crforge.fork") as String?) ?: providers.environmentVariable("CRFORGE_FORK").getOrElse("../crforge-fork"),
    )

// Holds the version inputs to version.properties before anything reads the tables: every lock's
// data version, the tables' build.properties (their folder name alone decides nothing) and the
// fork's crforge-data.lock (tools/migration/pins.py; docs/migration.md). Reads no game package.
val checkPins = tasks.register<Exec>("checkPins") {
    group = "verification"
    description = "Holds the locks, crforge's tables and the fork to version.properties."
    val python = (findProperty("crforge.python") as String?) ?: "python3"
    val tables = File(gameTables)
    val command = mutableListOf(python, "-I", rootProject.file("tools/migration/pins.py").path, "check", "--fork", forkDir.path)
    if (tables.isDirectory) command += listOf("--tables", tables.path)
    commandLine(command)
}

// The migration tools' own tests (tools/migration/test_migration.py): no game data, a few seconds.
val migrationTests = tasks.register<Exec>("migrationTests") {
    group = "verification"
    description = "Runs the version-move tools' unit tests."
    val python = (findProperty("crforge.python") as String?) ?: "python3"
    commandLine(python, "-I", rootProject.file("tools/migration/test_migration.py").path)
}

tasks.withType<JavaExec>().configureEach { dependsOn(checkPins) }

val replay = rootProject.file("traces/archer-duel.json")

// The headless W-20 gates on every committed trace (SimTracesTest): no window, no bake, no sound.
// They need the game tables; with none at the configured folder the tests are skipped, and say so.
tasks.test {
    dependsOn(checkPins, migrationTests)
    systemProperty("crforge.gameTables", gameTables)
    systemProperty("crforgerender.traces", rootProject.file("traces").path)
    maxHeapSize = "768m"
}

// Plays every committed trace with the host's tick path attached, checks the battle against the
// same battle alone on every tick, and writes each trace's simulation-trace hash to a file. The
// staging validation runs it twice and holds the two files equal (W-20 gate 2 on the simulation).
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

// Writes traces/roster-battle.json and traces/sweep/ anew, from the bake's roster.
tasks.register<JavaExec>("writeRosterTraces") {
    group = "application"
    description = "Plays the scripted roster battles on the battle core and writes them as replays."
    dependsOn(":plugin:bake")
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

fun JavaExec.renders(trace: String, golden: String, defaultOut: String) {
    dependsOn(":plugin:bake")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.RenderReplay")
    systemProperty("crforge.gameTables", gameTables)
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    systemProperty("java.awt.headless", "true")
    (findProperty("crforge.bottomSide") as String?)?.let { systemProperty("crforgerender.bottomSide", it) }
    if (project.hasProperty("crforge.updateGolden")) systemProperty("crforgerender.updateGolden", "true")
    maxHeapSize = "768m"
    args(
        rootProject.file(trace).path,
        (findProperty("crforge.renderOut") as String?) ?: layout.buildDirectory.dir(defaultOut).get().asFile.path,
        rootProject.file(golden).path,
    )
}

// Renders the Archer duel to PNG frames.
tasks.register<JavaExec>("renderSlice") {
    group = "application"
    description = "Renders traces/archer-duel.json to PNG frames (needs a GL context and `bake`)."
    renders("traces/archer-duel.json", "traces/archer-duel.scenes.sha256", "render")
}

// Renders the multi-unit battle to PNG frames, with the same gates as renderSlice.
tasks.register<JavaExec>("renderBattle") {
    group = "application"
    description = "Renders traces/roster-battle.json to PNG frames (needs a GL context and `bake`)."
    renders("traces/roster-battle.json", "traces/roster-battle.scenes.sha256", "render-battle")
}

// Renders the first 3D actor's battle (a MinionGiant meeting a Musketeer and the towers) to PNG
// frames, with the same gates as renderSlice. Needs `bake3d` as well as `bake`.
tasks.register<JavaExec>("renderActor") {
    group = "application"
    description = "Renders traces/minion-giant.json to PNG frames (needs a GL context, `bake` and `bake3d`)."
    dependsOn(":plugin:bake3d")
    renders("traces/minion-giant.json", "traces/minion-giant.scenes.sha256", "render-actor")
}

// Renders the battle of the 3D forms that followed (an evolved ElectroGiant, the hero IceWizard,
// Valkyrie and Tombstone's skeletons) to PNG frames, with the same gates. Needs `bake3d` as well.
tasks.register<JavaExec>("renderForms3d") {
    group = "application"
    description = "Renders traces/3d-forms.json to PNG frames (needs a GL context, `bake` and `bake3d`)."
    dependsOn(":plugin:bake3d")
    renders("traces/3d-forms.json", "traces/3d-forms.scenes.sha256", "render-forms-3d")
}

// Renders the battle of the 3D forms whose attack is an ASM Random state (the Ronin and the hero
// Goblins) to PNG frames, with the same gates. Needs `bake3d` as well.
tasks.register<JavaExec>("renderRandom3d") {
    group = "application"
    description = "Renders traces/3d-random.json to PNG frames (needs a GL context, `bake` and `bake3d`)."
    dependsOn(":plugin:bake3d")
    renders("traces/3d-random.json", "traces/3d-random.scenes.sha256", "render-random-3d")
}

// Writes traces/minion-giant.json, traces/3d-forms.json and traces/3d-random.json anew: the 3D
// actors' fixed replays.
tasks.register<JavaExec>("writeActorTrace") {
    group = "application"
    description = "Plays the scripted 3D actor battles on the battle core and writes them as replays."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.WriteActorTrace")
    systemProperty("crforge.gameTables", gameTables)
    maxHeapSize = "512m"
    args(rootProject.file("traces").path)
}

// Writes chosen ticks of one replay, the battle gate on: -Pcrforge.trace=<file> -Pcrforge.ticks=<a,b,...>.
tasks.register<JavaExec>("renderStills") {
    group = "application"
    description = "Renders the chosen ticks of a replay to PNG (needs a GL context and `bake`)."
    renders(
        (findProperty("crforge.trace") as String?) ?: "traces/roster-battle.json",
        "traces/stills-have-no-hash",
        "render-stills",
    )
    systemProperty("crforgerender.ticks", (findProperty("crforge.ticks") as String?) ?: "0")
}

// Plays every sweep battle with the gates on, and reports what the scenes showed.
tasks.register<JavaExec>("rosterSweep") {
    group = "application"
    description = "Checks traces/sweep/ and reports which rows showed art (needs a GL context and `bake`)."
    renders("traces/sweep", "traces/sweep.scenes.sha256", "render-sweep")
}

// Draws every row alone, and says which drew nothing.
tasks.register<JavaExec>("rosterSheet") {
    group = "application"
    description = "Draws each row of the roster alone to small images (needs a GL context and `bake`)."
    dependsOn(":plugin:bake")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.RosterSheet")
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    systemProperty("java.awt.headless", "true")
    maxHeapSize = "768m"
    args((findProperty("crforge.renderOut") as String?) ?: layout.buildDirectory.dir("render-sheet").get().asFile.path)
}

// Opens crforge's own replay viewer with the plugin on the classpath, in a window: the wall clock's
// path, with crforge's screen as the host. Its sound is whatever `:audio:bake` has baked; with none,
// the viewer is silent, so a sound bake that cannot run never stops it.
tasks.register<JavaExec>("runWindow") {
    group = "application"
    description = "Plays traces/roster-battle.json in crforge's replay viewer, drawn by the plugin."
    dependsOn(":plugin:bake")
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
tasks.register<JavaExec>("audioReplay") {
    group = "application"
    description = "Holds each trace's sound cues to the committed logs (needs `:audio:bake`)."
    dependsOn(":audio:bake")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.AudioReplay")
    systemProperty("crforge.gameTables", gameTables)
    if (project.hasProperty("crforge.updateGolden")) systemProperty("crforgerender.updateGolden", "true")
    (findProperty("crforge.mixdown") as String?)?.let { systemProperty("crforgerender.mixdown", it) }
    maxHeapSize = "768m"
    args(rootProject.file("traces").path)
}

// Plays a trace's sound on the machine's audio device, with no picture: the path no gate covers.
// Names the device that opened and fails, saying why, when none did or it reaches no speaker.
tasks.register<JavaExec>("audioDeviceCheck") {
    group = "application"
    description = "Runs the live audio path on a trace; fails when no real output device opens (needs a display)."
    dependsOn(":audio:bake")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.AudioDeviceCheck")
    systemProperty("crforge.gameTables", gameTables)
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    logsOpenAl()
    maxHeapSize = "512m"
    args(replay.path, (findProperty("crforge.lastTick") as String?) ?: "640")
}
