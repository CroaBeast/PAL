import io.freefair.gradle.plugins.lombok.tasks.Delombok

plugins {
    base
    id("io.freefair.lombok") version "9.4.0" apply false
    id("com.gradleup.shadow") version "9.4.1" apply false
    // One Loom for Forge and Fabric, declared here on purpose. Two different Looms
    // cannot coexist: they ship the same net.fabricmc.loom classes, so whichever wins
    // the classpath serves both trees. Keeping it at the root avoids sibling classloader
    // scopes, where Loom's shared JarManifestService fails to cross between them and
    // Forge's remapJar dies.
    id("dev.architectury.loom") version "1.17.491" apply false
    // Sponge's own: Minecraft with Mojang mappings and no loader, which is what a
    // SpongeAPI plugin needs to compile its login mixin against.
    id("org.spongepowered.gradle.vanilla") version "0.2.2" apply false
}

val annotationsVersion = property("annotationsVersion") as String
val lombokVersion = property("lombokVersion") as String

allprojects {
    group = "com.bitaspire.pal"
    version = "0.2.0"

    repositories {
        mavenCentral()

        maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/")
        maven("https://oss.sonatype.org/content/repositories/snapshots/")
        maven("https://repo.extendedclip.com/releases/")
        maven("https://repo.extendedclip.com/content/repositories/placeholderapi/")
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://repo.codemc.io/repository/maven-releases/")
        maven("https://repo.codemc.io/repository/maven-snapshots/")
        maven("https://repo.opencollab.dev/main/")
        maven("https://repo.opencollab.dev/maven-snapshots/")
        maven("https://jitpack.io")
        maven("https://croabeast.github.io/repo/")
    }
}

subprojects {
    // Branch roots are controllers, not modules: their src/ trees are copied through the
    // local preprocessor for each range project, and nothing is compiled directly from the
    // controller project. Sponge is not one of them any more: it ships a single artifact
    // built from its own tree.
    if (path in setOf(":platform:mod:forge", ":platform:mod:fabric", ":platform:mod:neoforge")) return@subprojects

    apply(plugin = "java-library")
    apply(plugin = "io.freefair.lombok")
    apply(plugin = "com.gradleup.shadow")

    extensions.configure<JavaPluginExtension> {
        withSourcesJar()
        withJavadocJar()
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        sourceCompatibility = "1.8"
        targetCompatibility = "1.8"
        options.compilerArgs.add("-Xlint:-options")
    }

    tasks.withType<Test>().configureEach {
        if (JavaVersion.current().majorVersion.toInt() >= 22) {
            jvmArgs("--enable-native-access=ALL-UNNAMED")
        }
    }

    tasks.withType<Javadoc>().configureEach {
        isFailOnError = false

        (options as StandardJavadocDocletOptions).apply {
            addStringOption("Xdoclint:none", "-quiet")
            encoding = "UTF-8"
            charSet = "UTF-8"
            docEncoding = "UTF-8"

            if (JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_1_9))
                addBooleanOption("html5", true)
        }
    }

    // Lombok's delombok calls sun.misc.Unsafe, which JDK 24+ warns about on every run.
    // Deferred because each module sets its Java target in its own script; newer targets
    // keep the default launcher, which can read their classpath.
    val javaToolchains = extensions.getByType<JavaToolchainService>()
    afterEvaluate {
        val compileJava = tasks.named<JavaCompile>("compileJava").get()
        val javaTarget = compileJava.options.release.orNull
            ?: JavaVersion.toVersion(compileJava.targetCompatibility).majorVersion.toInt()
        if (javaTarget <= 17) {
            tasks.withType<Delombok>().configureEach {
                launcher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
            }
        }
    }

    dependencies {
        add("compileOnly", "org.jetbrains:annotations:$annotationsVersion")
        add("annotationProcessor", "org.jetbrains:annotations:$annotationsVersion")

        add("compileOnly", "org.projectlombok:lombok:$lombokVersion")
        add("annotationProcessor", "org.projectlombok:lombok:$lombokVersion")
    }
}
