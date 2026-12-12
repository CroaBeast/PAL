import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

// Shared layer for modloaders (Forge, Fabric, Sponge...): service wiring, config and premium cache.
// It does not depend on Minecraft, so it needs no Loom and survives version changes.
// Each loader lives in its own subproject: forge, fabric, sponge...

dependencies {
    api(project(":api"))
    api(project(":core"))
    api(project(":protocol:mojang"))

    // bStats has no Forge/Fabric module, only the base. ModMetrics wires it up.
    api("org.bstats:bstats-base:3.1.0")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("PAL-Mod-Common")
}
