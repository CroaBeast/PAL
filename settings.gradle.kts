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
    "platform:bukkit",
    "platform:mod",
    "platform:mod:fabric",
    "platform:mod:forge",
    "platform:mod:neoforge",
    "platform:mod:sponge",
    "platform:proxy",
    "platform:proxy:velocity",
    "platform:proxy:bungee"
)

listOf("forge", "fabric", "neoforge", "sponge").forEach { loader ->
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

// "reference" is not an artifact: it is the range that owns the loader's shared source
// tree in the IDE, pinned to the Minecraft version those sources are written against.
// Every output task in it is disabled. See gradle/pal-mod-preprocess.gradle.kts.
includeLoaderRanges("platform:mod:fabric", listOf("legacy", "reference"))
includeSplitContainer("platform:mod:fabric:modern", listOf("java_16", "java_17", "java_21", "java_25"))

includeLoaderRanges("platform:mod:forge", listOf("reference"))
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

includeLoaderRanges("platform:mod:neoforge", listOf("reference"))
includeSplitContainer("platform:mod:neoforge:modern", listOf("java_21", "java_25"))

includeLoaderRanges("platform:mod:sponge", listOf(
    "legacy",
    "modern",
    "reference"
))
