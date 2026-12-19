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
| Forge | `PAL-Forge-Legacy` | 1.18.2 / Java 17 | 1.18.2-1.20.1 |
| Forge | `PAL-Forge-Java17` | 1.20.4 / Java 17 | 1.20.4 |
| Forge | `PAL-Forge-Java21` | 1.21.11 / Java 21 | 1.20.5-1.21.11 |
| Forge | `PAL-Forge-Java25` | 26.2 / Java 25 | 26.1-26.2 |
| NeoForge | `PAL-NeoForge-Java21` | 1.21.11 / Java 21 | 1.21-1.21.11 |
| NeoForge | `PAL-NeoForge-Java25` | 26.2 / Java 25 | 26.1-26.2 |
| Sponge | `PAL-Sponge-Legacy` | 1.16.5 / Java 8 | 1.8-1.20.6 |
| Sponge | `PAL-Sponge-Modern` | 1.21.1 / Java 21 | 1.21-26.2 |

Forge 1.18.1 and 1.20.2-1.20.3 are not covered by a shipped jar. Testing them requires
new single-version Forge modules rather than widening the neighboring Java 17 artifacts.
