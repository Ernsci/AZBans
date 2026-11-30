# AGENTS.md — AZBans

Extends `/home/eren/Documents/work/Minecraft-Plugins/AGENTS.md` and the root
`/home/eren/.config/opencode/AGENTS.md`. Source of truth: `/home/ern/prompt`.

## SCOPE

Flagship punishment plugin for Paper. Tempbans + permbans with IP bans, tempmutes, warns, notes,
freeze, teleport.

## MANDATES

- Stack: Paper/Spigot API 26.3 compile target, Java 21 bytecode (`release 21`), Gradle 9.9.0 wrapper; version catalog `gradle/libs.versions.toml`; shaded deps relocated under `libs.*`; run-paper for local testing.
- Compatibility: Paper and Folia 1.21.x–latest supported; Spigot 1.21.x best-effort (legacy `plugin.yml` + Bukkit command bridge included, but Adventure/MiniMessage UI is Paper-native).
- **Free plugin (Eren, 2026-11-29)**: no license client, no `license-key`, no license gate. Do not add license checks.
- Obfuscation: ProGuard after `shadowJar`; ship from `build/libs-obf/`.
- Docs + versioning: ships `README.md` + `INTRODUCTION.md` + `INTRODUCTION.bbcode`. New plugins
  start at `1.0.0`; every update bumps the patch by 1 — jar, `plugin.yml`, banner, and listing must
  agree.
- Marketplace photos: full 5-photo set in `Documents/work/Minecraft-Plugins/photos/AZBans/pictures/`
  (`hero,features,gui,install,config`). Honest mock content only.

## NEXT STEP

None within this project — escalate to category-level when scope grows.
