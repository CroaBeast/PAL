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
    "api", "core",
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

// "modern" outgrew being one artifact: the Java release a server can load a class file
// with tracks Minecraft version, so "modern" is a noop container (same trick as the
// loader root) and each Java bracket it actually ships is a range one level under it.
fun includeModernSplit(loaderPath: String, javaRanges: List<String>) {
    val modernPath = "$loaderPath:modern"
    include(modernPath)
    project(":$modernPath").buildFileName = "noop.gradle.kts"
    includeLoaderRanges(modernPath, javaRanges, "../../build.gradle.kts")
}

// "reference" is not an artifact: it is the range that owns the loader's shared source
// tree in the IDE, pinned to the Minecraft version those sources are written against.
// Every output task in it is disabled. See gradle/pal-mod-preprocess.gradle.kts.
includeLoaderRanges("platform:mod:fabric", listOf("legacy", "reference"))
includeModernSplit("platform:mod:fabric", listOf("java_16", "java_17", "java_21", "java_25"))

includeLoaderRanges("platform:mod:forge", listOf("legacy", "reference"))
includeModernSplit("platform:mod:forge", listOf("java_17", "java_21", "java_25"))

includeLoaderRanges("platform:mod:neoforge", listOf("reference"))
includeModernSplit("platform:mod:neoforge", listOf("java_21", "java_25"))

includeLoaderRanges("platform:mod:sponge", listOf(
    "legacy",
    "modern",
    "reference"
))
