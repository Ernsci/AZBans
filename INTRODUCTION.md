# AdvancedBans

## Description

AdvancedBans is a complete punishment system for Paper servers: tempbans and
permbans with IP-range bans, tempmutes, warns with auto-escalation, staff
notes, freeze, teleport, evidence history, and a customizable ban screen. It
is built to run on a busy network without touching the main thread.

Requires **Paper 26.3 and Java 25**. Buy it, drop the jar in `plugins/`, paste
your license key into `config.yml`, and you're done.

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
- Punishment templates: YAML-defined presets (fixed reason + duration) with configurable warn-escalation ladders, applied with `/ab use <template> <user>`
- Discord webhook for punishments
- Public API + cancellable events for other plugins

## Commands (all under `/ab`)

| Command | Description |
|---|---|
| `/ab tempban <user> <duration> <reason>` | Ban the account and its IP for a duration |
| `/ab tempmute <user> <duration> <reason>` | Mute chat, commands, signs, and books |
| `/ab permban <user> [reason]` | Permanent ban (add `-ip` for an IP ban) |
| `/ab unban <user> [reason]` | Lift a ban (and its IP ban) |
| `/ab unmute <user> [reason]` | Lift a mute |
| `/ab kick <user> <reason>` | Kick a player (recorded in history) |
| `/ab warn <user> <reason>` | Warn, with auto-mute escalation |
| `/ab check <user>` | Current ban/mute, time left, ID, warn count |
| `/ab history <user> [page]` | Full evidence record |
| `/ab alts <user>` | Other accounts on the same IP |
| `/ab banlist [page]` / `/ab mutelist [page]` | Active punishments |
| `/ab note <user> <text>` | Private staff note |
| `/ab staffhistory <staff> [page]` | What a staff member issued |
| `/ab staffstats <staff> [days]` | Staff activity totals (default 30d) |
| `/ab use <template> <user> [-s]` | Apply a punishment template |
| `/ab templates` | List configured templates |
| `/ab freeze <player>` | Screenshare-style freeze |
| `/ab ipexempt add/remove/list` | IP-ban exemptions |
| `/ab tp / tphere / tpback` | Cross-world teleport |
| `/ab preview <screen>` | Test ban/mute screens without banning anyone |
| `/ab support` | Show the support Discord |
| `/ab reload` | Reload config and messages |

Durations: `30s`, `15m`, `2h`, `7d`, `2w`, `1mo`, `1y` and combinations like `1d12h`.
`1mo` is 30 days, `1y` is 365 days. Use `-s` for a silent (staff-only) punishment, `-ip` on a permban to also ban the IP, and `-server` to scope a punishment to this server only (punishments are network-wide by default when servers share one database).

## Permissions

| Permission | Allows |
|---|---|
| `advancedbans.ban` | tempban and permban |
| `advancedbans.unban` / `advancedbans.mute` / `advancedbans.unmute` | lift punishments |
| `advancedbans.kick` / `advancedbans.warn` | kick / warn |
| `advancedbans.check` / `advancedbans.history` / `advancedbans.alts` | inspect players |
| `advancedbans.banlist` | banlist + mutelist |
| `advancedbans.note` / `advancedbans.staffhistory` / `advancedbans.staffstats` | notes + staff review |
| `advancedbans.use` / `advancedbans.templates` | punishment templates |
| `advancedbans.freeze` | freeze |
| `advancedbans.ipexempt` | manage IP exemptions |
| `advancedbans.tp` | teleport commands |
| `advancedbans.preview` | preview screens |
| `advancedbans.notify` | staff alerts |
| `advancedbans.view.ip` | see full IPs |
| `advancedbans.exempt` | cannot be punished |
| `advancedbans.exempt.ip` | skipped by IP bans |
| `advancedbans.exempt.tp` | cannot be pulled with `tphere` |

## Support

Discord support for this plugin: https://discord.gg/MwjpYSA5jg

## Requirements

- Paper 26.3+
- Java 25
- No dependencies (SQLite bundled; MySQL optional)

## Benefits

- Catches alts, not just accounts — shared-IP bans hit alt networks, not innocent housemates (exemptions for shared networks).
- Every punishment is quotable evidence: unique IDs, expiry, who lifted it and why.
- Server lag is not the price of enforcement: login checks read an in-memory cache, never the database.
- Player-facing screens are fully configurable, previewable, and injection-safe.
