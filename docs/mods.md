# PAL on Modded Servers

PAL runs as a mod on Forge, NeoForge and Fabric, and as a plugin on Sponge. The auth stack
is the same code the Bukkit plugin uses: same accounts, same password hashing, same storage
and the same session bridge, so a modded backend and a Bukkit backend can share one
database and one proxy.

What changes is the platform layer. There is no Bukkit config library on a modded server
and no FastLogin, Floodgate, PlaceholderAPI or LuckPerms, so the config is plain properties
and the integrations are absent.

## Where the jar goes

| Platform | Folder |
| --- | --- |
| Forge, NeoForge, Fabric | `mods/` |
| Sponge, any implementation | `mods/plugins/` |

Sponge finds plugins through `additional-plugins-directory` in
`config/sponge/launch.properties`, which points at `mods/plugins`. A jar left in a root
`plugins/` folder is never located, and the server starts with no PAL and no error about it.

## Files

Written to `config/pal/` (Forge, NeoForge, Fabric) or the plugin's config directory
(Sponge) on first start.

| File | What it holds |
| --- | --- |
| `config.properties` | General options and message formatting tokens |
| `storage.properties` | SQLite or remote SQL settings |
| `bridge.properties` | Proxy bridge, Redis and backend guard settings |
| `security.properties` | Registration, password, session, brute-force and two-factor settings |
| `premium.properties` | Premium/offline account policy and login-phase proof settings |
| `pre-auth.properties` | Auth, lobby and limbo realm restrictions |
| `messages.properties` | Everything PAL says to a player |
| `database.db` | The SQLite file, when `storage.type=SQLITE` |

Older installs that already have `pal.properties` still work. PAL reads it as a fallback,
then lets any split file override the same key, so a server owner can migrate one section
at a time.

## Commands

| Command | What it does |
| --- | --- |
| `/register <password> <password>` | Creates the account and logs in |
| `/login <password>` | Logs in |
| `/logout` | Ends the session |
| `/premium` | Marks the account as premium, so the next join is verified by Mojang |
| `/2fa <code>` | Answers a two-factor login challenge |
| `/2fa setup` | Starts two-factor setup and shows the key to scan |
| `/2fa confirm <code>` | Finishes setup and prints the backup codes, once |
| `/2fa recovery <code>` | Answers a challenge with a backup code |
| `/2fa disable <code>` | Turns two-factor off for your account |

Two-factor is off until `auth.two-factor.enabled=true`. `2fa` is in the pre-auth
allow-list, because answering a challenge happens before authentication.

## Admin commands

Operator level 3 on Forge, NeoForge and Fabric, which is the only permission model a mod
loader has. Sponge has real permissions and uses `pal.admin`.

| Command | What it does |
| --- | --- |
| `/pal reload` | Rereads every PAL `.properties` file |
| `/pal account <player>` | Prints the stored account |
| `/pal force-login <player>` | Creates a session for an online player |
| `/pal force-logout <player>` | Invalidates the session |
| `/pal reset-password <player> <password>` | Sets a new password and ends the session |
| `/pal unregister <player>` | Deletes the account |

Every one of them writes the same audit entry the Bukkit plugin writes. `force-login` needs
the player online, because a session is bound to their address.

## Pre-auth restrictions

Until a player authenticates, PAL refuses what the realm they are in restricts:

| Key | What it refuses |
| --- | --- |
| `movement` | Walking. Looking around stays free |
| `chat` | Chat messages |
| `commands` | Every command except `allowed-commands` |
| `inventory` | Container clicks and the offhand swap |
| `item-drop` | Dropping items |
| `item-pickup` | Picking items up |
| `block-place` | Placing blocks and using blocks |
| `block-break` | Breaking blocks |
| `damage` | Taking or dealing damage, by keeping the player invulnerable |
| `interact` | Using items and interacting with entities |

On Forge, NeoForge and Fabric these are refused at the packet handler, before the server
acts on them. On Sponge they are refused through SpongeAPI events, because a SpongeAPI
plugin has no Minecraft classes to mix into.

