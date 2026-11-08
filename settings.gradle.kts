plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "crforge-render"

// The crforge fork this plugin builds against, as an included build: its presentation API for the
// plugin, and for the harness the real host that loads a plugin and the battle core that plays a
// replay. -Pcrforge.fork=<dir> or CRFORGE_FORK names the checkout; by default it sits beside this
// one, as both do under firstmate's projects/. Its Gradle task output is written into that checkout.
val fork =
    file(
        providers.gradleProperty("crforge.fork")
            .orElse(providers.environmentVariable("CRFORGE_FORK"))
            .getOrElse("../crforge-fork"),
    )
require(fork.resolve("presentation-api").isDirectory) {
    "no crforge fork with a presentation-api at $fork: name it with -Pcrforge.fork=<dir> or CRFORGE_FORK"
}
includeBuild(fork)

include("audio")
include("plugin")
include("harness")
