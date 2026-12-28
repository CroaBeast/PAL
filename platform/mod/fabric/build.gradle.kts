plugins {
    id("dev.architectury.loom")
}

if (findProperty("minecraft.version") != null) {
apply(from = "$rootDir/gradle/pal-mod-preprocess.gradle.kts")

// Central script: every range project applies this file.
// Everything range-specific comes from that range's gradle.properties.
val mcVersion = property("minecraft.version") as String
val mcRange = findProperty("pal.minecraft.range") as String? ?: mcVersion
val artifactName = findProperty("pal.artifact.name") as String? ?: "PAL-Fabric-$mcRange"
val loaderVersion = property("fabric.loader.version") as String
val fabricApiVersion = property("fabric.api.version") as String
val javaVersion = JavaVersion.toVersion(property("java.version") as String)
val javaRelease = javaVersion.majorVersion.toInt()
val bstatsVersion = property("bstatsVersion") as String
val jbcryptVersion = property("jbcryptVersion") as String
val embeddedLibraries = configurations.create("embeddedLibraries") {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
}

// Minecraft ships unobfuscated from 26.1 on: there are no proguard mappings to resolve
// and nothing to remap, so Loom registers neither the `mappings` configuration nor the
// `mod*` ones. The switch is fabric.loom.disableObfuscation in that version's properties.
val unobfuscated = (findProperty("fabric.loom.disableObfuscation") as String?).toBoolean()
val modConfiguration = if (unobfuscated) "implementation" else "modImplementation"

repositories {
    maven("https://maven.fabricmc.net/")
}

base {
    archivesName.set(artifactName)
}

// The root applies shadow to every subproject, which on a Loom project produces a
// jar with Minecraft inside.
tasks.named("shadowJar") {
    enabled = false
}

// The root subprojects block pins 1.8. Minecraft needs 8 (1.14-1.16.5), 16 (1.17.1),
// 17 (1.18.2-1.20.4) or 21 (1.20.6+).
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
    from({ embeddedLibraries.map { zipTree(it) } })
    exclude("META-INF/*.RSA", "META-INF/*.SF", "META-INF/*.DSA", "META-INF/maven/**")
}

// fabric.mod.json and pal.mixins.json are shared by every version, so the
// version-specific values are substituted at build time.
tasks.processResources {
    val minecraftDependency = if ('-' in mcRange) {
        val (from, to) = mcRange.split('-', limit = 2)
        ">=$from <=$to"
    } else {
        mcRange
    }
    val props = mapOf(
        "version" to project.version.toString(),
        "minecraft_version" to mcVersion,
        "minecraft_dependency" to minecraftDependency,
        "loader_version" to loaderVersion,
        "java_version" to javaVersion.majorVersion,
        // Mixin refuses to load classes compiled above its compatibility level.
        "mixin_compat" to "JAVA_${javaVersion.majorVersion}",
        // Fabric API published itself under the mod id "fabric" until it rebranded
        // around 1.19; a range compiled against one of those older releases has to
        // depend on that id or Fabric Loader reports the dependency as missing.
        "fabric_api_id" to (findProperty("fabric.api.dependency.id") as String? ?: "fabric-api")
    )
    inputs.properties(props)
    filesMatching(listOf("fabric.mod.json", "pal.mixins.json")) { expand(props) }
}

dependencies {
    "minecraft"("com.mojang:minecraft:$mcVersion")
    if (!unobfuscated) "mappings"(loom.officialMojangMappings())
    modConfiguration("net.fabricmc:fabric-loader:$loaderVersion")
    modConfiguration("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    implementation(project(":platform:mod"))

    // The driver ships inside the jar: Fabric has no runtime library downloading.
    implementation("org.xerial:sqlite-jdbc:3.53.1.0")
    implementation("org.mindrot:jbcrypt:$jbcryptVersion")
    implementation("org.bstats:bstats-base:$bstatsVersion")
    embeddedLibraries("org.xerial:sqlite-jdbc:3.53.1.0")
    embeddedLibraries("org.mindrot:jbcrypt:$jbcryptVersion")
    include("org.bstats:bstats-base:$bstatsVersion")
}
}
