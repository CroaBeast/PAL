import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

dependencies {
    // Platform and the identity enums live there, so every consumer of the API still
    // sees them. It carries the protocol SPI too, which is why it is api and not
    // implementation: an integration that plugs in a resolver compiles against both.
    api(project(":protocol"))
    api("org.jetbrains:annotations:26.0.2")

    // Came in with the former core module. The Mojang protocol backs the native identity
    // resolver, and jBCrypt only reads hashes written by older authentication plugins.
    api(project(":protocol:mojang"))
    implementation("org.mindrot:jbcrypt:0.4")
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("PAL-Api")
}
