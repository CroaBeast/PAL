import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

// Central script: every Sponge range project applies this file, the same way the Fabric,
// Forge and NeoForge ranges do. Everything range-specific comes from that range's
// gradle.properties.
//
// Sponge needs Minecraft for one reason only: the premium gate is a mixin on vanilla's
// login handler. VanillaGradle supplies it with Mojang mappings and no loader attached,
// which is what SpongeVanilla itself runs, so nothing has to be remapped on the way out.
plugins {
    id("org.spongepowered.gradle.vanilla")
}

if (findProperty("minecraft.version") != null) {
apply(from = "$rootDir/gradle/pal-mod-preprocess.gradle.kts")

val mcVersion = property("minecraft.version") as String
val mcRange = findProperty("pal.minecraft.range") as String? ?: mcVersion
val artifactName = findProperty("pal.artifact.name") as String? ?: "PAL-Sponge-$mcRange"
val spongeApiVersion = property("pal.sponge.api") as String
val spongeApiDependency = findProperty("pal.sponge.api.dependency") as String? ?: spongeApiVersion
val javaVersion = JavaVersion.toVersion(property("java.version") as String)
val javaRelease = javaVersion.majorVersion.toInt()

repositories {
    maven("https://repo.spongepowered.org/repository/maven-public/")
}

base {
    archivesName.set(artifactName)
}

minecraft {
    version(mcVersion)
    platform(org.spongepowered.gradle.vanilla.repository.MinecraftPlatform.SERVER)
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

dependencies {
    compileOnly("org.spongepowered:spongeapi:$spongeApiVersion")
    annotationProcessor("org.spongepowered:spongeapi:$spongeApiVersion")

    // Mixin without its annotation processor, on purpose. SpongeVanilla runs Mojang-mapped
    // and this compiles against Mojang-mapped Minecraft, so there is nothing to remap and
    // no refmap to generate. The processor does not accept that: it loads
    // ObfuscationServiceMCP, which only knows searge and notch, and fails the build
    // demanding an obfuscation mapping for a target that is already correct.
    //
    // The cost is that the @Redirect target is checked when Sponge loads the mixin rather
    // than at compile time, so a signature that moves in a new Minecraft release shows up
    // as a startup failure. That is what the range matrix is for.
    compileOnly("org.spongepowered:mixin:0.8.5")

    implementation(project(":platform:mod"))
    implementation("org.bstats:bstats-sponge:3.1.0")
    implementation("org.xerial:sqlite-jdbc:3.53.1.0")
    implementation("org.mindrot:jbcrypt:0.4")
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set(artifactName)
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    relocate("org.bstats", "com.bitaspire.libs.bstats")

    exclude("META-INF/maven/**", "org/intellij/**", "org/jetbrains/**", "LICENSE*", "NOTICE*", "README*")

    // How a Sponge plugin declares a mixin. VanillaTransformationService offers every
    // plugin jar to the Mixin service and reads this attribute; the plugin metadata json
    // has no say in it. Without the attribute the config is simply never applied.
    manifest {
        attributes(mapOf("MixinConfigs" to "pal.mixins.json"))
    }
}

tasks.build {
    dependsOn(tasks.named("shadowJar"))
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version.toString(),
        "minecraft_version" to mcVersion,
        "sponge_api" to spongeApiVersion,
        "sponge_api_dependency" to spongeApiDependency,
        "java_version" to javaVersion.majorVersion,
        "mixin_compat" to "JAVA_${javaVersion.majorVersion}"
    )
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching(listOf("META-INF/sponge_plugins.json", "pal.mixins.json")) { expand(props) }
}
}
