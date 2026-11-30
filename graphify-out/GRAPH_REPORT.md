# Graph Report - Development  (2026-11-29)

## Corpus Check
- Corpus is ~25,810 words - fits in a single context window. You may not need a graph.

## Summary
- 855 nodes · 2133 edges · 65 communities (57 shown, 8 thin omitted)
- Extraction: 89% EXTRACTED · 11% INFERRED · 0% AMBIGUOUS · INFERRED: 236 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- Community 0
- Community 1
- Community 2
- Community 3
- Community 4
- Community 5
- Community 6
- Community 7
- Community 8
- Community 9
- Community 10
- Community 11
- Community 12
- Community 14
- Community 15
- Community 16
- Community 17
- Community 18
- Community 19
- Community 20
- Community 21
- Community 22
- Community 23
- Community 24
- Community 25
- Community 26
- Community 27
- Community 28
- Community 30
- Community 31
- Community 32
- Community 33
- Community 34
- Community 35
- Community 36
- Community 37
- Community 38
- Community 39
- Community 40
- Community 41
- Community 42
- Community 43
- Community 44
- Community 45
- Community 46
- Community 47
- Community 48
- Community 49
- Community 50
- Community 51
- Community 52
- Community 53
- Community 54
- Community 55
- Community 56
- Community 57
- Community 58
- Community 59
- Community 60
- Community 61
- Community 62

## God Nodes (most connected - your core abstractions)
1. `Punishment` - 75 edges
2. `AZBansCommand` - 69 edges
3. `Database` - 69 edges
4. `PunishmentService` - 42 edges
5. `permissions` - 26 edges
6. `ScreenRenderer` - 25 edges
7. `PunishmentType` - 23 edges
8. `LangManager` - 22 edges
9. `PluginConfig` - 20 edges
10. `PunishIssueEvent` - 20 edges

## Surprising Connections (you probably didn't know these)
- `AZBansPlugin` --references--> `PluginConfig`  [EXTRACTED]
  src/main/java/me/eren/azbans/AZBansPlugin.java → src/main/java/me/eren/azbans/config/PluginConfig.java
- `AZBansPlugin` --references--> `LangManager`  [EXTRACTED]
  src/main/java/me/eren/azbans/AZBansPlugin.java → src/main/java/me/eren/azbans/lang/LangManager.java
- `AZBansPlugin` --references--> `FreezeManager`  [EXTRACTED]
  src/main/java/me/eren/azbans/AZBansPlugin.java → src/main/java/me/eren/azbans/service/FreezeManager.java
- `AZBansPlugin` --references--> `PunishmentService`  [EXTRACTED]
  src/main/java/me/eren/azbans/AZBansPlugin.java → src/main/java/me/eren/azbans/service/PunishmentService.java
- `AZBansPlugin` --references--> `SyncService`  [EXTRACTED]
  src/main/java/me/eren/azbans/AZBansPlugin.java → src/main/java/me/eren/azbans/service/SyncService.java

## Import Cycles
- None detected.

## Communities (65 total, 8 thin omitted)

### Community 0 - "Community 0"
Cohesion: 0.05
Nodes (16): AZBansApi, AZBansApiImpl, PunishIssueEvent, PunishLiftEvent, LoginListener, Punishment, PunishmentStatus, ACTIVE (+8 more)

### Community 1 - "Community 1"
Cohesion: 0.06
Nodes (7): CommandFlags, Flags, IpUtil, TemplateManagerTest, CommandFlagsTest, DurationParserTest, IpUtilTest

### Community 2 - "Community 2"
Cohesion: 0.14
Nodes (3): AZBansCommand, KnownPlayer, PlayerKnowledgeService

### Community 3 - "Community 3"
Cohesion: 0.06
Nodes (5): MetricsReporter, SchemaMigrator, IdGenerator, ServerIdentity, SchemaMigratorTest

### Community 4 - "Community 4"
Cohesion: 0.06
Nodes (8): LangManager, ScreenRenderer, LoadResult, Templates, WebhookService, TimeFormatter, RemainingSettings, TimeFormatterTest

### Community 5 - "Community 5"
Cohesion: 0.08
Nodes (7): Database, AltsRow, NoteRow, StaffStats, SyncChange, WarnRow, StaffStatsTest

