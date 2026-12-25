# Sponge - one artifact

```text
sponge/
    build.gradle.kts
    src/
```

| Artifact | Minecraft | SpongeAPI | Java |
| --- | --- | --- | --- |
| `PAL-Sponge` | 1.16.5-26.2 | compile: 8.2.0; declares: `[8.0,21.0)` | 8 |

One jar, compiled against the floor of the range. Java 8 bytecode loads on every JVM
above it, so the class file version is not what splits Sponge builds; the API and the
mixin targets are, and both are handled below.

The compile-time SpongeAPI version is pinned, but the plugin metadata declares a Maven
version range. Sponge accepts that in `sponge_plugins.json`, and it keeps the loader from
rejecting a compatible API line only because PAL was compiled against one representative
release. API 8 is 1.16.5, API 20 is 26.2, and 21 is excluded rather than predicted.

## Why this used to be two artifacts

Because three SpongeAPI members moved, and none of them can be answered by a compiled
reference:

| | API 8 | API 11+ | Answer |
| --- | --- | --- | --- |
| raw channel handler | `RawPlayDataHandler<EngineConnection>` | `RawPlayDataHandler<EngineConnectionState>` | `Proxy` over the loaded interface |
| player left | `ServerSideConnectionEvent.Disconnect` | `ServerSideConnectionEvent.Leave` | registered by class, not by `@Listener` |
| chat | one cancellable event, player on the cause | `PlayerChatEvent.Submit`, player on the event | listen on the parent, read either source |

The type parameter matters because it is the erased descriptor of `handlePayload`: a
handler compiled against API 8 declares `(ChannelBuf, EngineConnection)` and does not
implement API 11's abstract method, so it would fail with an `AbstractMethodError` rather
than be ignored. The quit event matters because Sponge scans **every** declared method of
a listener class: one `@Listener` whose parameter type the running API does not have takes
the whole scan down with it, including the listeners that would have worked.

All three live in `compat/SpongeApi.java`, resolved once against what the server loaded.

## Minecraft, and why

Only the premium gate needs it. `PremiumGateMixin` redirects
`MinecraftServer.usesAuthentication()` inside vanilla's login handler, the same injection
the other three loaders carry, so a stored premium account is challenged for encryption and
Mojang verifies the session.

Minecraft comes from **VanillaGradle**, not Loom: it hands over a Mojang-mapped server jar
with no loader attached, which is exactly what SpongeVanilla runs. Nothing is remapped on
the way out and there is no refmap.

The mixins compile against 1.16.5, the floor, because everything Mixin itself resolves has
held from there to 26.2: `ServerLoginPacketListenerImpl.handleHello(ServerboundHelloPacket)`,
`ServerHandshakePacketListenerImpl.handleIntention(ClientIntentionPacket)`, the `connection`
field and `MinecraftServer.usesAuthentication()` all keep their Mojang names and
descriptors. Two plain reads inside the injected bodies did not, and those are reflective
(`compat/VanillaPackets.java`):

| | 1.16.5 | 1.17-1.18.2 | 1.19+ |
| --- | --- | --- | --- |
| login name | `getGameProfile().getName()` | same | `name()` |
| handshake host | field `hostName` | `getHostName()` | `hostName()` |

Mixin is a `compileOnly` dependency with **no annotation processor**. The processor loads
`ObfuscationServiceMCP`, which only knows searge and notch, and fails the build asking for
an obfuscation mapping for a target that is already correct in Mojang names. The cost is
that the injection targets are validated when Sponge loads the mixin rather than at compile
time, so a moved signature shows up as a startup failure instead of a compile error. The
boot matrix is what catches that.

`compatibilityLevel` in `pal.mixins.json` is `JAVA_8` and stays there: it is a single value
for a jar that has to load under Mixin 0.8.5 on 1.16.5 and 0.8.7 on 26.2, and a config
below the environment's own level is accepted everywhere. All the mixin bytecode is Java 8.

## The other two Sponge implementations

The same jar also runs on SpongeForge and SpongeNeo, which are Sponge shipped as a mod on
top of a plain Forge or NeoForge server. The SpongeAPI half needs nothing: it is the same
API artifact, so the same descriptors resolve. The mixin half depends on how the loader
under Sponge names Minecraft.

| | Login handler at runtime | Which mixin applies |
| --- | --- | --- |
| SpongeVanilla, all versions | Mojang names | `PremiumGateMixin` |
| SpongeNeo | Mojang names | `PremiumGateMixin` |
| SpongeForge, 1.17+ | Mojang names | `PremiumGateMixin` |
| SpongeForge, 1.16.5 | `net.minecraft.network.login.ServerLoginNetHandler`, SRG members | `LegacyForgePremiumGateMixin` |

Forge only moved to Mojang names in 1.17. Before that the login handler is a different
class with `func_`-prefixed members, and PAL builds with no refmap, so there is nothing to
translate the one into the other. Both mixins therefore ship, and Mixin reports the one
whose target class is absent as a warning rather than a failure, so each platform applies
exactly the one that fits:

```text
@Mixin target net.minecraft.server.network.ServerLoginPacketListenerImpl was not found   (on SpongeForge 1.16.5)
@Mixin target net.minecraft.network.login.ServerLoginNetHandler was not found            (everywhere else)
```

`LegacyForgePremiumGateMixin` names its target and its injection point in SRG by hand, and
its body calls no Minecraft method at all, because any such call would compile to a Mojang
name that does not exist there. Online-mode comes from `Sponge.server()` and the player
name off the shadowed authlib `GameProfile`, both of which are the same under either
mapping.

Legacy proxy forwarding is not carried over: `ForwardingHandshakeMixin` and
`ForwardingLoginMixin` have no SRG twin, so a SpongeForge 1.16.5 server behind a
BungeeCord-style proxy is a documented gap rather than a broken feature.

## How Sponge loads it

Through the jar manifest, not the plugin metadata. `VanillaTransformationService` offers
every plugin jar to the Mixin service and reads the `MixinConfigs` manifest attribute, so
`shadowJar` writes:

```text
MixinConfigs: pal.mixins.json
```

Sponge logs a warning that a plugin is using Mixin to modify the server. That is expected.

## What replaced the second artifact

Compiling the same sources a second time, against the newest API in the range:

```text
gradlew :platform:server:sponge:compileAgainstModernApi
```

It runs as part of `check`, produces nothing anyone loads, and fails the build if a fourth
SpongeAPI member moves. Mixins and `VanillaPackets` are excluded from it: they link against
Minecraft, not SpongeAPI.

Runtime proof is the boot matrix: one SpongeVanilla build per API major from 8 to 20, plus
SpongeForge and SpongeNeo entries for the two other implementations.

```text
cd local-network\scripts
.\provision-mods.ps1 -ManifestFile sponge-matrix.json
.\boot-test.ps1 -ManifestFile sponge-matrix.json
```

## Commands

```text
gradlew :platform:server:sponge:build
```
