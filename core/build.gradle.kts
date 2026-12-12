import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

dependencies {
    api(project(":api"))
    implementation("org.mindrot:jbcrypt:0.4")
    api(project(":protocol:mojang"))
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("PAL-Core")
}
