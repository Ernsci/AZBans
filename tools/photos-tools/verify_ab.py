#!/usr/bin/env python3
"""Honesty + layout audit for the IZBans 5-photo set.

Every rendered string must map to a real source file. Fails loudly otherwise.
"""
import re
import sys
from pathlib import Path
from PIL import Image

ROOT = Path("/home/eren/Desktop/work/Minecraft-Plugins/IZBans")
OUT = Path("/tmp/opencode/izbans-photos/out")

readme = (ROOT / "README.md").read_text()
intro = (ROOT / "INTRODUCTION.md").read_text()
cfg = (ROOT / "src/main/resources/config.yml").read_text()
lang = (ROOT / "src/main/resources/lang/en.yml").read_text()
tmpl = (ROOT / "src/main/resources/templates.yml").read_text()
banner = (ROOT / "src/main/java/me/eren/izbans/util/BannerArt.java").read_text()
plugin_src = (ROOT / "src/main/java/me/eren/izbans/IZBansPlugin.java").read_text()
gradle = (ROOT / "build.gradle.kts").read_text()

fails = []


def check(label, cond):
    print(("PASS " if cond else "FAIL ") + label)
    if not cond:
        fails.append(label)


# ---- version agreement (jar, paper-plugin.yml, banner, photos) ----
check("gradle version 1.1.0", 'version = "1.1.0"' in gradle)
check("banner credit format in BannerArt.java", "By: ItsAzStudio - V " in banner)

# ---- gui.jpg: lang strings, reverse-substituted back to placeholders ----
lang_stripped = re.sub(r"</?(?:dark_gray|red|green|gold|gray|yellow|aqua|bold|italic)>", "", lang)
checks = {
    "[Staff] Console tempmuted Steve for 30m: spam":
        "<staff> tempmuted <player> for <duration>: <reason>",
    "Steve has been muted for spam":
        "<player> has been muted for <reason>",
    "Steve reached 3 warnings. They have been muted for 1h.":
        "<player> reached <count> warnings. They have been muted for <duration>.",
    "Froze Steve.": "Froze <player>.",
    "You are frozen and cannot move or interact.": "You are frozen and cannot move or interact.",
    "Lifted the mute from Steve. Reason: behavior corrected.":
        "Lifted the mute from <player>. Reason: <reason>",
    "--- Steve ---": "--- <player> ---",
    "Mute (XSYJPE) by Console on 20 Nov 2026, 08:00.": "Mute (<id>) by <staff> on <issued>.",
    "Warnings: 3": "Warnings: <count>",
    "No active ban.": "No active ban.",
}
for rendered, pattern in checks.items():
    check(f"lang format {pattern!r}", pattern in lang_stripped)

# ---- install.jpg: README steps + real boot lines ----
check("README install step 1", "Put `IZBans.jar` in `plugins/`." in readme)
readme_flat = re.sub(r"\s+", " ", readme)
check("README install step 2",
      "Start the server once. Put your license key in `config.yml` (`license-key`), restart, and edit `config.yml` / `lang/en.yml` at will." in readme_flat)
check("README requires line", "Requires Paper 26.3 and Java 25." in readme)
check("README support line", "Join the support Discord in game with `/izbans support`." in readme)
check("boot: sync disabled line",
      "Network sync disabled (storage is sqlite or network.sync.enabled=off). Single-server mode." in plugin_src)
check("boot: enabled line fragments",
      '"IZBans enabled ("' in plugin_src and '" active bans, "' in plugin_src and '" active mutes)."' in plugin_src)

# ---- config.jpg: every key + default exists in shipped config.yml ----
keys = {
    "license-key": '""', "type": "sqlite", "server-name": '""',
    "enabled": None, "interval-seconds": "5", "min": "10s", "max": "365d",
    "reason-max-length": "200", "page-size": "5", "allow-private-ips": "false",
    "ipv6-prefix-length": "64", "threshold": "3", "window-days": "30",
    "mute-duration": "1h", "rejoin-attempt": "true", "ip-history-days": "90",
}
for k, v in keys.items():
    ok = f"{k}:" in cfg
    if v is not None:
        ok = ok and re.search(rf"{re.escape(k)}:\s*{re.escape(v)}", cfg) is not None
    check(f"config key {k} = {v}", ok)
check("README dotted key durations.min/max", "durations.min" in readme and "durations.max" in readme)
check("README dotted key ip-bans.ipv6-prefix-length", "ip-bans.ipv6-prefix-length" in readme)
check("README dotted key alerts.rejoin-attempt", "alerts.rejoin-attempt" in readme)
check("README screens keys", "screens" in readme and "appeal-link" in readme and "date-format" in readme)
check("README reason-presets + mute.blocked-commands", "reason-presets" in readme and "mute.blocked-commands" in readme)

# ---- features.jpg / hero.jpg claims grounded in README/INTRODUCTION ----
for frag in ["/tempban", "/izbans ipexempt", "/izbans use", "/izbans staffhistory", "/izbans staffstats",
             "warn-escalation", "templates.yml", "MySQL", "IPv6"]:
    check(f"claim fragment {frag!r} in README/INTRODUCTION", frag in readme or frag in intro)
check("templates.yml has escalation ladders", "escalation:" in tmpl)
check("templates.yml template names real", all(n in tmpl for n in ["cheating", "griefing", "spam", "advertising", "warn-once"]))

# ---- layout: nothing collides with footer band, nothing off-canvas ----
import numpy as np
sys.path.insert(0, "/home/eren/.config/opencode/skills/market-ads/assets")
import generate as g
base_arr = np.asarray(g.base()[0].convert("RGB"), dtype=np.int16)
for name in ["hero.jpg", "features.jpg", "gui.jpg", "install.jpg", "config.jpg"]:
    im = np.asarray(Image.open(OUT / name).convert("RGB"), dtype=np.int16)
    w, h = im.shape[1], im.shape[0]
    band = im[940:992]                      # below lowest card edge (932), above footer (996)
    diff = np.abs(band - base_arr[940:992]).mean(axis=2)
    ink_rows = (diff > 12).sum(axis=1)      # per-row ink: text/borders make long runs
    worst = int(ink_rows.max())
    check(f"{name}: no content element in 940-992 band (max row ink={worst} px)", worst <= 60)
    check(f"{name}: size 1920x1080", (w, h) == (1920, 1080))

print()
print("FAILURES:", fails if fails else "none")
sys.exit(1 if fails else 0)
