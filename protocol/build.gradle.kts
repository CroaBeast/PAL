import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

group = "com.bitaspire.pal.protocol"

subprojects {
    group = "com.bitaspire.pal.protocol"
}

val annotationsVersion = property("annotationsVersion") as String

dependencies {
    // api scope on purpose: the nullability annotations are part of every signature this
    // module exposes, and every consumer of it compiles against them.
    api("org.jetbrains:annotations:$annotationsVersion")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("PAL-Protocol")
}
