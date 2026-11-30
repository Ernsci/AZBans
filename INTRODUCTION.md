# IZBans

## Description

IZBans is a complete punishment system for Paper/Folia servers: tempbans and
permbans with IP-range bans, tempmutes, warns with auto-escalation, staff
notes, freeze, teleport, evidence history, and a customizable ban screen. It
is built to run on a busy network without touching the main thread.

Free plugin. Drop the jar in `plugins/`, start the server, then edit
`plugins/IZBans/config.yml` if needed.

## Features

- Tempbans with **IP bans** (IPv4 + IPv6 `/64` prefixes, private-IP protection)
- Permanent bans (account, with optional IP)
- Tempmutes blocking chat, commands, signs, and books
- Warns with automatic mute escalation
- Freeze mode and cross-world teleport (`tp` / `tphere` / `tpback`)
- **No look-alike IDs**: every punishment gets a unique ID (no 0/O, 1/l)
- Ban-evasion alerts: alts sharing a banned IP are blocked and reported to staff
- Paged history, alt detection, staff history, private notes
- Network-ready: shared MySQL/MariaDB, automatic in-place schema migrations, per-server audit stamping, graceful degraded mode on database outages
- Punishment templates: YAML-defined presets (fixed reason + duration) with configurable warn-escalation ladders, applied with `/izbans use <template> <user>`
- Discord webhook for punishments
- Public API + cancellable events for other plugins

## Commands

| Command | Description |
|---|---|
| `/tempban <user> <duration> <reason>` | Ban the account and its IP for a duration |
| `/permban <user> <reason> [-ip]` | Permanent ban (add `-ip` for an IP ban) |
| `/tempmute <user> <duration> <reason>` | Mute chat, commands, signs, and books |
| `/unban <user> [reason]` | Lift a ban (and its IP ban) |
| `/unmute <user> [reason]` | Lift a mute |
| `/kick <user> <reason>` | Kick a player (recorded in history) |
| `/warn <user> <reason>` | Warn, with auto-mute escalation |
| `/check <user>` | Current ban/mute, time left, ID, warn count |
| `/history <user> [page]` | Full evidence record |
| `/alts <user>` | Other accounts on the same IP |
| `/banlist [page]` / `/mutelist [page]` | Active punishments |
| `/note <user> <text>` | Private staff note |
| `/freeze <player>` | Screenshare-style freeze |
| `/tp <player>` / `/tphere <player>` / `/tpback` | Cross-world teleport |
| `/izbans help` | Show command help |
| `/izbans reload` | Reload config and messages |
| `/izbans support` | Show the support Discord |
| `/izbans preview <screen>` | Test ban/mute screens without banning anyone |
| `/izbans staffhistory <staff> [page]` | What a staff member issued |
| `/izbans staffstats <staff> [days]` | Staff activity totals (default 30d) |
| `/izbans use <template> <user> [-s]` | Apply a punishment template |
| `/izbans templates` | List configured templates |
| `/izbans ipexempt add/remove/list` | IP-ban exemptions |

Alias: `/ab` for `/izbans`.

Durations: `30s`, `15m`, `2h`, `7d`, `2w`, `1mo`, `1y` and combinations like `1d12h`.
`1mo` is 30 days, `1y` is 365 days. Use `-s` for a silent (staff-only) punishment, `-ip` on a permban to also ban the IP, and `-server` to scope a punishment to this server only (punishments are network-wide by default when servers share one database).

## Permissions

| Permission | Allows |
|---|---|
| `izbans.ban` | tempban and permban |
| `izbans.unban` / `izbans.mute` / `izbans.unmute` | lift punishments |
| `izbans.kick` / `izbans.warn` | kick / warn |
| `izbans.check` / `izbans.history` / `izbans.alts` | inspect players |
| `izbans.banlist` | banlist + mutelist |
| `izbans.note` / `izbans.staffhistory` / `izbans.staffstats` | notes + staff review |
| `izbans.use` / `izbans.templates` | punishment templates |
| `izbans.freeze` | freeze |
| `izbans.ipexempt` | manage IP exemptions |
| `izbans.tp` | teleport commands |
| `izbans.preview` | preview screens |
| `izbans.reload` | reload config and messages |
| `izbans.notify` | staff alerts |
| `izbans.view.ip` | see full IPs |
| `izbans.exempt` | cannot be punished |
| `izbans.exempt.ip` | skipped by IP bans |
| `izbans.exempt.tp` | cannot be pulled with `tphere` |

## Support

Discord support for this plugin: https://discord.gg/MwjpYSA5jg

## Requirements

- Paper or Folia 1.21.x–latest (Java 21 runtime)
- Spigot 1.21.x best-effort (legacy command bridge included; Adventure/MiniMessage UI is Paper-native)
- No dependencies (SQLite bundled; MySQL optional)

## Benefits

- Catches alts, not just accounts — shared-IP bans hit alt networks, not innocent housemates (exemptions for shared networks).
- Every punishment is quotable evidence: unique IDs, expiry, who lifted it and why.
- Server lag is not the price of enforcement: login checks read an in-memory cache, never the database.
- Player-facing screens are fully configurable, previewable, and injection-safe.
