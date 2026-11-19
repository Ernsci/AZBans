# AdvancedBans

Punishment management for Paper: tempbans and permbans with IP bans, tempmutes,
warns, notes, freeze, and teleport. SQLite by default, MySQL/MariaDB optional.

Requires Paper 26.3 and Java 25.

## Install

1. Put `AdvancedBans.jar` in `plugins/`.
2. Start the server once. Put your license key in `config.yml` (`license-key`),
   restart, and edit `config.yml` / `lang/en.yml` at will.

## Commands

All under `/ab`. Use `-s` before the reason for a silent punishment (no public
broadcast, staff still notified). Use `-ip` on a permban to also ban the IP.
Add `-server` to scope a punishment to this server only; by default punishments
are network-wide when servers share one database.

| Command | Description |
|---|---|
| `/ab tempban <user> <duration> <reason...>` | Ban the account and its IP for a duration |
| `/ab tempmute <user> <duration> <reason...>` | Mute chat, commands, signs, and books for a duration |
| `/ab permban <user> <reason...>` | Permanently ban the account (`-ip` also bans the IP) |
| `/ab unban <user> [reason]` | Lift a ban and its IP ban |
| `/ab unmute <user> [reason]` | Lift a mute |
| `/ab kick <user> <reason...>` | Kick a player (recorded in history) |
| `/ab warn <user> <reason...>` | Warn a player (auto-mutes if escalation triggers) |
| `/ab check <user>` | Current ban/mute, remaining time, IDs, warn count |
| `/ab history <user> [page]` | Full record, newest first |
| `/ab alts <user>` | Other accounts seen on the same IP |
| `/ab banlist [page]` | Active bans |
| `/ab mutelist [page]` | Active mutes |
| `/ab note <user> <text...>` | Private staff note |
| `/ab staffhistory <staff> [page]` | Punishments a staff member issued |
| `/ab staffstats <staff> [days]` | Staff activity totals (default 30d) |
| `/ab use <template> <user> [-s]` | Apply a punishment template |
| `/ab templates` | List configured templates |
| `/ab freeze <player>` | Toggle freeze: no move, build, interact, or commands; chat goes to staff only |
| `/ab ipexempt add <user>` | Exempt an account from IP bans |
| `/ab ipexempt remove <user>` | Remove the exemption |
| `/ab ipexempt list` | List exemptions |
| `/ab tp <player>` | Teleport to the player (any world) |
| `/ab tphere <player>` | Pull the player to you |
| `/ab tpback` | Return to your location before the last `/ab tp` |
| `/ab preview <screen>` | Render a ban/mute screen: `tempban`, `permban`, `ip-linked`, `mute-chat`, `mute-command`, `mute-join` |
| `/ab support` | Show the Discord invite |
| `/ab reload` | Reload config and lang files |

Durations: `30s`, `15m`, `2h`, `7d`, `2w`, `1mo`, `1y`, or combinations like `1d12h`.
`1mo` is 30 days, `1y` is 365 days.

## Permissions

| Permission | Allows |
|---|---|
| `advancedbans.ban` | tempban and permban |
| `advancedbans.unban` | `/ab unban` |
| `advancedbans.mute` | tempmute |
| `advancedbans.unmute` | `/ab unmute` |
| `advancedbans.kick` | `/ab kick` |
| `advancedbans.warn` | `/ab warn` |
| `advancedbans.check` | `/ab check` |
| `advancedbans.history` | `/ab history` |
| `advancedbans.alts` | `/ab alts` |
| `advancedbans.banlist` | `/ab banlist` and `/ab mutelist` |
| `advancedbans.note` | `/ab note` |
| `advancedbans.staffhistory` | `/ab staffhistory` |
| `advancedbans.staffstats` | `/ab staffstats` |
| `advancedbans.use` | `/ab use` |
| `advancedbans.templates` | `/ab templates` |
| `advancedbans.freeze` | `/ab freeze` |
| `advancedbans.ipexempt` | `/ab ipexempt` |
| `advancedbans.reload` | `/ab reload` |
| `advancedbans.tp` | `/ab tp`, `/ab tphere`, `/ab tpback` |
| `advancedbans.preview` | `/ab preview` |
| `advancedbans.view.ip` | See full IP addresses (otherwise masked) |
| `advancedbans.notify` | Receive staff notifications and rejoin alerts |
| `advancedbans.exempt` | Holder cannot be punished |
| `advancedbans.exempt.ip` | Holder is skipped by IP bans |
| `advancedbans.exempt.tp` | Holder cannot be pulled with `/ab tphere` |

Console can run everything and cannot be punished.

## Config options

`config.yml` holds `license-key`, storage (`sqlite` or `mysql` with HikariCP),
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

Join the support Discord in game with `/ab support`.

Support: https://discord.gg/MwjpYSA5jg

## Metrics

Self-hosted anonymous usage metrics: the plugin pings your license server
every 6 hours, and the License Console Overview shows server counts and
version breakdowns per plugin. `metrics.enabled: false` opts out.

## Known limits

- Player name resolution caches the whole `players` table in memory at
  boot; on a very large network this is a few MB per hundred thousand
  known players.
- Punishments issued through the `AdvancedBansApi` (by other plugins)
  do not trigger the staff broadcasts and webhook — add your own
  notification if you need one.
- Network synchronization requires a shared MySQL/MariaDB; SQLite is
  single-server only. Cross-server enforcement applies to punishments
  in scope `network` (the default).
