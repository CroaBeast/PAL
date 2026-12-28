plugins {
    id("dev.architectury.loom")
}

if (findProperty("minecraft.version") != null) {
apply(from = "$rootDir/gradle/pal-mod-preprocess.gradle.kts")

// Central script: every range project applies this file.
// Everything range-specific comes from that range's gradle.properties.
val mcVersion = property("minecraft.version") as String
val mcRange = findProperty("pal.minecraft.range") as String? ?: mcVersion
val artifactName = findProperty("pal.artifact.name") as String? ?: "PAL-Forge-$mcRange"
val forgeVersion = property("forge.version") as String
val javaVersion = JavaVersion.toVersion(property("java.version") as String)
val javaRelease = javaVersion.majorVersion.toInt()
val bstatsVersion = property("bstatsVersion") as String
val jbcryptVersion = property("jbcryptVersion") as String

// Minecraft ships unobfuscated from 26.1 on: there are no proguard mappings to resolve
// and nothing to remap, so Loom registers no `mappings` configuration for those entries.
// The switch is fabric.loom.disableObfuscation in that version's properties.
val unobfuscated = (findProperty("fabric.loom.disableObfuscation") as String?).toBoolean()

repositories {
    maven("https://maven.minecraftforge.net/")
    maven("https://maven.parchmentmc.org")
}

base {
    archivesName.set(artifactName)
}

// The root applies shadow to every subproject. On a Forge mod that produces a
// ~100 MB jar with Minecraft inside, which is useless.
tasks.named("shadowJar") {
    enabled = false
}

loom {
    forge {
        mixinConfig("pal.mixins.json")
    }
}

// The root subprojects block pins 1.8. Minecraft needs 17 (1.20.1) or 21 (1.21+).
java {
    sourceCompatibility = javaVersion
    targetCompatibility = javaVersion
    toolchain {
        languageVersion.set(org.gradle.jvm.toolchain.JavaLanguageVersion.of(javaRelease))
    }
}

tasks.withType<JavaCompile>().configureEach {
    if (javaRelease >= 9) options.release.set(javaRelease)
}

tasks.withType<Javadoc>().configureEach {
    if (javaRelease < 9) {
        (options as StandardJavadocDocletOptions).addBooleanOption("html5", false)
    }
}

// PAL's modules are plain jars with no mod metadata, so they are packed inside the
// mod jar. Without this the mod starts and dies with NoClassDefFoundError.
val bundled = listOf(":api", ":protocol", ":protocol:mojang", ":platform:mod")

tasks.named<Jar>("jar") {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    bundled.forEach { path ->
        val target = project(path)
        dependsOn(target.tasks.named("classes"))
        from(target.extensions.getByType<SourceSetContainer>()["main"].output)
    }
}

// mods.toml and pal.mixins.json are shared by every version, so the version-specific
// values are substituted at build time instead of being hardcoded.
tasks.processResources {
    val minecraftDependency = if ('-' in mcRange) {
        val (from, to) = mcRange.split('-', limit = 2)
        "[$from,$to]"
    } else {
        "[$mcRange]"
    }
    val props = mapOf(
        "version" to project.version.toString(),
        "minecraft_version" to mcVersion,
        "minecraft_dependency" to minecraftDependency,
        "forge_major" to forgeVersion.substringBefore('.'),
        // Mixin refuses to load classes compiled above its compatibility level.
        "mixin_compat" to "JAVA_${javaVersion.majorVersion}"
    )
    inputs.properties(props)
    filesMatching(listOf("META-INF/mods.toml", "pal.mixins.json")) { expand(props) }
}

dependencies {
    "minecraft"("com.mojang:minecraft:$mcVersion")
    if (!unobfuscated) "mappings"(loom.officialMojangMappings())
    "forge"("net.minecraftforge:forge:$mcVersion-$forgeVersion")

    implementation(project(":platform:mod"))

    // The driver ships inside the jar: Forge has no runtime library downloading.
    implementation("org.xerial:sqlite-jdbc:3.53.1.0")
    implementation("org.mindrot:jbcrypt:$jbcryptVersion")
    implementation("org.bstats:bstats-base:$bstatsVersion")
    include("org.xerial:sqlite-jdbc:3.53.1.0")
    include("org.mindrot:jbcrypt:$jbcryptVersion")
    include("org.bstats:bstats-base:$bstatsVersion")
}
}
