plugins {
    id("dev.architectury.loom")
}

if (findProperty("minecraft.version") != null) {
apply(from = "$rootDir/gradle/pal-mod-preprocess.gradle.kts")

val mcVersion = property("minecraft.version") as String
val mcRange = findProperty("pal.minecraft.range") as String? ?: mcVersion
val artifactName = findProperty("pal.artifact.name") as String? ?: "PAL-NeoForge-$mcRange"
val neoVersion = property("neoforge.version") as String
val javaVersion = JavaVersion.toVersion(property("java.version") as String)
val javaRelease = javaVersion.majorVersion.toInt()
val bstatsVersion = property("bstatsVersion") as String
val jbcryptVersion = property("jbcryptVersion") as String

// See the Forge script: 26.x is unobfuscated, so Loom registers no `mappings`
// configuration for those entries.
val unobfuscated = (findProperty("fabric.loom.disableObfuscation") as String?).toBoolean()

repositories {
    maven("https://maven.neoforged.net/releases/")
}

base {
    archivesName.set(artifactName)
}

tasks.named("shadowJar") {
    enabled = false
}

loom {
    neoForge {}
}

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

val bundled = listOf(":api", ":protocol", ":protocol:mojang", ":platform:mod")

tasks.named<Jar>("jar") {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    bundled.forEach { path ->
        val target = project(path)
        dependsOn(target.tasks.named("classes"))
        from(target.extensions.getByType<SourceSetContainer>()["main"].output)
    }
}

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
        "neo_major" to neoVersion.substringBefore('.'),
        // Mixin refuses to load classes compiled above its compatibility level.
        "mixin_compat" to "JAVA_${javaVersion.majorVersion}"
    )
    inputs.properties(props)
    filesMatching(listOf("META-INF/neoforge.mods.toml", "pal.mixins.json")) { expand(props) }
}

dependencies {
    "minecraft"("com.mojang:minecraft:$mcVersion")
    if (!unobfuscated) "mappings"(loom.officialMojangMappings())
    "neoForge"("net.neoforged:neoforge:$neoVersion")

    implementation(project(":platform:mod"))

    implementation("org.xerial:sqlite-jdbc:3.53.1.0")
    implementation("org.mindrot:jbcrypt:$jbcryptVersion")
    implementation("org.bstats:bstats-base:$bstatsVersion")
    include("org.xerial:sqlite-jdbc:3.53.1.0")
    include("org.mindrot:jbcrypt:$jbcryptVersion")
    include("org.bstats:bstats-base:$bstatsVersion")
}
}