## Realms

A realm is the role this server plays for one player, and a proxy assigns it over
`pal:realm`:

- `auth` restricts everything by default. A server with no proxy in front keeps every
  player here until they authenticate.
- `lobby` restricts nothing. A player who authenticates moves here.
- `limbo` is a holding server: no playing, but chat and commands still work.

Each realm can also carry a spawn and a set of potion effects:

```properties
pre-auth.auth.spawn.enabled=true
pre-auth.auth.spawn.world=minecraft:overworld
pre-auth.auth.spawn.x=0.5
pre-auth.auth.spawn.y=100
pre-auth.auth.spawn.z=0.5
pre-auth.auth.effects=blindness;1,slowness;5
```

An empty `world` means the player's own dimension. Effects are `id;level`, comma
separated. On Fabric 1.14.4 and 1.15.2 a spawn always lands in the player's own dimension:
dimensions were not registry keys yet in those versions.

## Talking to the proxy

Three channels, all signed with `bridge.secret`, which has to match the proxy's
`bridge.sec.secret`:

| Channel | Direction | What it carries |
| --- | --- | --- |
| `pal:hello` | backend to proxy | Which platform and PAL version this server runs |
| `pal:realm` | proxy to backend | The realm for this player, and the address they really came from |
| `pal:state` | backend to proxy | This player just authenticated, or just stopped being authenticated |

`pal:state` is what makes `/login` move a player immediately instead of on the bridge's
next poll. It is a hint and never a grant: the proxy still reads the session from the
bridge before letting anyone past the auth server, so a forged message buys nothing.

The address on `pal:realm` matters more than it looks. Behind a proxy every player's socket
address is the proxy's own, and PAL binds sessions to the address, so without the forwarded
one every player would share a single identity.

## Premium accounts

`/premium` marks an account, and from the next join the server asks that connection for
encryption and lets vanilla verify the session with Mojang. A verified premium player is
logged in without a password.

PAL never treats a name lookup as proof. On a modded server the proof is one of:

- The server runs `online-mode=true`, so Mojang verified everyone.
- The account is marked premium, `premium.protocol.enabled=true`, and vanilla's own
  handshake verified the session.
- The PAL proxy handled the login phase and published a session through the bridge.

All four loaders carry that gate now, Sponge included. Its Minecraft comes from
VanillaGradle instead of Loom, and Sponge is told to load the mixin through the jar's
`MixinConfigs` manifest attribute; it logs a warning that a plugin is modifying the server,
which is expected.

Once that proof exists, a modded server does the same three things the Bukkit plugin does:

- **Creates the account.** A verified premium player who has never been here gets a premium
  account made for them instead of a prompt to pick a password.
- **Upgrades an offline account**, when `upgrade-offline-on-verified-login` is on and only
  on a verified connection. The old account and its password go with it, so the name stops
  belonging to whoever registered it first.
- **Follows a rename.** Accounts are matched by Mojang UUID, not by name, so a player who
  renamed lands on the account they already had and the stored name is moved over, name
  lock included.

A rename is picked up even when the connection could not be verified. The login gate only
challenges names it has stored, so a renamed player arrives unchallenged, but the identity
lookup that runs after the join already says which Mojang UUID owns the new name. If that
UUID is one of PAL's premium accounts, the gate is armed for the new name and the player is
asked to reconnect. The next connection is challenged, Mojang settles it, and the account is
found by UUID and renamed. Arming the gate also closes the name to anyone else, who now
fails vanilla's handshake instead of getting a password prompt.

## Protecting premium names

An offline registration for a name that belongs to a Mojang account is governed by
`protect-premium-name-from-offline` and `block-if-premium-name-exists`:

| Value | What happens |
| --- | --- |
| `BLOCK` | Refused. The name stays with whoever owns it |
| `ALLOW` | Registered offline anyway |
| `ASK` | Refused once with an explanation; running the same command again registers it |

