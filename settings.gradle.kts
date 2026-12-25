pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.architectury.dev/")
        maven("https://maven.fabricmc.net/")
        maven("https://maven.minecraftforge.net/")
        // VanillaGradle, for the Sponge ranges: Minecraft with Mojang mappings and no
        // loader, which is what a SpongeAPI plugin needs to compile a mixin against.
        maven("https://repo.spongepowered.org/repository/maven-public/")
    }
}

rootProject.name = "PAL"

include(
    "api",
    "protocol",
    "protocol:mojang",
    "protocol:bukkit",
    "protocol:proxy",
    "platform:server:bukkit",
    "platform:server:sponge",
    "platform:mod",
    "platform:mod:fabric",
    "platform:mod:forge",
    "platform:mod:neoforge",
    "platform:proxy",
    "platform:proxy:velocity",
    "platform:proxy:bungeecord"
)

listOf("forge", "fabric", "neoforge").forEach { loader ->
    project(":platform:mod:$loader").buildFileName = "noop.gradle.kts"
}

fun includeLoaderRanges(path: String, ranges: List<String>, buildScript: String = "../build.gradle.kts") {
    val baseDir = path.replace(':', '/')
    ranges.forEach { range ->
        val projectPath = "$path:$range"
        include(projectPath)
        project(":$projectPath").projectDir = file("$baseDir/$range")
        project(":$projectPath").buildFileName = buildScript
    }
}

// Some loader groups are containers rather than artifacts. The Java release a server can
// load tracks Minecraft's own requirements, so each bracket that actually ships is a range
// one level under the container.
fun includeSplitContainer(containerPath: String, javaRanges: List<String>) {
    include(containerPath)
    project(":$containerPath").buildFileName = "noop.gradle.kts"
    includeLoaderRanges(containerPath, javaRanges, "../../build.gradle.kts")
}

includeLoaderRanges("platform:mod:fabric", listOf("legacy"))
includeSplitContainer("platform:mod:fabric:modern", listOf("java_16", "java_17", "java_21", "java_25"))

includeSplitContainer("platform:mod:forge:legacy", listOf(
    "java_8",
    "java_16",
    "java_17"
))
includeSplitContainer("platform:mod:forge:modern", listOf(
    "java_17",
    "java_21",
    "java_25"
))

includeSplitContainer("platform:mod:neoforge:modern", listOf("java_21", "java_25"))
