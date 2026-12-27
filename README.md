# PAL - Player Advanced Login

PAL is an authentication plugin for Bukkit/Paper/Folia and a mod for Forge, NeoForge, Fabric and Sponge, with optional proxy support for Velocity and BungeeCord networks.

PAL is an authentication and account security plugin. It does not provide, promote or endorse pirated copies of Minecraft, and it does not bypass any Mojang or Microsoft ownership verification.

The free edition focuses on the core auth stack:

- Password account registration and password login.
- Premium account handling through Bukkit online-mode, FastLogin or the PAL proxy addon.
- Premium account handling on Forge, NeoForge, Fabric and Sponge through vanilla's own encryption handshake.
- Bedrock identity handling through Floodgate.
- TOTP two-factor authentication with backup codes.
- Pre-auth restrictions for movement, chat, commands, inventory, damage and block actions.
- SQLite, MySQL, MariaDB and PostgreSQL storage.
- Redis or shared database bridge for network sessions.
- Importers for AuthMe, nLogin, OpeNLogin, LibreLogin, LoginSecurity and FastLogin.
- PlaceholderAPI expansion, LuckPerms contexts and Bukkit API events.

## Requirements

- Java 8 bytecode target on Bukkit; each modded artifact targets the Java release its own
  Minecraft range requires (8, 16, 17, 21 or 25).
- Bukkit-compatible server, including Spigot, Paper and Folia forks, or a Forge, NeoForge,
  Fabric or Sponge server. See [Modded Servers](docs/mods.md).
- Optional proxy addon for Velocity or BungeeCord networks.
- Optional integrations, Bukkit only:
  - FastLogin for premium ownership decisions.
  - Floodgate/Geyser for Bedrock identity detection.
  - PlaceholderAPI for `%pal_*%` placeholders.
  - LuckPerms for PAL contexts.

## Repository Layout

| Module            | What it holds                                                                                                                                                    |
|-------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `api`             | Accounts, passwords, sessions, storage, bridge and two-factor, plus the compile surface other plugins use. Platform free, and the only module published to Maven |
| `protocol`        | Login-phase handling, split into `mojang`, `bukkit` and `proxy`                                                                                                  |
| `platform:server` | Server platforms that run a plugin: `bukkit` and `sponge`                                                                                                        |
| `platform:mod`    | Shared mod code, plus one subtree per loader: `fabric`, `forge`, `neoforge`                                                                                      |
| `platform:proxy`  | Shared proxy code, plus `velocity` and `bungeecord`                                                                                                              |

Each loader subtree is split into ranges instead of shipping one artifact, because the Java
release a server can load a class file with tracks its Minecraft version. Every range owns
its `gradle.properties` and compiles the shared source tree against its representative
version; see `platform/mod/<loader>/MATRIX.md`, and `platform/server/sponge/MATRIX.md`
for Sponge.

## Quick Start

Single server:

1. Put `PAL-<version>.jar` in the Bukkit/Paper/Folia `plugins` folder.
2. Start the server once.
3. Review `plugins/PAL/security.yml`, `storage.yml`, `premium.yml` and `commands.yml`.
4. Keep `storage.type: SQLITE` for small single-server installs.
5. Use `/register <password> <password>` and `/login <password>` to test the basic flow.

Modded server:

1. Pick the artifact for your loader and Minecraft version from the table in
   [Modded Servers](docs/mods.md). Sponge takes a plugin, the other three take a mod.
2. Start the server once. Config lands in `config/pal/` as split `.properties` files:
   `config`, `storage`, `bridge`, `security`, `premium`, `pre-auth` and `messages`.
3. Only the SQLite driver ships in the jar. Any other database needs its driver on the
   server classpath already.
4. `/premium` marks an account so the next join is verified by Mojang. On Sponge this uses
   PAL's Sponge premium-gate mixin, the same login-handler approach used by the mod loaders.

Network:

1. Put PAL on the auth/lobby backend, Bukkit or modded.
2. Put the PAL proxy addon on Velocity or BungeeCord.
3. Use remote SQL for accounts and sessions.
4. Use `bridge.mode: DATABASE` by default when the proxy can access the same remote SQL database; switch to `REDIS` only when you want real-time Pub/Sub session updates.
5. Set the same secret on both sides: `bridge.sec.secret` on the proxy, `bridge.secret` on every backend.
6. Block direct backend access with firewall rules, proxy forwarding secrets, or `bridge.backend.guard`.

