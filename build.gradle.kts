import java.util.Properties

// The game version under work, named once in version.properties (docs/migration.md). Every module
// reads it from here: `rootProject.extra["gameVersion"]`.
val gameVersion = Properties().apply { file("version.properties").inputStream().use { load(it) } }
for (key in listOf("dataVersion", "contentSha", "package", "innerApk")) {
    require(!gameVersion.getProperty(key).isNullOrBlank()) { "version.properties names no $key" }
}
extra["gameVersion"] = gameVersion

allprojects {
    group = "crforgerender"
    version = "0.1.0"

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "java")

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
    }

    tasks.withType<Test> {
        useJUnitPlatform()
    }
}

// The plugin and the sound module find their baked folders by the data version, so each gets it as
// a generated constant, GameVersion.DATA_VERSION, rather than writing it out.
for ((module, javaPackage) in listOf(":audio" to "crforgerender.audio", ":plugin" to "crforgerender")) {
    project(module) {
        val dataVersion = gameVersion.getProperty("dataVersion")
        val generated = layout.buildDirectory.dir("generated/sources/gameVersion/java")
        val source = tasks.register("gameVersionSource") {
            description = "Writes GameVersion.java from version.properties."
            inputs.property("dataVersion", dataVersion)
            outputs.dir(generated)
            doLast {
                val file = generated.get().file(javaPackage.replace('.', '/') + "/GameVersion.java").asFile
                file.parentFile.mkdirs()
                file.writeText(
                    """
                    |package $javaPackage;
                    |
                    |/** The game version under work, from version.properties at the repository root (generated). */
                    |public final class GameVersion {
                    |  /** The data version the baked folders are named for. */
                    |  public static final String DATA_VERSION = "$dataVersion";
                    |
                    |  private GameVersion() {}
                    |}
                    |""".trimMargin(),
                )
            }
        }
        extensions.configure<SourceSetContainer> { named("main") { java.srcDir(source) } }
    }
}
