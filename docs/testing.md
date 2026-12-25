# PAL Test Matrix

This is the minimum manual matrix before a public release.

## Bukkit/Paper/Folia

- Spigot/Paper 1.8.8:
  - server starts with PAL
  - `/register`, `/login`, `/changepassword`, optional `/logout`
  - pre-auth restrictions block movement, chat, commands and inventory
- Modern Paper:
  - same auth flow
  - FastLogin hook, if installed
  - Floodgate hook, if installed
- Folia:
  - startup with Takion GlobalScheduler
  - join/login/logout without region-thread errors

## Proxy

- Velocity with PAL proxy addon:
  - Redis bridge receives login/logout/password-change events
  - Database bridge reads shared sessions and sees invalidations through polling
  - Memory bridge stays local to the proxy and does not claim Bukkit sync
  - authenticated players return to original destination
  - unauthenticated players are sent to auth server
- BungeeCord with PAL proxy addon:
  - same bridge flow
  - direct backend access is blocked by server/network config

## Storage

- SQLite single-server
- MySQL or MariaDB network
- PostgreSQL network
- Migration import from each supported legacy provider using a copied database

## Modded artifacts

Each artifact should boot on the representative version it compiles against, and at least
one floor version in any claimed range before public beta:

| Loader | Artifact | Representative server | Claimed range |
| --- | --- | --- | --- |
| Fabric | `PAL-Fabric-Legacy` | 1.16.5 / Java 8 | 1.14.4-1.16.5 |
| Fabric | `PAL-Fabric-Java16` | 1.17.1 / Java 16 | 1.17-1.17.1 |
| Fabric | `PAL-Fabric-Java17` | 1.20.4 / Java 17 | 1.18-1.20.4 |
| Fabric | `PAL-Fabric-Java21` | 1.21.11 / Java 21 | 1.20.5-1.21.11 |
| Fabric | `PAL-Fabric-Java25` | 26.2 / Java 25 | 26.1-26.2 |
| Forge | `PAL-Forge-Legacy-Java8` | 1.16.5 / Java 8 | 1.8.9-1.16.5 |
| Forge | `PAL-Forge-Legacy-Java16` | 1.17.1 / Java 16 | 1.17.1 |
| Forge | `PAL-Forge-Legacy-Java17` | 1.18.2 / Java 17 | 1.18.2-1.20.1 |
| Forge | `PAL-Forge-Java17` | 1.20.4 / Java 17 | 1.20.4 |
| Forge | `PAL-Forge-Java21` | 1.21.11 / Java 21 | 1.20.5-1.21.11 |
| Forge | `PAL-Forge-Java25` | 26.2 / Java 25 | 26.1-26.2 |
| NeoForge | `PAL-NeoForge-Java21` | 1.21.11 / Java 21 | 1.21-1.21.11 |
| NeoForge | `PAL-NeoForge-Java25` | 26.2 / Java 25 | 26.1-26.2 |
| Sponge | `PAL-Sponge` | 1.16.5 / Java 8 | 1.16.5-26.2 (SpongeAPI 8-20) |

Forge 1.18.1 and 1.20.2-1.20.3 are not covered by a shipped jar. Testing them requires
new single-version Forge modules rather than widening the neighboring Java 17 artifacts.

### Sponge

`PAL-Sponge` claims a wider range than any other artifact, so it gets a wider matrix:
`local-network/sponge-matrix.json`, one server per SpongeAPI major and one per Sponge
implementation.

```text
cd local-network\scripts
.\provision-mods.ps1 -ManifestFile sponge-matrix.json
.\boot-test.ps1      -ManifestFile sponge-matrix.json
```

| Implementation | Servers | Booted | Joined with a premium client |
| --- | --- | --- | --- |
| SpongeVanilla | 1.16.5, 1.17.1, 1.18.2, 1.19.4, 1.20.4, 1.20.6, 1.21.1-1.21.11, 26.1.2, 26.2 | 16/16 | 16/16 |
| SpongeForge | 1.16.5, 1.21.1, 26.2 | 3/3 | 3/3 |
| SpongeNeo | 1.21.11, 26.2 | 2/2 | 2/2 |

Booting proves the jar loads and the metadata matches. It does not prove the mixin, which
only applies when the login handler is first loaded, so the second column is the one that
matters for the premium gate. Every join above registered and logged in a real premium
account without the player typing anything.

`start-one.ps1` is what that second column needs: it leaves one server running and writes
`live.log`, `live.err` and `live.pid` next to it, so the join and the auto-login can be
read out of the log afterwards.

```text
.\start-one.ps1 -Name legacy-sponge-1.21.1 -Clean
.\stop-one.ps1  -Name legacy-sponge-1.21.1
```

`-Clean` empties that server's PAL database first, which is what makes a join exercise the
premium registration path instead of the "welcome back" one. `-CleanWorld` is for the 26.x
SpongeVanilla builds, which write a `world_gen_settings.dat` they then refuse to read.
