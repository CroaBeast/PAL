val annotationsVersion = property("annotationsVersion") as String
val spigotVersion = property("spigotVersion") as String
val takionVersion = property("takionVersion") as String

dependencies {
    // Platform and the identity enums live there, so every consumer of the API still
    // sees them. It carries the protocol SPI too, which is why it is api and not
    // implementation: an integration that plugs in a resolver compiles against both.
    api(project(":protocol"))
    api("org.jetbrains:annotations:26.0.2")
}
