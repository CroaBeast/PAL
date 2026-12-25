# Adding a loader

Everything that decides *what* PAL does lives here, in `:platform:mod`, built without
Minecraft: the proxy conversation in `ProxyMessages`, and what an unauthenticated player
may do in `PreAuthGuard`. A loader contributes only plumbing:

1. An entrypoint that builds `PALModHost(dataFolder, Platform.X)`, calls `setModVersion`,
   `start()`, `bindTransport(...)` and `bindPlayers(...)`.
2. A `MessageTransport` implementation.
3. A `ModPlayers` implementation.
4. `announce` + `guard.join` on join, `forget` + `guard.quit` on quit.
5. Something that asks `guard.blocks(uuid, restriction)` before an action goes through.
6. Prefer `host.getProxyMessages().addressOf(uuid)` over the socket address.

Point 6 is not optional. Behind a proxy every player's socket address is the proxy's own,
and PAL binds sessions to the address, so without the forwarded one they all collapse onto
a single identity.

## The two contracts

`MessageTransport` moves bytes. `ModPlayers` moves players: message, kick, teleport,
effects, invulnerability, and the anchor a frozen player is put back on. Neither returns a
Minecraft type, which is what keeps the guard testable without a loader.

`PreAuthGuard` runs the state machine on top of them: join, timeout, prompt, premium
auto-login, realm application, and the decision behind every `blocks(...)` call. It is
asked once per intercepted packet, so everything it reads is in memory and nothing in it
waits on the database.

Premium proof is the same kind of in-memory decision. `PremiumLogin` is called from the
login thread and only checks whether a stored premium name should be challenged by
vanilla's encryption handshake. `ModConfig` controls that with `premium.enabled`,
`premium.mode` and `premium.protocol.*`; it must not call Mojang from that path.

It also records which names it challenged, and `PremiumLogin.wasVerified` answers that
question once, at join. That is the only proof a modded server can produce, and it is what
`PremiumFlow` hands the identity resolver as `serverOnlineMode`. Everything Mojang-facing
happens there, after login, off the netty thread: account creation, the offline-to-premium
upgrade, and following a rename by UUID. A loader contributes nothing to any of it.

## The transport contract

```java
void register(Sink sink);   // register pal:realm inbound, route bytes to sink
void unregister();
void send(UUID playerId, String channel, byte[] payload);   // pal:hello, pal:state outbound
```

Two channels go out, not one. `pal:hello` says what this server runs; `pal:state` says a
player just authenticated, or just stopped being authenticated, so the proxy can move them
without waiting for the session bridge to be polled. A loader that registers only the first
one silently drops the second.

**Raw channels only.** Loader messaging APIs built for mod-to-mod traffic wrap payloads in
their own framing. Forge's `SimpleChannel` runs on `IndexedMessageCodec`, which writes a
message index ahead of the payload: a proxy reads PAL's signed frame with a byte of
bookkeeping in front and drops it without a word. Reach for the loader's raw channel.

## What each implemented loader needed

| | Fabric | Forge | NeoForge |
|---|---|---|---|
| receive | `ServerPlayNetworking.registerGlobalReceiver` | `EventNetworkChannel.addListener` | `PayloadRegistrar.playToServer` |
| send | `ServerPlayNetworking.send` | see below | `PacketDistributor.sendToPlayer` |
| break | **1.20.5** | **1.20.2** | **1.20.5** |

**Fabric**, at 1.20.5, moves from a raw channel id plus `FriendlyByteBuf` to a
`CustomPacketPayload` type registered in `PayloadTypeRegistry` (`playS2C` for hello,
`playC2S` for realm). Verified against fabric-networking-api-v1 3.1.9 on 1.20.4 and 4.2.0
on 1.20.6. Those two accessors are `clientboundPlay` and `serverboundPlay` from 26.1 on.

**Forge**, at 1.20.2, replaces `NetworkRegistry.newEventChannel` with
`ChannelBuilder.named(...).eventNetworkChannel()`, moves `EventNetworkChannel` out of the
`network.event` package, and takes `CustomPayloadEvent.Context` out from behind a
`Supplier`. `EventNetworkChannel` also has **no send method before 1.20.2**, so sending
falls back to a vanilla `ClientboundCustomPayloadPacket` — which itself moved from
`protocol.game` to `protocol.common` in that same release.