`offline-accounts.enabled=false` turns passwords off entirely, leaving premium as the only
way in. And `trust-name-lookup` makes PAL accept a name lookup as proof of ownership: it
defaults to false and should stay there, because a lookup says a name exists, never who is
holding the keyboard.

## Storage

Only the SQLite driver ships inside the mod jar. `MYSQL`, `MARIADB` and `POSTGRESQL` work,
but the driver has to be on the server classpath already, and PAL says so with a clear
error when it is not.

## Config reference

The keys below are grouped by the file that ships them. They are still plain Java
properties, so `key=value` syntax and backslash escaping rules apply.

```properties
# config.properties
options.update-check=false
options.console.colored=false
options.console.show-message-type=true
options.permissions.override-op=false
messages.prefix-key=prefix
messages.prefix=[PAL]
messages.center-prefix=<center>
messages.line-separator=\n

# security.properties
auth.registration.enabled=true
auth.registration.allowed-name-pattern=^[A-Za-z0-9_]{3,16}$
auth.passwords.require-repeat-on-register=true
auth.passwords.min-length=6
auth.passwords.max-length=64
auth.passwords.block-username=true
auth.passwords.rehash-on-login=true
auth.brute-force.enabled=true
auth.login.max-attempts=5
auth.brute-force.window-seconds=300
auth.brute-force.lockout-seconds=300
auth.brute-force.ip-throttle-ms=750
auth.brute-force.username-throttle-ms=750
auth.sessions.enabled=true
auth.sessions.duration-minutes=30
auth.sessions.bind-ip=true
auth.sessions.bind-username=true
auth.sessions.invalidate-on-password-change=true
auth.two-factor.enabled=false
auth.two-factor.totp=true
auth.two-factor.backup-codes=true
auth.two-factor.backup-code-amount=8
auth.two-factor.issuer=PAL
auth.two-factor.digits=6
auth.two-factor.period-seconds=30
auth.two-factor.window=1
auth.two-factor.max-attempts=5

# storage.properties
storage.type=SQLITE
storage.table-prefix=pal_
storage.sqlite-file=database.db
storage.host=localhost
storage.port=3306
storage.database=pal
storage.username=username
storage.password=password
storage.ssl=true

# bridge.properties
# change-me is treated as unset: PAL will not talk to a proxy at all.
bridge.enabled=false
bridge.mode=DISABLED
bridge.secret=change-me
bridge.servers=1
bridge.auth-server=auth
bridge.require-secret=true
bridge.redis-uri=redis://localhost:6379/0
bridge.redis-prefix=pal:
bridge.redis-channel=pal:auth
bridge.backend-guard=false
bridge.role-skew-seconds=30
bridge.proxy-addresses=127.0.0.1,::1

# premium.properties
premium.enabled=true
premium.mode=HYBRID
premium.fast-login.enabled=false
premium.fast-login.required=false
premium.fast-login.auto-detect=false
premium.pal-resolver.enabled=true
premium.pal-resolver.cache-minutes=1440
premium.pal-resolver.timeout-ms=5000
premium.pal-resolver.trust-name-lookup=false
premium.pal-resolver.bukkit-online-mode-proof=true
premium.pal-resolver.fallback-on-mojang-error=OFFLINE_LOGIN
premium.protocol.enabled=true
premium.protocol.mode=PAL_NATIVE
premium.protocol.phase-required=true
premium.protocol.timeout-ms=5000
premium.detect.mode=LOOKUP
premium.detect.lookup-wait-ms=2000
premium.premium-accounts.auto-login=true
premium.premium-accounts.upgrade-offline-on-verified-login=true
premium.premium-accounts.protect-premium-name-from-offline=true
premium.offline-accounts.enabled=true
premium.offline-accounts.block-if-premium-name-exists=ASK
premium.bedrock.floodgate.enabled=false
premium.bedrock.floodgate.auto-login=false

# pre-auth.properties
pre-auth.timeout-seconds=90
pre-auth.kick-on-timeout=true
pre-auth.default-realm=AUTO

pre-auth.<realm>.restrict.<key>=true|false
pre-auth.<realm>.allowed-commands=login,l,register,reg,logout,premium
pre-auth.<realm>.spawn.enabled=false
pre-auth.<realm>.spawn.world=
pre-auth.<realm>.spawn.x=0
pre-auth.<realm>.spawn.y=64
pre-auth.<realm>.spawn.z=0
pre-auth.<realm>.spawn.yaw=0
pre-auth.<realm>.spawn.pitch=0
pre-auth.<realm>.effects=
```

