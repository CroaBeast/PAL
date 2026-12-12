# Sponge - artifact matrix

One shared loader tree, two Gradle subprojects:

```text
sponge/
    build.gradle.kts
    src/                       shared sources with //? version directives
    legacy/
    modern/
    reference/                 IDE only, ships nothing
```

Each artifact owns only its `gradle.properties`. The central script reads those properties
and `gradle/pal-mod-preprocess.gradle.kts` resolves the `//?` directives for that range's
representative Minecraft version.

| Range | Minecraft | SpongeAPI | Java |
| --- | --- | --- | --- |
| legacy | 1.16.5 | 8.2.0 | 8 |
| modern | 1.21-1.21.1 | 12.0.0 | 21 |

`reference` is not in that table: it ships nothing. `src/main/java` is not a source root of
`legacy` or `modern`, since both compile their own preprocessed copy under
`build/generated`, so no module owned the shared tree and the IDE showed it as plain text
with no resolution. `reference` is a range whose source set *is* that tree, pinned to the
1.21.1 its active branches are written against. It declares `pal.ide.only=true`, which
disables `compileJava`, `processResources` and every jar task, so `gradlew build` does the
same work it did before. Its Minecraft setup is the one `modern` already pulls.

One block still resolves against the wrong version: the `>=1.19` arm in
`PremiumGateMixin` is commented out even though 1.21.1 selects it.

## Why this stopped being one artifact

It used to be, and the claim was that the pieces PAL needs from SpongeAPI had not moved
since API 8. Compiling against API 8 proved otherwise:

| | API 8 | API 11+ |
| --- | --- | --- |
| raw channel handler | `RawPlayDataHandler<EngineConnection>` | `RawPlayDataHandler<EngineConnectionState>` |
| player left | `ServerSideConnectionEvent.Disconnect` | `ServerSideConnectionEvent.Leave` |
| chat | `PlayerChatEvent` | `PlayerChatEvent.Submit` |

In API 8 the handler is handed the connection and the player comes off `profile()`; from
API 11 on it is handed a state, which for a joined player is the `ServerPlayer` itself.

The SpongeAPI version is pinned per range because it tracks Minecraft one to one: API 8 is
1.16.5, 9 is 1.17.1-1.18.2, 10 is 1.19.x, 11 is 1.20.x, 12 is 1.21-1.21.1, and so on up to
20 for 26.2. The two ranges here are the two ends PAL is built against; a server on a
version in between runs the artifact whose API line matches it.

## Minecraft, and why

Only the premium gate needs it. `PremiumGateMixin` redirects
`MinecraftServer.usesAuthentication()` inside vanilla's login handler, the same injection
the other three loaders carry, so a stored premium account is challenged for encryption and
Mojang verifies the session.

Minecraft comes from **VanillaGradle**, not Loom: it hands over a Mojang-mapped server jar
with no loader attached, which is exactly what SpongeVanilla runs. Nothing is remapped on
the way out and there is no refmap.

Mixin is a `compileOnly` dependency with **no annotation processor**. The processor loads
`ObfuscationServiceMCP`, which only knows searge and notch, and fails the build asking for
an obfuscation mapping for a target that is already correct in Mojang names. The cost is
that the `@Redirect` target is validated when Sponge loads the mixin rather than at compile
time, so a moved signature shows up as a startup failure instead of a compile error. That
is what having two ranges is for.

## How Sponge loads it

Through the jar manifest, not the plugin metadata. `VanillaTransformationService` offers
every plugin jar to the Mixin service and reads the `MixinConfigs` manifest attribute, so
`shadowJar` writes:

```text
MixinConfigs: pal.mixins.json
```

Sponge logs a warning that a plugin is using Mixin to modify the server. That is expected.

## Commands

```text
gradlew :platform:mod:sponge:legacy:build
gradlew :platform:mod:sponge:modern:build
```
