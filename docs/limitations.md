# PAL Free Limitations

This page is intentionally explicit. PAL should be predictable for server owners, especially in mixed premium/offline networks.

## Premium Ownership

PAL Free does not treat a Mojang name lookup as proof of ownership.

Real premium auto-login requires one of:

- Bukkit `online-mode=true`.
- FastLogin verified the player.
- PAL proxy addon verified the login phase and published a trusted session.
- PAL Native login on an offline-mode server verified the login with Mojang.

## Native Bukkit Protocol

On an offline-mode Spigot, Paper or Folia server with no proxy in front, PAL looks up new names before login and requests encryption when a Mojang profile exists, including on the first connection. Stored premium accounts and names that just ran `/premium` are also challenged. Only a session confirmed by Mojang grants premium auto-login; the name lookup alone never does. Names without a Mojang profile get the normal offline login. An offline client using a premium name cannot complete the premium handshake and must use a different name.

It stays off when:

- the server is in online-mode, or behind BungeeCord or Velocity forwarding (the proxy owns the login there);
- FastLogin is installed and `premium.protocol.mode` is `AUTO` (set `PAL_NATIVE` to use PAL instead).

If Mojang cannot be reached, the player gets in unverified and logs in with a password.

With `premium.premium-accounts.use-premium-uuid: true` (the default), a login verified by Mojang joins with the Mojang UUID and skin, so the UUID survives name changes. This uses Paper's `AsyncPlayerPreLoginEvent#setPlayerProfile` and works on Paper and Folia. Plain Spigot has no API to change the login UUID without NMS: there the player keeps the offline UUID `OfflinePlayer:<name>` and PAL logs one warning at startup. With the option set to `false`, every player keeps the offline UUID. See [migrations](migrations.md#premium-uuid-switch-017) for the data copy on the first premium-UUID login.

## Redis vs Database Bridge

`DATABASE` is the default network bridge when the proxy and Bukkit side can share the same remote SQL database. `REDIS` remains available when a network needs real-time Pub/Sub session updates.

`DATABASE` works without Redis, but the proxy sees updates through polling. This is acceptable for networks that can share a private remote SQL database, but it is not as immediate as Redis. Production `DATABASE` mode should keep `bridge.sec.require: true` and a non-default `bridge.sec.secret`, because the proxy will reject unsigned SQL sessions when signed sessions are required.

`MEMORY` is local-only. It is useful for tests and proxy-local behavior, but it does not synchronize Bukkit auth-server sessions to other proxy processes.

PAL Free does not include a native socket/WebSocket relay bridge. If Redis is not available, use `DATABASE` mode with shared remote SQL.

## SQLite in Networks

SQLite is intended for single-server setups or controlled auth-server tests.

For production networks:

- Use MySQL, MariaDB or PostgreSQL.
- Do not point multiple servers at a random local SQLite file.
- If the proxy and Bukkit server do not share the same filesystem path, SQLite bridge mode cannot behave like shared storage.

PAL warns when bridge mode is enabled with SQLite and several configured servers.

## Two-Factor Authentication

PAL Free supports basic TOTP and backup codes.

Current limits:

- No GUI setup flow.
- No advanced recovery workflow.
- Backup codes are shown during setup and must be stored by the player.
- Admin recovery must be handled carefully by server staff.

PAL+ can expand this into GUI setup, richer recovery, alerts and account security dashboards.

## Bedrock Accounts

Floodgate-linked Bedrock players can be treated as the linked Java identity when Floodgate exposes that relationship.

Unlinked Bedrock players remain separate `BEDROCK` identities. PAL should not assume that a Bedrock name matching a Java premium account proves ownership of that Java account.

## GUI

PAL Free is command-first.

GUI account management, admin dashboards, visual setup flows and richer recovery screens are intended for PAL+.

## Migration Coverage

PAL supports configurable SQL imports for common auth plugins, but legacy plugins often changed schemas across versions.

Supported providers:

- AuthMe
- nLogin
- OpeNLogin
- LibreLogin
- LoginSecurity
- FastLogin

Limits:

- Custom legacy schemas may need column mapping changes in `storage.yml`.
- Unsupported password hashes may import but require password reset.
- Remote SQL backups are the server owner's responsibility.

## API Events

PAL exposes basic Bukkit events:

- `PALAccountCreateEvent`
- `PALAccountDeleteEvent`
- `PALSessionCreateEvent`
- `PALSessionInvalidateEvent`
- `PALUniqueIdMigrateEvent` (async, fired before player data loads)

This is enough for basic addons. More granular events, cancellable policy hooks and richer account-security events can be added later as the API stabilizes.

Proxy-side decisions are not exposed as Bukkit events. The proxy addon can publish bridge sessions, but Bukkit events only fire inside the Bukkit plugin process.

## PlaceholderAPI And LuckPerms

PlaceholderAPI output is session/cache-oriented. Heavy account lookups should not be treated as live database queries in placeholders.

LuckPerms integration registers runtime contexts only. It does not create permission groups, assign permissions or replace a server owner's LuckPerms policy.

## Backend Protection

PAL's backend guard is an extra runtime check, not a firewall replacement.

Production networks should still use firewall rules, proxy forwarding secrets and correct proxy configuration so players cannot connect directly to backend Bukkit servers.

## Modded Servers

PAL on Forge, NeoForge, Fabric and Sponge shares the core auth stack but not the platform
layer. What is missing there, and why, is listed in [Modded Servers](mods.md). The short
version:

- No FastLogin, Floodgate, PlaceholderAPI or LuckPerms: none of them exist on a modded
  server.
- Only the SQLite driver ships in the mod jar. Other databases need their driver on the
  server classpath.
- Two-factor authentication has no command yet, and neither do the admin commands.
- Sponge's premium gate is a mixin on vanilla's login handler, loaded through Sponge's
  transformation service rather than SpongeAPI events. It applies on SpongeVanilla,
  SpongeNeo and SpongeForge. On SpongeForge 1.16.5, where Forge still names Minecraft in
  SRG, only the premium gate has an SRG twin: legacy proxy forwarding does not apply
  there.
- The Forge, NeoForge and Fabric builds have not been tested with a client attached.
  Eleven of the fourteen modded artifacts boot a real server and initialize PAL, which the
  boot harness records; `PAL-Forge-Legacy-Java8`, `PAL-Forge-Legacy-Java16` and
  `PAL-Forge-Java25` build but have not been booted yet. A mixin only applies when its
  target class is first loaded, and the login handler is not loaded until somebody
  connects, so on those three loaders the premium gate and the pre-auth blocking are still
  unproven.
- `PAL-Sponge` is the exception: it has been tested with a real premium client on
  twenty-one servers, and on every one of them the account was registered and logged in
  from the first join with nothing typed. Sixteen SpongeVanilla builds, one per SpongeAPI
  major from 8 (1.16.5) to 20 (26.2), plus SpongeForge on 1.16.5, 1.21.1 and 26.2 and
  SpongeNeo on 1.21.11 and 26.2.

## Version Testing

PAL targets legacy and modern Bukkit-compatible servers, including Folia through Takion's scheduler support. Before public release, test at least:

- Spigot/Paper 1.8.8.
- A modern Paper build.
- Folia.
- Velocity and BungeeCord proxy addons.
- SQLite single-server.
- Remote SQL network.
- FastLogin and Floodgate installed/missing states.