## Beta Status

PAL is currently suitable for closed beta and local staging. A public beta should only be opened after the unverified items below are tested on the target network stack.

### Main Features

- Password account registration and login.
- Java premium auto-login through verified proxy identity.
- Java premium auto-login on Forge, NeoForge, Fabric and Sponge through vanilla's encryption handshake.
- Bedrock auto-login through Geyser and Floodgate.
- Hybrid premium and password account handling for offline-mode networks.
- Session sync between backends and proxy through Redis or shared SQL.
- Shared SQL storage for accounts, passwords, sessions and audit data.
- Pre-auth realms for auth, lobby and limbo style behavior.
- Separate auth, lobby and limbo spawn/restriction behavior, Bukkit and modded alike.
- Configurable proxy behavior when authenticated players manually enter the auth server.
- Configurable user-facing messages for auth and proxy guard flows.
- Velocity and BungeeCord proxy addons, modern and legacy forwarding.
- Forge, NeoForge, Fabric and Sponge builds with the same accounts, storage and bridge.
- Fifteen modded artifacts covering the supported loader ranges, each compiled at the
  Java release its own range requires.
- Forge ships six range artifacts: Java 8 for 1.8.9-1.16.5, Java 16 for 1.17.1, Java 17
  for 1.18.2-1.20.1 and 1.20.4, Java 21 for 1.20.5-1.21.11, and Java 25 for 26.1-26.2.
  Forge 1.18.1 and 1.20.2-1.20.3 remain outside the shipped ranges because they require
  separate single-version Forge majors.
- Pre-auth realms and restrictions on modded servers, refused at the packet handler.
- Immediate proxy notification on login and logout over `pal:state`.
- Admin session commands including force-login, force-logout, password reset and unregister.
- Premium/Bedrock force-logout revalidation by reconnect.
- Direct backend access protection support through proxy/server forwarding configuration.
- bStats metrics on every platform.

### Verified In Local Staging

Proxy and Bukkit:

- Velocity proxy starts with PAL proxy, Geyser and Floodgate.
- Purpur auth, lobby and survival backends start with PAL, ViaVersion and ViaBackwards where configured.
- Password-login players are redirected to auth, can register, can authenticate and can reach protected servers.
- Already-authenticated players are not forced to re-login when moving between lobby/survival.
- Premium Java players can be verified by the proxy and auto-logged without using `/login`.
- Proxy-created premium sessions are persisted into SQL before being used by Bukkit.
- Bukkit PAL can read DATABASE bridge sessions written by the proxy.
- Name-conflict protection prevents a verified premium session from claiming an existing password account with the same name but a different UUID.
- Backend outage handling can redirect to a configured fallback/auth target instead of leaving the player stuck on a dead backend.
- `/server auth` behavior is configurable with `bridge.guard.authenticated-auth-target`.
- Auth/lobby/limbo logical realms can point to the same backend and still apply different realm behavior.
- User-facing auth/proxy messages can be edited in YAML config.
- Force-logout keeps password accounts on manual re-auth, while premium/Bedrock accounts are kicked to reconnect and revalidate.
- Direct connection to a Velocity-forwarded Purpur backend is blocked by the server/proxy forwarding layer.
- A real BungeeCord core loads `PAL-Bungee.jar` and reports `PAL Proxy initialized on BungeeCord.`

Modded builds:

The boot harness provisions one server per artifact, at one end of the range that artifact
claims, boots it with nothing but PAL installed, and waits for PAL's own startup line.
Eleven of the fourteen modded artifacts have been through it, and every one of them loaded
and initialized:

| Loader      | Booted on            | Artifact                  |
|-------------|----------------------|---------------------------|
| Fabric      | 1.16.5 (Java 8)      | `PAL-Fabric-Legacy`       |
| Fabric      | 1.17.1 (Java 16)     | `PAL-Fabric-Java16`       |
| Fabric      | 1.20.4 (Java 17)     | `PAL-Fabric-Java17`       |
| Fabric      | 1.21.11 (Java 21)    | `PAL-Fabric-Java21`       |
| Fabric      | 26.2 (Java 25)       | `PAL-Fabric-Java25`       |
| Forge       | 1.18.2 (Java 17)     | `PAL-Forge-Legacy-Java17` |
| Forge       | 1.20.4 (Java 17)     | `PAL-Forge-Java17`        |
| Forge       | 1.21.11 (Java 21)    | `PAL-Forge-Java21`        |
| NeoForge    | 1.21.11 (Java 21)    | `PAL-NeoForge-Java21`     |
| NeoForge    | 26.2 (Java 25)       | `PAL-NeoForge-Java25`     |
| Sponge      | 1.16.5 to 26.2       | `PAL-Sponge`              |
| SpongeForge | 1.16.5, 1.21.1, 26.2 | `PAL-Sponge`              |
| SpongeNeo   | 1.21.11, 26.2        | `PAL-Sponge`              |

