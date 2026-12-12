import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

group = "com.bitaspire.pal.protocol"

subprojects {
    group = "com.bitaspire.pal.protocol"
}

dependencies {
    // api scope on purpose: the nullability annotations are part of every signature this
    // module exposes, and every consumer of it compiles against them.
    api("org.jetbrains:annotations:26.0.2")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("PAL-Protocol")
}
