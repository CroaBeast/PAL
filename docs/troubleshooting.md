# PAL Troubleshooting

This page lists the most common setup problems and the checks to run before reporting an issue.

## Server Starts, But Commands Do Not Work

Check:

- `commands.yml` has the command enabled.
- The command permission is granted.
- `options.permissions.override-op` in `config.yml` is not unexpectedly forcing explicit permissions for OPs.
- No other plugin owns the same command name, unless `override-existing: true` is set.

Useful commands:

```text
/pal info
/pal reload
```

## `/offline` Command Missing After Upgrading To 0.1.2

PAL 0.1.2 renamed the command that switches an account to password login. It is now `/offline`, configured under `commands.offline` in `commands.yml`, with its messages under `offline` in `messages.yml`. PAL does not rewrite existing config files, so installs created before 0.1.2 still use the old section names.

PAL keeps reading the old sections and logs a warning at startup that names each old section it found. To finish the upgrade:

1. In `commands.yml`, rename the old command section to `offline`. Set `name: offline`, `permission: pal.command.offline` and `usage: "/offline confirm"`, and remove `offline` from `aliases` if it is listed there.
2. In `messages.yml`, rename the old message section to `offline`, and update `password-required` so it mentions `/offline confirm`.
3. Grant `pal.command.offline` in your permission plugin (LuckPerms or similar). Groups that only had the old permission node lose access to the command until the new node is granted.
4. Run `/pal reload` or restart, and check that the warnings no longer appear.

The old command label is no longer registered. Players must use `/offline confirm`.

## Players Cannot Move, Chat or Use Commands

This usually means the player is still in pre-auth.

Check:

- The account exists: `/pal account <player>`.
- The session exists: `/pal session <player>`.
- The command being used before login is listed in `security.yml` under `auth.pre-auth-restrictions.allowed-commands`.
- If 2FA is enabled, the player may need `/pal2fa <code>`.

## Players Are Kicked For Timeout

Relevant config:

```yaml
auth:
  login:
    timeout-seconds: 90
    kick-on-timeout: true
```

Increase `timeout-seconds` for slower networks or set `kick-on-timeout: false` while testing.

## Premium Auto-Login Does Not Happen

PAL Free only auto-logins premium users when ownership is verified.

Valid proof sources:

- Bukkit `online-mode=true`.
- FastLogin verified the player.
- PAL proxy addon verified the login phase and published a verified bridge session.
- PAL Native login asked the player for encryption and Mojang confirmed the session.

Not valid proof:

- Mojang name lookup alone.

On a standalone offline-mode server with `premium.protocol.enabled: true`, PAL Native detects premium names and verifies their sessions during the first connection. If `/premium confirm` answers "reconnect within 5 minutes so Mojang can verify it", the current connection was not verified; reconnect within that time to request a new handshake. If it says ownership was not verified instead, check the startup log for `PAL Native login`: it says why the hook is off.

## FastLogin Is Installed, But PAL Does Not Use It

Check:

- FastLogin is enabled on the same platform where the login decision happens.
- `integrations.fastlogin.enabled: true`.
- `premium.fast-login.enabled: true`.
- The server/proxy logs do not show a FastLogin API loading warning.

PAL hooks FastLogin through isolated adapters. If the FastLogin plugin is installed but its API is incompatible, PAL should keep running and log the hook failure.

## Floodgate/Geyser Bedrock Detection Fails

Check:

- Floodgate is installed and enabled.
- `integrations.floodgate.enabled: true`.
- `premium.bedrock.floodgate.enabled: true`.
- The player UUID/name is the one Floodgate exposes.

Bedrock accounts are treated as separate identities unless Floodgate reports a linked Java identity.

## Two-Factor Codes Are Invalid

Check:

- `auth.two-factor.enabled: true`.
- The player's phone/server clocks are reasonably synchronized.
- `auth.two-factor.period-seconds` is normally `30`.
- `auth.two-factor.window` can be increased while testing clock drift.
- Backup codes are single-use and are stored hashed.

If a player loses all codes, use an admin password/session reset flow and remove 2FA from storage only after verifying ownership.

## Redis Bridge Does Not Sync Sessions

Check:

- Bukkit and proxy use `bridge.mode: REDIS`.
- Bukkit and proxy use the same `bridge.sec.secret`.
- `bridge.sec.secret` is not `change-me`.
- Redis URI, prefix and channel match.
- Firewall allows both Bukkit and proxy to reach Redis.

PAL logs a warning when Redis mode uses the default secret.

## DATABASE Bridge Does Not Sync Sessions

Check:

- Bukkit account storage uses remote SQL, not local-only SQLite.
- Proxy `bridge.database` points to the same remote SQL database and table prefix.
- `bridge.database.poll` is not too high.
- The proxy database credentials are not placeholder values.

SQLite is local-file storage. It should not be used for a normal multi-backend network unless the proxy and auth server intentionally share the same filesystem path.

## Direct Backend Access Is Still Possible

PAL's backend guard is an extra check, not a firewall replacement.

Recommended:

- Use proxy forwarding secrets.
- Firewall backend ports so only the proxy can connect.
- Enable `bridge.backend.guard` only after `bridge.backend.proxy-ips` is correct.

## PlaceholderAPI Placeholders Do Not Resolve

Check:

- PlaceholderAPI is installed and enabled.
- `integrations.placeholderapi.enabled: true`.
- `integrations.placeholderapi.register-expansion: true`.
- Use placeholders with the `pal` identifier, for example `%pal_authenticated%`.

Supported examples:

- `%pal_authenticated%`
- `%pal_session_source%`
- `%pal_session_expires%`
- `%pal_bridge_mode%`
- `%pal_storage_type%`
- `%pal_fastlogin_available%`
- `%pal_floodgate_available%`

## LuckPerms Contexts Do Not Apply

Check:

- LuckPerms is installed and enabled.
- `integrations.luckperms.enabled: true`.
- `integrations.luckperms.check-contexts: true`.
- Context names use the `pal:` prefix.

Examples:

```text
pal:authenticated=true
pal:session_source=premium
pal:2fa_pending=false
```

## Migration Imports Fail

Check:

- The provider is enabled under `storage.yml -> migrations.providers`.
- The source file exists if using SQLite.
- Remote source credentials are correct if using MySQL/MariaDB/PostgreSQL.
- Column names match the legacy plugin database schema.
- Unsupported legacy hashes may import but fail verification until the password is reset.

Run one provider first:

```text
/pal migrate authme
```

Then run all providers only after a successful backup/test import:

```text
/pal migrate all
```

## A Command Section Was Renamed In A Newer Release

Symptoms:

- The console logs that `commands.yml` or `messages.yml` still defines an old section, naming it and the key that replaced it.
- Players who had the old permission node suddenly get the no-permission message.

Checks:

- Compare your `commands.yml` and `messages.yml` against the ones inside the current jar.
- Check which node your permission plugin grants for that command.

Fixes:

- Rename the section reported in the warning to the new key. PAL keeps reading the old section until you do, but new options are only added under the new key.
- Update the `permission` value in `commands.yml` and grant the new node in your permission plugin, for example `pal.command.offline` for the offline-mode account command.
- Keeping the old node also works: set `permission` in `commands.yml` back to the node your groups already have.
