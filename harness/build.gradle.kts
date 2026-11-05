plugins {
    application
}

dependencies {
    implementation(project(":plugin"))
    implementation("org.crforge:presentation-api:1.0-SNAPSHOT")
    implementation("org.crforge:core:1.0-SNAPSHOT")
    implementation("org.crforge:desktop:1.0-SNAPSHOT")
    implementation("com.badlogicgames.gdx:gdx:1.14.2")
    implementation("com.badlogicgames.gdx:gdx-backend-lwjgl3:1.14.2")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.22.2")
}

/** The folder of built game tables: crforge's cache, as its build makes them. */
val gameTables =
    (findProperty("crforge.gameTables") as String?)
        ?: "${System.getProperty("user.home")}/.crforge/tables/16.635.3"

val replay = rootProject.file("traces/archer-duel.json")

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

fun JavaExec.renders(trace: String, golden: String, defaultOut: String) {
    dependsOn(":plugin:bake")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.RenderReplay")
    systemProperty("crforge.gameTables", gameTables)
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    systemProperty("java.awt.headless", "true")
    (findProperty("crforge.bottomSide") as String?)?.let { systemProperty("crforgerender.bottomSide", it) }
    if (project.hasProperty("crforge.updateGolden")) systemProperty("crforgerender.updateGolden", "true")
    // A full render writes gigabytes of frames: these write only some, with every gate still on.
    (findProperty("crforge.ticks") as String?)?.let { systemProperty("crforgerender.ticks", it) }
    (findProperty("crforge.everyRefresh") as String?)?.let { systemProperty("crforgerender.everyRefresh", it) }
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

// Renders any replay with the gates on and takes its scene hash as given: -Pcrforge.trace=<replay>,
// -Pcrforge.ticks=100-120,400-440. For looking, not a golden.
tasks.register<JavaExec>("renderTrace") {
    group = "application"
    description = "Renders one replay's chosen ticks to PNG frames (needs a GL context and `bake`)."
    renders((findProperty("crforge.trace") as String?) ?: "traces/roster-battle.json", "build/render-trace.scenes.sha256", "render-trace")
    systemProperty("crforgerender.updateGolden", "true")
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
// path, with crforge's screen as the host.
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
    maxHeapSize = "768m"
    args("--replay", rootProject.file("traces/roster-battle.json").path)
}