Sponge is the one entry that goes further than a boot. The same jar was booted on
twenty-one servers, sixteen SpongeVanilla builds covering one per SpongeAPI major from 8
(1.16.5, Java 8) to 20 (26.2, Java 25), plus SpongeForge and SpongeNeo, and then joined on
every one of them with a real premium account: each registered and logged the account in on
the first join with nothing typed, which is the mixin actually firing rather than merely
loading. `local-network/sponge-matrix.json` is that set.

That covers what compiling cannot: the mixin config is picked up, the nested libraries
(`sqlite-jdbc`, `jbcrypt`, `bstats-base`) resolve, the loader metadata matches the loader
version, and the command tree survives every renamed API in the range. On the entries
configured for Velocity, PAL also announced it was answering modern forwarding on
`velocity:player_info`.

It is not a claim that the mixins applied. Mixin transforms a target class the first time
that class is loaded, and `ServerLoginPacketListenerImpl` is not loaded until somebody
connects, so the premium gate and the pre-auth blocking still need a client.

### Not Yet Public-Beta Verified

Modded:

- Any modded server with a real client attached: premium gate, pre-auth blocking, realms,
  admin commands and two-factor.
- `PAL-Forge-Legacy-Java8`, `PAL-Forge-Legacy-Java16` and `PAL-Forge-Java25` build, but
  have never been booted.
- The floor of each declared range. Every artifact was booted at the version it was compiled
  against, or at the top of its range.
- `pal:hello`, `pal:realm` and `pal:state` between a modded backend and a live proxy. The
  boot harness runs each server standalone.
- The BungeeCord legacy-forwarding path end to end. Proxy and backend are configured for
  it, but no auth flow has been run across it.

Network and storage:

- Redis bridge in a live multi-process setup, including Pub/Sub invalidation and reconnect behavior.
- MariaDB/MySQL bridge after migrating away from SQLite.
- PostgreSQL storage and bridge behavior.
- BungeeCord proxy addon behavior with equivalent auth, redirect, failover and Bedrock flows.
- BungeeCord backend spoofing protection with firewall and token/secret based guard.
- Session expiration after the configured timeout in Redis and remote SQL modes.
- Password change invalidation across proxy and multiple backends.
- Database outage and recovery while players are online.
- Redis outage and recovery while players are online.
- Proxy restart while authenticated players are online.
- Auth server downtime during first join, during login and during proxy auto-login.

Bukkit and integrations:

- Folia runtime behavior beyond compilation-level support.
- Older Minecraft server versions listed in the test matrix.
- FastLogin integration in a real proxy/server stack.
- Two-factor authentication setup, login, backup-code recovery and force-login interactions.
- Migration importers against real copied AuthMe, nLogin, OpeNLogin, LibreLogin, LoginSecurity and FastLogin databases.
- Bedrock account linking behavior when a Floodgate player links to a Java account.
- Bedrock reconnect, server switching and fallback behavior under Redis mode.
- Reset-password and unregister flows for online premium, offline and Bedrock accounts.

Operations:

- Multi-player concurrency, especially simultaneous login/register attempts using similar names.
- Rate-limit and brute-force behavior under sustained failed login attempts.
- IP binding behavior with real client IP forwarding, Cloudflare Spectrum or external VPS tunneling.
- Floodgate key rotation and reload/restart order across proxy and backends.
- Production logging review to ensure no secrets, passwords or session payloads are printed.
- Backup and restore process for SQL data and PAL configs.
- Long-running memory and CPU behavior under beta traffic.

## Documentation

- [Single Server Setup](docs/single-server.md)
- [Modded Servers](docs/mods.md)
- [Network Setup](docs/network.md)
- [Commands](docs/commands.md)
- [Permissions](docs/permissions.md)
- [Config Reference](docs/config-reference.md)
- [Migrations](docs/migrations.md)
- [Troubleshooting](docs/troubleshooting.md)
- [Limitations](docs/limitations.md)
- [Testing Matrix](docs/testing.md)

