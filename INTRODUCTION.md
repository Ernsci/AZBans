# AZBans

## Description

AZBans is a complete punishment system for Paper/Folia servers: tempbans and
permbans with IP-range bans, tempmutes, warns with auto-escalation, staff
notes, freeze, teleport, evidence history, and a customizable ban screen. It
is built to run on a busy network without touching the main thread.

Free plugin. Drop the jar in `plugins/`, start the server, then edit
`plugins/AZBans/config.yml` if needed.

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
- Punishment templates: YAML-defined presets (fixed reason + duration) with configurable warn-escalation ladders, applied with `/azbans use <template> <user>`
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
| `/azbans help` | Show command help |
| `/azbans reload` | Reload config and messages |
| `/azbans support` | Show the support Discord |
| `/azbans preview <screen>` | Test ban/mute screens without banning anyone |
| `/azbans staffhistory <staff> [page]` | What a staff member issued |
| `/azbans staffstats <staff> [days]` | Staff activity totals (default 30d) |
| `/azbans use <template> <user> [-s]` | Apply a punishment template |
| `/azbans templates` | List configured templates |
| `/azbans ipexempt add/remove/list` | IP-ban exemptions |

Alias: `/ab` for `/azbans`.

Durations: `30s`, `15m`, `2h`, `7d`, `2w`, `1mo`, `1y` and combinations like `1d12h`.
`1mo` is 30 days, `1y` is 365 days. Use `-s` for a silent (staff-only) punishment, `-ip` on a permban to also ban the IP, and `-server` to scope a punishment to this server only (punishments are network-wide by default when servers share one database).

## Permissions

| Permission | Allows |
|---|---|
| `azbans.ban` | tempban and permban |
| `azbans.unban` / `azbans.mute` / `azbans.unmute` | lift punishments |
| `azbans.kick` / `azbans.warn` | kick / warn |
| `azbans.check` / `azbans.history` / `azbans.alts` | inspect players |
| `azbans.banlist` | banlist + mutelist |
| `azbans.note` / `azbans.staffhistory` / `azbans.staffstats` | notes + staff review |
| `azbans.use` / `azbans.templates` | punishment templates |
| `azbans.freeze` | freeze |
| `azbans.ipexempt` | manage IP exemptions |
| `azbans.tp` | teleport commands |
| `azbans.preview` | preview screens |
| `azbans.reload` | reload config and messages |
| `azbans.notify` | staff alerts |
| `azbans.view.ip` | see full IPs |
| `azbans.exempt` | cannot be punished |
| `azbans.exempt.ip` | skipped by IP bans |
| `azbans.exempt.tp` | cannot be pulled with `tphere` |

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