Both were read off the jars Loom resolved, not off documentation.

**NeoForge** shares nothing with Forge here: it dropped Forge's channel API for payload
registration. Types are declared from `RegisterPayloadHandlersEvent` during mod loading,
long before a server exists, which is why `NeoForgeTransport` is built statically and only
receives its `Sink` later, when the host binds it.

Its tree covers **1.20.6 to 26.2**. Below 1.20.6 is a third payload shape: 1.20.2 and
1.20.4 predate `StreamCodec`, `RegistryFriendlyByteBuf` and `CustomPacketPayload.Type`, and
register through `RegisterPayloadHandlerEvent` (singular). Supporting them means a second
implementation inside the transport, not another directive. The 26.x releases needed no
transport change at all: `RegisterPayloadHandlersEvent`, `PayloadRegistrar` and
`PacketDistributor.sendToPlayer` are the same as on 1.21.11.

**Sponge** is a plugin platform rather than a mod loader, so it lives under
`platform/server/sponge` and not in this subtree. It still builds on `:platform:mod`,
because its premium gate is the same vanilla login mixin. It is the only one whose API
offers a raw channel outright, with no framing to work around. It used to be a single artifact, on the theory that the pieces PAL needs had
not moved since API 8. Compiling against API 8 disproved that: the raw play handler takes
a connection there and a connection *state* from API 11, `Leave` used to be `Disconnect`,
and `PlayerChatEvent` was split into `Decorate` and `Submit`. It now has **legacy and
modern** ranges like Fabric and Forge, pinned to SpongeAPI 8.2.0 and 12.0.0, because the
API line tracks Minecraft one to one.

Its Minecraft comes from VanillaGradle rather than Loom, which is what lets it carry the
premium gate. See `../server/sponge/MATRIX.md`.

## Refusing an action

Forge, NeoForge and Fabric each carry the same two mixins, one per loader because the
package a mixin lives in is per loader, not because they differ:

- `PreAuthGateMixin` injects at the head of `handleMovePlayer`,
  `handleChat`, `handleChatCommand`, `handlePlayerAction`, `handleUseItemOn`,
  `handleUseItem`, `handleInteract` and `handleContainerClick`.
- `ItemEntityMixin` injects into `playerTouch`, because picking an item up is the server's
  decision and never arrives as a packet.

Head injection lands **before** vanilla hops to the server thread in
`PacketUtils.ensureRunningOnSameThread`, so cancelling there drops the packet before it is
ever scheduled, and nothing in a mixin may touch the world. They call `PALGate`, which only
reads memory; anything that has to touch the player goes through `ModPlayers`, which hops
to the server thread itself.

Movement is the one that cannot simply be dropped: the client has already moved, so a
refusal teleports them back to the anchor `ModPlayers.anchor` recorded. Damage is not a
packet either, and is refused by keeping a frozen player invulnerable rather than by
cancelling each hit.

Two version differences show up here. Commands travelled inside the chat packet until 1.19
gave them one of their own, and 1.20.5 added a signed variant. And the offhand swap is
`SWAP_HELD_ITEMS` before 1.16 and `SWAP_ITEM_WITH_OFFHAND` after, which is why the action
is matched by name rather than through a switch over the enum.

**Sponge** has no Minecraft to mix into, so it uses SpongeAPI events instead: a coarser but
far more stable surface, and the reason `PreAuthListener` needs no version directives.

## Commands

Four trees: the auth one, `/premium`, `/2fa` and the `/pal` admin one. The decisions all
live in `PALModHost`, which is the only class that can reach them: the two-factor service
methods and their result type are package-private and speak in `PlayerRef`, so the host
translates them into `ModReply`, and `Messages.format` renders it. A loader contributes the
command tree and who may run it, nothing else.

Permissions are the one place the loaders genuinely differ. Forge, NeoForge and Fabric have
only vanilla's operator levels, so `/pal` is gated at level 3 -- and even that moved:
1.21.11 replaced the integer levels with permission sets, which is why `admins()` carries a
version directive. Sponge has a real permission system and uses `pal.admin`.

## Not implemented yet

**Migration.** Importing from another auth plugin is Bukkit-only.
