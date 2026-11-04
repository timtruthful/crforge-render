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

// Writes traces/archer-duel.json anew: the fixed replay the renders are made from.
tasks.register<JavaExec>("writeTrace") {
    group = "application"
    description = "Plays the scripted Archer battle on the battle core and writes it as a replay."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("crforgerender.harness.WriteTrace")
    systemProperty("crforge.gameTables", gameTables)
    args(replay.path)
}

// Renders the replay through the real host and the plugin, offscreen, to -Pcrforge.renderOut.
tasks.register<JavaExec>("renderSlice") {
    group = "application"
    description = "Renders traces/archer-duel.json to PNG frames (needs a GL context and `bake`)."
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
        replay.path,
        (findProperty("crforge.renderOut") as String?) ?: layout.buildDirectory.dir("render").get().asFile.path,
        rootProject.file("traces/archer-duel.scenes.sha256").path,
    )
}

// Opens crforge's own replay viewer with the plugin on the classpath, in a window: the wall clock's
// path, with crforge's screen as the host.
tasks.register<JavaExec>("runWindow") {
    group = "application"
    description = "Plays traces/archer-duel.json in crforge's replay viewer, drawn by the plugin."
    dependsOn(":plugin:bake")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("org.crforge.desktop.DesktopLauncher")
    systemProperty("crforge.tablesRoot", File(gameTables).parent)
    systemProperty("crforge.dataVersion", File(gameTables).name)
    systemProperty("crforge.lockVersion", File(gameTables).name)
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    maxHeapSize = "768m"
    args("--replay", replay.path)
}
