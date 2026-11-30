# AZBans

Punishment management for Paper: tempbans and permbans with IP bans, tempmutes,
warns, notes, freeze, and teleport. SQLite by default, MySQL/MariaDB optional.

Requires Paper 26.3 and Java 25.

## Install

1. Put `AZBans.jar` in `plugins/`.
2. Start the server once, then edit `plugins/AZBans/config.yml` as needed.
   restart, and edit `config.yml` / `lang/en.yml` at will.

## Commands

All under `/azbans`. Use `-s` before the reason for a silent punishment (no public
broadcast, staff still notified). Use `-ip` on a permban to also ban the IP.
Add `-server` to scope a punishment to this server only; by default punishments
are network-wide when servers share one database.

| Command | Description |
|---|---|
| `/tempban <user> <duration> <reason...>` | Ban the account and its IP for a duration |
| `/tempmute <user> <duration> <reason...>` | Mute chat, commands, signs, and books for a duration |
| `/permban <user> <reason...>` | Permanently ban the account (`-ip` also bans the IP) |
| `/unban <user> [reason]` | Lift a ban and its IP ban |
| `/unmute <user> [reason]` | Lift a mute |
| `/kick <user> <reason...>` | Kick a player (recorded in history) |
| `/warn <user> <reason...>` | Warn a player (auto-mutes if escalation triggers) |
| `/check <user>` | Current ban/mute, remaining time, IDs, warn count |
| `/history <user> [page]` | Full record, newest first |
| `/alts <user>` | Other accounts seen on the same IP |
| `/banlist [page]` | Active bans |
| `/mutelist [page]` | Active mutes |
| `/note <user> <text...>` | Private staff note |
| `/azbans staffhistory <staff> [page]` | Punishments a staff member issued |
| `/azbans staffstats <staff> [days]` | Staff activity totals (default 30d) |
| `/azbans use <template> <user> [-s]` | Apply a punishment template |
| `/azbans templates` | List configured templates |
| `/freeze <player>` | Toggle freeze: no move, build, interact, or commands; chat goes to staff only |
| `/azbans ipexempt add <user>` | Exempt an account from IP bans |
| `/azbans ipexempt remove <user>` | Remove the exemption |
| `/azbans ipexempt list` | List exemptions |
| `/tp <player>` | Teleport to the player (any world) |
| `/tphere <player>` | Pull the player to you |
| `/tpback` | Return to your location before the last `/tp` |
| `/azbans preview <screen>` | Render a ban/mute screen: `tempban`, `permban`, `ip-linked`, `mute-chat`, `mute-command`, `mute-join` |
| `/azbans support` | Show the Discord invite |
| `/azbans reload` | Reload config and lang files |

Durations: `30s`, `15m`, `2h`, `7d`, `2w`, `1mo`, `1y`, or combinations like `1d12h`.
`1mo` is 30 days, `1y` is 365 days.

## Permissions

| Permission | Allows |
|---|---|
| `azbans.ban` | tempban and permban |
| `azbans.unban` | `/unban` |
| `azbans.mute` | tempmute |
| `azbans.unmute` | `/unmute` |
| `azbans.kick` | `/kick` |
| `azbans.warn` | `/warn` |
| `azbans.check` | `/check` |
| `azbans.history` | `/history` |
| `azbans.alts` | `/alts` |
| `azbans.banlist` | `/banlist` and `/mutelist` |
| `azbans.note` | `/note` |
| `azbans.staffhistory` | `/azbans staffhistory` |
| `azbans.staffstats` | `/azbans staffstats` |
| `azbans.use` | `/azbans use` |
| `azbans.templates` | `/azbans templates` |
| `azbans.freeze` | `/freeze` |
| `azbans.ipexempt` | `/azbans ipexempt` |
| `azbans.reload` | `/azbans reload` |
| `azbans.tp` | `/tp`, `/tphere`, `/tpback` |
| `azbans.preview` | `/azbans preview` |
| `azbans.view.ip` | See full IP addresses (otherwise masked) |
| `azbans.notify` | Receive staff notifications and rejoin alerts |
| `azbans.exempt` | Holder cannot be punished |
| `azbans.exempt.ip` | Holder is skipped by IP bans |
| `azbans.exempt.tp` | Holder cannot be pulled with `/tphere` |

Console can run everything and cannot be punished.

## Config options

`config.yml` holds storage (`sqlite` or `mysql` with HikariCP),
`templates.yml` (named punishment templates with optional warn-escalation ladders),
`durations.min` / `durations.max`, `limits.reason-max-length`,
`ip-bans.allow-private-ips` (default `false`), `ip-bans.ipv6-prefix-length`
(default `64`), `mute.blocked-commands`, `warn-escalation` (threshold, window
days, mute duration), `broadcast.enabled`, `alerts.rejoin-attempt` with
`alerts.rate-limit-seconds`, `retention.ip-history-days`, `discord` webhook
(disabled by default), `screens` (`server-name`, `appeal-link`, `date-format`,
`timezone`, `permanent-text`, `show-staff`, `staff-hidden-name`,
`remaining-units`, `remaining-separator`, `remaining-drop-zero`,
`remaining-seconds-under-minute-only`), `reason-presets` for tab completion,
`metrics.enabled` (bStats opt-out), and `support.discord-invite`.
`lang/en.yml` holds every player-facing string, including the `screens` lists
in MiniMessage.

## Storage and migrations

SQLite is the zero-config default (`storage.type: sqlite`); nothing else is
required. For a network, point every server at the **same MySQL/MariaDB**
database (`storage.type: mysql`, see the annotated `storage` block in
`config.yml`) and give each server its own name under `network.server-name`
(leave empty to auto-generate a stable per-machine id).

Every punishment, warn, note, teleport and join attempt is stamped with the
issuing server, and punishments carry a scope (`network` by default). The
schema is versioned (`schema_version` table) and migrated automatically and
idempotently on boot — existing databases are upgraded in place, with
`updated_at` backfilled from `created` and all existing punishment data
preserved. New installs start at the latest schema.

Database outages degrade gracefully: punishments stay enforced from the
in-memory cache, new writes are logged and dropped instead of blocking the
main thread, and normal operation resumes automatically once the database is
reachable again. Nothing in the plugin ever blocks the server thread on the
database.

Tempbans ban the account and the last known IP together. IPv6 is matched on the
configured `/64`-style prefix. Offline names resolve from the plugin's own
player table, never from a blocking lookup. Login bans are checked from an
in-memory cache. Expired and lifted punishments stay in history.

## Support

Join the support Discord in game with `/azbans support`.

Support: https://discord.gg/MwjpYSA5jg

## Metrics

Self-hosted anonymous usage metrics: the plugin pings your license server
every 6 hours, and the License Console Overview shows server counts and
version breakdowns per plugin. `metrics.enabled: false` opts out.

## Known limits

- Player name resolution caches the whole `players` table in memory at
  boot; on a very large network this is a few MB per hundred thousand
  known players.
- Punishments issued through the `AZBansApi` (by other plugins)
  do not trigger the staff broadcasts and webhook — add your own
  notification if you need one.
- Network synchronization requires a shared MySQL/MariaDB; SQLite is
  single-server only. Cross-server enforcement applies to punishments
  in scope `network` (the default).