`<realm>` is `auth`, `lobby` or `limbo`. A backslash is an escape character in a properties
file, so a name pattern needs `\\d` rather than `\d`.

With `bridge.backend-guard=true`, a connection whose address is not in
`bridge.proxy-addresses` is kicked with `pre-auth.proxy-required`, so the backend is only
reachable through the proxy.

## Messages

`messages.properties` holds every line PAL sends, and follows the same conventions as the
Bukkit `messages.yml`:

| Token | What it does |
| --- | --- |
| `<P>` | Replaced by the `prefix` entry. Drop it to send a line without a prefix |
| `<n>` | A line break |
| `&a` | Colour and format codes |
| `{name}` | A placeholder PAL fills in, such as `{player}` or `{error}` |

The `.properties` files are copied out of the jar on first start, and anything an owner
deletes from them keeps answering from the shipped copy. A key added in a later release
applies without regenerating the file.

## Supported versions

| Loader | Minecraft |
| --- | --- |
| Forge | Legacy: 1.8.9-1.16.5 (Java 8), 1.17.1 (Java 16), 1.18.2-1.20.1 (Java 17); Modern: 1.20.4 (Java 17), 1.20.5-1.21.11 (Java 21), 26.1-26.2 (Java 25) |
| NeoForge | 1.21-1.21.11 (Java 21), 26.1-26.2 (Java 25) |
| Fabric | Legacy: 1.14.4-1.16.5 (Java 8); Modern: 1.17-1.17.1 (Java 16), 1.18-1.20.4 (Java 17), 1.20.5-1.21.11 (Java 21), 26.1-26.2 (Java 25) |
| Sponge | 1.16.5-26.2 (Java 8, SpongeAPI 8-20 metadata range), on SpongeVanilla, SpongeForge and SpongeNeo |

Every entry in that table is one artifact, compiled against the representative version
listed in the loader matrix, at the Java release that version actually requires. Forge,
NeoForge and Fabric each used to ship "Modern" as a single artifact compiled only against
the newest version in the range, which meant a server on an older Minecraft version in
that range had no JVM able to load the jar at all; see each loader's `MATRIX.md` under
`platform/mod/<loader>/`, and Sponge's under `platform/server/sponge/`.

Forge 1.18.1 and Forge 1.20.2-1.20.3 are the known uncovered gaps. They sit between the
Java 17 ranges, but each needs a different Forge major from the neighboring artifact:
1.18.1 tops out at Forge 39.x, while 1.20.2 tops out at Forge 48.x. The shipped Forge
Java 17 artifacts compile against Forge 40.x for 1.18.2-1.20.1 and Forge 49.x for
1.20.4, so PAL does not claim those gaps.

Eleven modded artifacts boot a real server and initialize PAL. The two newly added Forge
legacy artifacts, `PAL-Forge-Legacy-Java8` and `PAL-Forge-Legacy-Java16`, plus
`PAL-Forge-Java25`, build cleanly but have not been boot-tested yet.

`PAL-Sponge` is the only one tested with a client attached: twenty-one servers, sixteen
SpongeVanilla plus SpongeForge and SpongeNeo, each one joined with a real premium account
and each one registering and logging it in on the first join. Forge, NeoForge and Fabric
have not had that test: see [Limitations](limitations.md).

## What is not there yet

- No GUI, no PlaceholderAPI, no LuckPerms contexts, no FastLogin, no Floodgate.
- No migration command: importing from another auth plugin is Bukkit-only for now.
- Teleport restriction: a frozen player cannot walk to a portal, so it is not enforced
  separately the way Bukkit does.