### Community 6 - "Community 6"
Cohesion: 0.05
Nodes (39): cannot-punish-self, freeze-off, freeze-on, frozen-target, invalid-duration, ipexempt-added, ipexempt-removed, kicked (+31 more)

### Community 8 - "Community 8"
Cohesion: 0.09
Nodes (26): duration, reason, type, duration, reason, type, action, duration (+18 more)

### Community 10 - "Community 10"
Cohesion: 0.15
Nodes (10): ab_chrome(), config_img(), console_block(), draw_banner(), features_img(), gui_img(), hero(), install_img() (+2 more)

### Community 11 - "Community 11"
Cohesion: 0.22
Nodes (8): TemplateManager, Action, PERMBAN, TEMPBAN, TEMPMUTE, WARN, EscalationStep, Template

### Community 12 - "Community 12"
Cohesion: 0.12
Nodes (15): broadcast, enabled, config-version, ip-bans, allow-private-ips, ipv6-prefix-length, metrics, enabled (+7 more)

### Community 14 - "Community 14"
Cohesion: 0.20
Nodes (3): PluginConfig, Builder, MuteListener

### Community 17 - "Community 17"
Cohesion: 0.17
Nodes (12): screens, appeal-link, date-format, permanent-text, remaining-drop-zero, remaining-seconds-under-minute-only, remaining-separator, remaining-units (+4 more)

### Community 18 - "Community 18"
Cohesion: 0.18
Nodes (11): check, ban, ban-expires, header, join-attempts, mute, mute-expires, no-ban (+3 more)

### Community 19 - "Community 19"
Cohesion: 0.22
Nodes (9): database, host, password, pool-size, port, username, storage, mysql (+1 more)

### Community 20 - "Community 20"
Cohesion: 0.22
Nodes (9): notify, kick, permban, rejoin-attempt, tempban, tempmute, unban, unmute (+1 more)

### Community 21 - "Community 21"
Cohesion: 0.29
Nodes (7): screens, ip-linked, mute-chat, mute-command, mute-join, permban, tempban

### Community 22 - "Community 22"
Cohesion: 0.29
Nodes (6): api-version, author, description, main, name, version

### Community 23 - "Community 23"
Cohesion: 0.29
Nodes (7): default, description, default, description, permissions, azbans.alts, azbans.check

### Community 24 - "Community 24"
Cohesion: 0.33
Nodes (6): warn-escalation, enabled, mute-duration, mute-reason, threshold, window-days

### Community 25 - "Community 25"
Cohesion: 0.33
Nodes (6): broadcast, permban, tempban, tempmute, unban, unmute

### Community 26 - "Community 26"
Cohesion: 0.33
Nodes (6): history, empty, entry, entry-dates, header, lifted-by

### Community 27 - "Community 27"
Cohesion: 0.33
Nodes (6): templates, empty, entry, header, not-found, reloaded

### Community 28 - "Community 28"
Cohesion: 0.40
Nodes (5): network, server-name, sync, enabled, interval-seconds

### Community 30 - "Community 30"
Cohesion: 0.50
Nodes (4): discord, enabled, message, url

### Community 31 - "Community 31"
Cohesion: 0.50
Nodes (4): alts, empty, entry, header

### Community 32 - "Community 32"
Cohesion: 0.50
Nodes (4): banlist, empty, entry, header

### Community 33 - "Community 33"
Cohesion: 0.50
Nodes (4): ipexempt-list, empty, entry, header

### Community 34 - "Community 34"
Cohesion: 0.50
Nodes (4): mutelist, empty, entry, header

### Community 35 - "Community 35"
Cohesion: 0.50
Nodes (4): staffhistory, empty, entry, header

### Community 36 - "Community 36"
Cohesion: 0.50
Nodes (4): staffstats, empty, header, row

### Community 37 - "Community 37"
Cohesion: 0.67
Nodes (3): alerts, rate-limit-seconds, rejoin-attempt

### Community 38 - "Community 38"
Cohesion: 0.67
Nodes (3): durations, max, min

### Community 39 - "Community 39"
Cohesion: 0.67
Nodes (3): limits, page-size, reason-max-length

