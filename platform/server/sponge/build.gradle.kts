import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

// One artifact for every SpongeAPI line PAL supports: API 8 (Minecraft 1.16.5) through
// API 20 (26.2). See MATRIX.md for what moved across that span and how each one is
// answered.
//
// Sponge needs Minecraft for one reason only: the premium gate is a mixin on vanilla's
// login handler. VanillaGradle supplies it with Mojang mappings and no loader attached,
// which is what SpongeVanilla itself runs, so nothing has to be remapped on the way out.
plugins {
    id("org.spongepowered.gradle.vanilla")
}

val annotationsVersion = property("annotationsVersion") as String
val bstatsVersion = property("bstatsVersion") as String
val jbcryptVersion = property("jbcryptVersion") as String
val lombokVersion = property("lombokVersion") as String

// The floor of the range decides both pins. SpongeAPI 8 is what 1.16.5 ships, and that
// Minecraft is the oldest set of mixin targets PAL has to hit; everything newer kept the
// target class names and the injected methods' descriptors. Compiling against the floor
// is what keeps the jar loadable on the floor: Java 8 bytecode runs on every JVM above it.
val minecraftVersion = "1.16.5"
val spongeApiVersion = "8.2.0"
val javaRelease = 8

// What the plugin metadata declares, which is not what it compiles against: the loader
// would otherwise refuse a perfectly compatible API line only because PAL was built
// against one representative release. 21 is excluded, not predicted.
val spongeApiRange = "[8.0,21.0)"

// The newest API the sources still have to link against, and the JDK that can read it.
// See the compileAgainstModernApi task.
val modernApiVersion = "12.0.0"
val modernApiJava = 25

base {
    archivesName.set("PAL-Sponge")
}

repositories {
    maven("https://repo.spongepowered.org/repository/maven-public/")
}

minecraft {
    version(minecraftVersion)
    platform(org.spongepowered.gradle.vanilla.repository.MinecraftPlatform.SERVER)
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(javaRelease))
    }
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).addBooleanOption("html5", false)
}

// Only the modern-API check reads this; nothing here ends up in the jar.
val modernApi = configurations.create("modernApi")
val modernApiProcessor = configurations.create("modernApiProcessor")

dependencies {
    compileOnly("org.spongepowered:spongeapi:$spongeApiVersion")
    annotationProcessor("org.spongepowered:spongeapi:$spongeApiVersion")

    // Mixin without its annotation processor, on purpose. SpongeVanilla runs Mojang-mapped
    // and this compiles against Mojang-mapped Minecraft, so there is nothing to remap and
    // no refmap to generate. The processor does not accept that: it loads
    // ObfuscationServiceMCP, which only knows searge and notch, and fails the build
    // demanding an obfuscation mapping for a target that is already correct.
    //
    // The cost is that the injection targets are checked when Sponge loads the mixin
    // rather than at compile time, so a signature that moves in a new Minecraft release
    // shows up as a startup failure. The boot matrix in local-network is what catches it.
    compileOnly("org.spongepowered:mixin:0.8.5")

    implementation(project(":platform:mod"))
    implementation("org.bstats:bstats-sponge:$bstatsVersion")
    implementation("org.xerial:sqlite-jdbc:3.53.1.0")
    implementation("org.mindrot:jbcrypt:$jbcryptVersion")

    modernApi("org.spongepowered:spongeapi:$modernApiVersion")
    modernApi("org.bstats:bstats-sponge:$bstatsVersion")
    modernApi("org.jetbrains:annotations:$annotationsVersion")
    modernApi(project(":platform:mod"))
    modernApi("org.projectlombok:lombok:$lombokVersion")
    modernApiProcessor("org.projectlombok:lombok:$lombokVersion")
}

// What the second artifact used to buy, without shipping a second artifact. The SpongeAPI
// members that moved between API 8 and API 12 are resolved at runtime now (see
// compat/SpongeApi.java), and nothing would catch the next one moving except compiling
// the same sources against the newer API. This does exactly that and produces no output
// anyone loads. Mixins are excluded: they link against Minecraft, not SpongeAPI.
val compileAgainstModernApi = tasks.register<JavaCompile>("compileAgainstModernApi") {
    group = "verification"
    description = "Compiles the plugin sources against SpongeAPI $modernApiVersion to prove the single jar still links there."

    // Everything that links against Minecraft instead of SpongeAPI is out of scope here:
    // the mixins and the vanilla accessors they read through.
    source = fileTree("src/main/java").matching {
        exclude("**/mixin/**", "**/compat/VanillaPackets.java")
    }
    classpath = modernApi
    options.annotationProcessorPath = modernApiProcessor
    destinationDirectory.set(layout.buildDirectory.dir("classes/java/modern-api-check"))

    javaCompiler.set(javaToolchains.compilerFor {
        languageVersion.set(JavaLanguageVersion.of(modernApiJava))
    })
    options.release.set(javaRelease)
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:-options")
}

tasks.check {
    dependsOn(compileAgainstModernApi)
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("PAL-Sponge")
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    relocate("org.bstats", "com.bitaspire.libs.bstats")

    // META-INF/versions is sqlite-jdbc's multi-release GraalVM support: three Java 9 class
    // files a Minecraft server never loads. Sponge 7 reads every .class in a plugin jar with
    // an ASM that stops at Java 8, so those three abort its PluginScanner and take the whole
    // server down before it reaches the plugin list.
    exclude("META-INF/maven/**", "META-INF/versions/**", "org/intellij/**", "org/jetbrains/**", "LICENSE*", "NOTICE*", "README*")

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
        "sponge_api_dependency" to spongeApiRange
    )
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("META-INF/sponge_plugins.json") { expand(props) }
}
