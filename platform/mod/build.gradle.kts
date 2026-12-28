import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

// Shared layer for every platform that runs on a vanilla server: service wiring, config
// and premium cache. It does not depend on Minecraft, so it needs no Loom and survives
// version changes. The loaders live in their own subprojects here: forge, fabric,
// neoforge. Sponge is a plugin platform, so it sits in platform/server/sponge and
// depends on this module from there.

val bstatsVersion = property("bstatsVersion") as String

dependencies {
    api(project(":api"))
    api(project(":protocol:mojang"))

    // bStats has no Forge/Fabric module, only the base. ModMetrics wires it up.
    api("org.bstats:bstats-base:$bstatsVersion")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("PAL-Mod-Common")
}