### Community 40 - "Community 40"
Cohesion: 0.67
Nodes (3): default, description, azbans.ban

### Community 41 - "Community 41"
Cohesion: 0.67
Nodes (3): default, description, azbans.banlist

### Community 42 - "Community 42"
Cohesion: 0.67
Nodes (3): default, description, azbans.exempt

### Community 43 - "Community 43"
Cohesion: 0.67
Nodes (3): default, description, azbans.exempt.ip

### Community 44 - "Community 44"
Cohesion: 0.67
Nodes (3): default, description, azbans.exempt.tp

### Community 45 - "Community 45"
Cohesion: 0.67
Nodes (3): default, description, azbans.freeze

### Community 46 - "Community 46"
Cohesion: 0.67
Nodes (3): default, description, azbans.history

### Community 47 - "Community 47"
Cohesion: 0.67
Nodes (3): default, description, azbans.ipexempt

### Community 48 - "Community 48"
Cohesion: 0.67
Nodes (3): default, description, azbans.kick

### Community 49 - "Community 49"
Cohesion: 0.67
Nodes (3): default, description, azbans.mute

### Community 50 - "Community 50"
Cohesion: 0.67
Nodes (3): default, description, azbans.note

### Community 51 - "Community 51"
Cohesion: 0.67
Nodes (3): default, description, azbans.notify

### Community 52 - "Community 52"
Cohesion: 0.67
Nodes (3): default, description, azbans.preview

### Community 53 - "Community 53"
Cohesion: 0.67
Nodes (3): default, description, azbans.reload

### Community 54 - "Community 54"
Cohesion: 0.67
Nodes (3): default, description, azbans.staffhistory

### Community 55 - "Community 55"
Cohesion: 0.67
Nodes (3): default, description, azbans.staffstats

### Community 56 - "Community 56"
Cohesion: 0.67
Nodes (3): default, description, azbans.templates

### Community 57 - "Community 57"
Cohesion: 0.67
Nodes (3): default, description, azbans.tp

### Community 58 - "Community 58"
Cohesion: 0.67
Nodes (3): default, description, azbans.unban

### Community 59 - "Community 59"
Cohesion: 0.67
Nodes (3): default, description, azbans.unmute

### Community 60 - "Community 60"
Cohesion: 0.67
Nodes (3): default, description, azbans.use

### Community 61 - "Community 61"
Cohesion: 0.67
Nodes (3): default, description, azbans.view.ip

### Community 62 - "Community 62"
Cohesion: 0.67
Nodes (3): default, description, azbans.warn

## Knowledge Gaps
- **11 isolated node(s):** `ACTIVE`, `EXPIRED`, `LIFTED`, `TEMPBAN`, `PERMBAN` (+6 more)
  These have ≤1 connection - possible missing edges. (Counts symbols only; 295 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **8 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Punishment` connect `Community 0` to `Community 1`, `Community 2`, `Community 3`, `Community 4`, `Community 5`, `Community 7`, `Community 13`, `Community 16`?**
  _High betweenness centrality (0.064) - this node is a cross-community bridge._
- **What connects `ACTIVE`, `EXPIRED`, `LIFTED` to the rest of the system?**
  _11 weakly-connected nodes found - possible missing edges._
- **Should `Community 0` be split into smaller, more focused modules?**
  _Cohesion score 0.052503052503052504 - nodes in this community are weakly interconnected._
- **Why does `Database` connect `Community 5` to `Community 0`, `Community 2`, `Community 3`, `Community 4`, `Community 7`, `Community 13`, `Community 15`, `Community 16`?**
  _High betweenness centrality (0.053) - this node is a cross-community bridge._
- **Should `Community 1` be split into smaller, more focused modules?**
  _Cohesion score 0.0639269406392694 - nodes in this community are weakly interconnected._
- **Why does `AZBansCommand` connect `Community 2` to `Community 0`, `Community 4`, `Community 5`, `Community 7`, `Community 9`, `Community 13`, `Community 14`, `Community 15`, `Community 16`?**
  _High betweenness centrality (0.044) - this node is a cross-community bridge._
- **Should `Community 2` be split into smaller, more focused modules?**
  _Cohesion score 0.14091308165057068 - nodes in this community are weakly interconnected._