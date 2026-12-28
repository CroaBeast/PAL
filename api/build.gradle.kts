import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

val annotationsVersion = property("annotationsVersion") as String
val jbcryptVersion = property("jbcryptVersion") as String

dependencies {
    // Platform and the identity enums live there, so every consumer of the API still
    // sees them. It carries the protocol SPI too, which is why it is api and not
    // implementation: an integration that plugs in a resolver compiles against both.
    api(project(":protocol"))
    api("org.jetbrains:annotations:$annotationsVersion")

    // Came in with the former core module. The Mojang protocol backs the native identity
    // resolver, and jBCrypt only reads hashes written by older authentication plugins.
    api(project(":protocol:mojang"))
    implementation("org.mindrot:jbcrypt:$jbcryptVersion")
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("PAL-Api")
}