## Premium Ownership Rule

PAL Free never treats a Mojang name lookup as ownership proof. Premium auto-login is considered real only when one of these sources verifies the connection:

- Bukkit `online-mode=true`.
- FastLogin verified the player.
- The PAL proxy addon handled the login phase and published a verified session.
- PAL Native login on an offline-mode server asked the player for encryption and Mojang confirmed the session.

On Forge, NeoForge, Fabric and Sponge there is a fourth source: PAL asks that connection
for encryption when the account is marked premium, and vanilla itself verifies the session
with Mojang before the player is let in.

## Metrics

PAL reports to bStats on every platform, under a service id per platform so the numbers stay
separate:

| Platform                | Service id | Opt out in                     |
|-------------------------|------------|--------------------------------|
| Bukkit                  | 33120      | `plugins/bStats/config.yml`    |
| Forge, NeoForge, Fabric | 33120      | `config/pal/bStats/config.txt` |
| BungeeCord              | 33453      | `plugins/bStats/config.yml`    |
| Sponge                  | 33454      | Sponge's own metrics config    |
| Velocity                | 33455      | `plugins/bstats/config.toml`   |

bStats ships no module for the mod loaders, only `bstats-base`, so PAL wires the platform
itself and reports under `server-implementation`, which is what bStats uses for servers that
are none of the four it knows about.

## Build

```bash
./gradlew build
```

The full build compiles every modded range, which means Loom and VanillaGradle downloading
and remapping several Minecraft versions. Build only what you need instead:

```bash
./gradlew :platform:server:bukkit:shadowJar
```

```bash
./gradlew :platform:proxy:velocity:shadowJar :platform:proxy:bungeecord:shadowJar
```

```bash
./gradlew :platform:mod:fabric:modern:java_21:build
```

Shipped artifacts, each under its module's `build/libs/`:

| Artifact                                | Module                                 |
|-----------------------------------------|----------------------------------------|
| `PAL-<version>.jar`                     | `platform/server/bukkit`               |
| `PAL-Sponge-<version>.jar`              | `platform/server/sponge`               |
| `PAL-Velocity-<version>.jar`            | `platform/proxy/velocity`              |
| `PAL-Bungee-<version>.jar`              | `platform/proxy/bungeecord`            |
| `PAL-Fabric-Legacy-<version>.jar`       | `platform/mod/fabric/legacy`           |
| `PAL-Fabric-Java16-<version>.jar`       | `platform/mod/fabric/modern/java_16`   |
| `PAL-Fabric-Java17-<version>.jar`       | `platform/mod/fabric/modern/java_17`   |
| `PAL-Fabric-Java21-<version>.jar`       | `platform/mod/fabric/modern/java_21`   |
| `PAL-Fabric-Java25-<version>.jar`       | `platform/mod/fabric/modern/java_25`   |
| `PAL-Forge-Legacy-Java8-<version>.jar`  | `platform/mod/forge/legacy/java_8`     |
| `PAL-Forge-Legacy-Java16-<version>.jar` | `platform/mod/forge/legacy/java_16`    |
| `PAL-Forge-Legacy-Java17-<version>.jar` | `platform/mod/forge/legacy/java_17`    |
| `PAL-Forge-Java17-<version>.jar`        | `platform/mod/forge/modern/java_17`    |
| `PAL-Forge-Java21-<version>.jar`        | `platform/mod/forge/modern/java_21`    |
| `PAL-Forge-Java25-<version>.jar`        | `platform/mod/forge/modern/java_25`    |
| `PAL-NeoForge-Java21-<version>.jar`     | `platform/mod/neoforge/modern/java_21` |
| `PAL-NeoForge-Java25-<version>.jar`     | `platform/mod/neoforge/modern/java_25` |

`gradle.properties` gives the daemon 6G. Configuring fourteen Loom and VanillaGradle ranges
runs out of heap below that.

Forge 1.18.1 and 1.20.2-1.20.3 are not covered by a shipped jar. They sit between the
Java 17 Forge ranges but require different Forge majors from the neighboring artifacts, so
shipping them correctly would need separate single-version modules.

Continuous integration lives in `.github/workflows/`: `publish.yml` builds and deploys the
`api` module to the Maven repository, and `release.yml` attaches the runtime jars to a
GitHub release.
