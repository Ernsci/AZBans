#!/usr/bin/env python3
"""IZBans v1.1.0 — 5-photo marketplace set (hero/features/gui/install/config).

Style duplicated from the market-ads skill generator
(~/.config/opencode/skills/market-ads/assets/generate.py). Every string is
taken verbatim from the shipped product:
  - README.md            install steps, config option names
  - config.yml           real keys + shipped defaults
  - lang/en.yml          real message formats, placeholders filled
  - BannerArt.java       the real startup banner, redrawn glyph by glyph
  - build.gradle.kts     version = 1.1.0 (jar / paper-plugin.yml / banner agree)
"""
import sys
from pathlib import Path

sys.path.insert(0, "/home/eren/.config/opencode/skills/market-ads/assets")
import generate as g  # base(), footer(), centered(), F(), theme constants

from PIL import Image, ImageDraw, ImageFont

W, H = g.W, g.H
ACCENT, TEXT, MUTED, SURF, LINE = g.ACCENT, g.TEXT, g.MUTED, g.SURF, g.LINE
GREEN, RED, GOLD = g.GREEN, g.RED, g.GOLD
GROTESK, INTER = g.GROTESK, g.INTER
F = g.F

PLUGIN = "IZBans"
VERSION = "1.1.0"                      # build.gradle.kts, paper-plugin.yml, banner
PLATFORM = "Paper 26.3"                # README / INTRODUCTION requirement
TAGLINE = "Punishment management for Paper."   # README, first sentence

# BannerArt.java FONT, transcribed verbatim (rows of 1/0, 3 wide x 5 tall).
BANNER_FONT = {
    "A": ["111", "101", "111", "101", "101"],
    "D": ["110", "101", "101", "101", "110"],
    "V": ["101", "101", "101", "111", "010"],
    "N": ["101", "111", "111", "101", "101"],
    "C": ["011", "100", "100", "100", "011"],
    "E": ["111", "100", "110", "100", "111"],
    "B": ["110", "101", "110", "101", "110"],
    "S": ["011", "100", "010", "001", "110"],
}


def ab_chrome(d):
    """AZSTUDIO + A mark, real version + platform badges (skill chrome, fixed)."""
    d.rectangle([64, 64, 112, 112], fill=ACCENT + (255,))
    d.text((82, 70), "A", font=F(GROTESK, 34), fill=(13, 13, 15, 255))
    d.text((132, 72), "AZSTUDIO", font=F(GROTESK, 30), fill=TEXT + (255,))
    d.text((132, 108), "PLUGIN SUITE", font=F(INTER, 20), fill=MUTED + (255,))
    for i, (label, val) in enumerate([("VERSION", VERSION), ("PLATFORM", PLATFORM)]):
        x = W - 180 - i * 170
        d.rounded_rectangle([x, 64, x + 150, 118], radius=8,
                            outline=LINE + (255,), width=2)
        d.text((x + 16, 68), label, font=F(INTER, 15), fill=MUTED + (255,))
        d.text((x + 16, 86), val, font=F(INTER, 20), fill=TEXT + (255,))


def wrap(d, text, font, max_w):
    words, lines, cur = text.split(), [], ""
    for w_ in words:
        t = (cur + " " + w_).strip()
        if d.textbbox((0, 0), t, font=font)[2] <= max_w:
            cur = t
        else:
            lines.append(cur)
            cur = w_
    if cur:
        lines.append(cur)
    return lines


def hero(out):
    img, d = g.base()
    ab_chrome(d)
    y = 340
    g.centered(d, y, PLUGIN.upper(), F(GROTESK, 118), fill=TEXT + (255,))
    y += 150
    g.centered(d, y, TAGLINE, F(INTER, 34), fill=MUTED + (255,))
    d.line([(W // 2 - 60, y + 78), (W // 2 + 60, y + 78)], fill=ACCENT + (255,), width=6)
    chip_y = 640
    f = F(INTER, 24)
    features = ["Tempbans with IP bans", "Warn escalation", "MySQL network sync"]
    total = sum(d.textbbox((0, 0), t, font=f)[2] for t in features)
    gap = 26
    x = (W - (total + gap * (len(features) - 1))) // 2
    for t in features:
        w_ = d.textbbox((0, 0), t, font=f)[2]
        d.rounded_rectangle([x, chip_y, x + w_ + 44, chip_y + 60], radius=30,
                            outline=(60, 60, 68, 255), width=2)
        d.ellipse([x + 22, chip_y + 26, x + 30, chip_y + 34], fill=ACCENT + (255,))
        d.text((x + 44, chip_y + 14), t, font=f, fill=TEXT + (255,))
        x += w_ + 44 + gap
    g.footer(d)
    img.convert("RGB").save(out / "hero.jpg", quality=92)
    print("wrote", out / "hero.jpg")


def features_img(out):
    img, d = g.base()
    ab_chrome(d)
    d.text((64, 152), PLUGIN.upper(), font=F(GROTESK, 58), fill=TEXT + (255,))
    g.centered(d, 240, "Tempbans to staff stats, one command root.",
               F(GROTESK, 44), fill=MUTED + (255,))
    cards = [
        ("IP bans by default",
         "/tempban bans the account and its IP. IPv6 matches the /64 prefix; "
         "/izbans ipexempt protects shared networks."),
        ("Warns that escalate",
         "warn-escalation mutes at the threshold you set — shipped default is "
         "3 warns in 30 days, then a 1h mute."),
        ("Templates repeat the decision",
         "/izbans use <template> <user> applies a named preset from templates.yml, "
         "warn ladders included."),
        ("Staff history and stats",
         "/izbans staffhistory <staff> [page] and /izbans staffstats <staff> [days] — "
         "30-day default."),
    ]
    cw, ch2, gap = 880, 260, 32
    x0 = (W - (2 * cw + gap)) // 2
    y0 = 380
    for i, (title, desc) in enumerate(cards):
        cx, cy = x0 + (i % 2) * (cw + gap), y0 + (i // 2) * (ch2 + gap)
        d.rounded_rectangle([cx, cy, cx + cw, cy + ch2], radius=18,
                            fill=SURF + (255,), outline=LINE + (255,), width=2)
        d.rectangle([cx + 40, cy + 48, cx + 80, cy + 52], fill=ACCENT + (255,))
        d.text((cx + 40, cy + 68), title, font=F(GROTESK, 34), fill=TEXT + (255,))
        ty = cy + 126
        for ln in wrap(d, desc, F(INTER, 23), cw - 80):
            d.text((cx + 40, ty), ln, font=F(INTER, 23), fill=MUTED + (255,))
            ty += 34
    g.footer(d)
    img.convert("RGB").save(out / "features.jpg", quality=92)
    print("wrote", out / "features.jpg")


def console_block(d, x, y, w, title, lines, line_h=34, font=None):
    """Dark console panel; lines = [(text, color), ...]. Returns bottom y."""
    font = font or F(INTER, 20)
    h = 58 + len(lines) * line_h + 18
    d.rounded_rectangle([x, y, x + w, y + h], radius=14,
                        fill=(10, 10, 12, 255), outline=LINE + (255,), width=2)
    d.text((x + 22, y + 16), title, font=F(GROTESK, 22), fill=ACCENT + (255,))
    ty = y + 58
    for text, color in lines:
        d.text((x + 22, ty), text, font=font, fill=color + (255,))
        ty += line_h
    return y + h


def draw_banner(d, x, y, cell=9, vgap=4, hgap=9, color=GOLD):
    """Redraw BannerArt.render('AZBANS') glyph by glyph."""
    for ch in "AZBANS":
        glyph = BANNER_FONT[ch]
        for r, row in enumerate(glyph):
            for c, bit in enumerate(row):
                if bit == "1":
                    d.rectangle([x + c * (cell + 2), y + r * (cell + vgap),
                                 x + c * (cell + 2) + cell, y + r * (cell + vgap) + cell],
                                fill=color + (255,))
        x += 3 * cell + 2 * 2 + hgap
    return x


def gui_img(out):
    img, d = g.base()
    ab_chrome(d)
    g.centered(d, 150, "What players and staff see.", F(GROTESK, 44), fill=TEXT + (255,))
    # Chat lines: verbatim lang/en.yml formats, placeholders filled honestly.
    chat1 = [
        ("", "[Staff] Console tempmuted Steve for 30m: spam", TEXT),      # notify.tempmute
        ("", "Steve has been muted for spam", GOLD),                      # broadcast.tempmute
        ("", "Steve reached 3 warnings. They have been muted for 1h.", GOLD),  # warn-escalation
        ("", "Froze Steve.", GREEN),                                      # freeze-on
        ("", "You are frozen and cannot move or interact.", RED),         # frozen-target
        ("", "Lifted the mute from Steve. Reason: behavior corrected.", GREEN),  # unmuted
    ]
    y = 230
    h = 58 + len(chat1) * 44 + 18
    d.rounded_rectangle([460, y, 460 + 1000, y + h], radius=14,
                        fill=SURF + (255,), outline=LINE + (255,), width=2)
    d.text((482, y + 16), "in-game chat — mock", font=F(GROTESK, 24), fill=ACCENT + (255,))
    ty = y + 58
    for who, text, color in chat1:
        d.text((482, ty), text, font=F(INTER, 23), fill=color + (255,))
        ty += 44
    # /check output: verbatim check.* formats.
    y2 = y + h + 30
    check = [
        ("--- Steve ---", GOLD),                                        # check.header
        ("Mute (XSYJPE) by Console on 20 Nov 2026, 08:00.", MUTED),     # check.mute
        ("Warnings: 3", MUTED),                                         # check.warns
        ("No active ban.", MUTED),                                      # check.no-ban
    ]
    console_block(d, 460, y2, 1000, "/check Steve", check)
    d.text((460, y2 + 58 + len(check) * 34 + 18 + 14),
           "Mockup for this listing. Formats are the shipped lang/en.yml strings.",
           font=F(INTER, 18), fill=MUTED + (255,))
    g.footer(d)
    img.convert("RGB").save(out / "gui.jpg", quality=92)
    print("wrote", out / "gui.jpg")


def install_img(out):
    img, d = g.base()
    ab_chrome(d)
    d.text((64, 152), PLUGIN.upper(), font=F(GROTESK, 58), fill=TEXT + (255,))
    g.centered(d, 240, "Drop the jar in, paste the key, restart.",
               F(GROTESK, 44), fill=MUTED + (255,))
    # Steps verbatim from README.md ## Install.
    steps = [
        ("1", "Put IZBans.jar in plugins/."),
        ("2", "Start the server once. Put your license key in config.yml "
              "(license-key), restart, and edit config.yml / lang/en.yml at will."),
    ]
    y = 360
    f_num, f_txt = F(GROTESK, 40), F(INTER, 26)
    for n, txt in steps:
        d.text((64, y), n, font=f_num, fill=ACCENT + (255,))
        ty = y + 6
        for ln in wrap(d, txt, f_txt, 780):
            d.text((140, ty), ln, font=f_txt, fill=TEXT + (255,))
            ty += 38
        y = ty + 34
    d.text((64, y + 6), "Requires Paper 26.3 and Java 25.", font=F(INTER, 24),
           fill=MUTED + (255,))
    d.text((64, y + 48), "Join the support Discord in game with /izbans support.",
           font=F(INTER, 24), fill=MUTED + (255,))
    # Console: the real BannerArt output, redrawn glyph by glyph.
    lines = [
        ("By: ItsAzStudio - V 1.1.0", TEXT),                                # BannerArt credit
        ("Network sync disabled (storage is sqlite or network.sync.enabled=off). "
         "Single-server mode.", MUTED),                                  # IZBansPlugin:117
        ("IZBans enabled (0 active bans, 0 active mutes).", GREEN),  # :141
    ]
    bx, by, bw = 920, 330, 936
    bh = 58 + 70 + 18 + len(lines) * 34 + 18
    d.rounded_rectangle([bx, by, bx + bw, by + bh], radius=14,
                        fill=(10, 10, 12, 255), outline=LINE + (255,), width=2)
    d.text((bx + 22, by + 16), "console — first boot", font=F(GROTESK, 22),
           fill=ACCENT + (255,))
    draw_banner(d, bx + 24, by + 64, cell=10, vgap=4, hgap=10)
    ty = by + 58 + 70 + 6
    for text, color in lines:
        d.text((bx + 22, ty), text, font=F(INTER, 19), fill=color + (255,))
        ty += 34
    g.footer(d)
    img.convert("RGB").save(out / "install.jpg", quality=92)
    print("wrote", out / "install.jpg")


def config_img(out):
    img, d = g.base()
    ab_chrome(d)
    d.text((64, 152), PLUGIN.upper(), font=F(GROTESK, 58), fill=TEXT + (255,))
    g.centered(d, 240, "config.yml — real keys, shipped defaults.",
               F(GROTESK, 44), fill=MUTED + (255,))
    left = [
        ("license-key", '""'),
        ("storage.type", "sqlite | mysql"),
        ("network.server-name", '""'),
        ("network.sync.enabled", "auto"),
        ("network.sync.interval-seconds", "5"),
        ("durations.min / max", "10s / 365d"),
        ("limits.reason-max-length", "200"),
        ("limits.page-size", "5"),
        ("ip-bans.allow-private-ips", "false"),
    ]
    right = [
        ("ip-bans.ipv6-prefix-length", "64"),
        ("warn-escalation.threshold", "3"),
        ("warn-escalation.window-days", "30"),
        ("warn-escalation.mute-duration", "1h"),
        ("broadcast.enabled", "true"),
        ("alerts.rejoin-attempt", "true"),
        ("retention.ip-history-days", "90"),
        ("discord.enabled", "false"),
        ("metrics.enabled", "true"),
    ]
    f_k, f_v = F(INTER, 23), F(INTER, 23)

    def col(x, rows):
        y = 360
        for k, v in rows:
            d.text((x, y), k, font=f_k, fill=TEXT + (255,))
            kw = d.textbbox((0, 0), k, font=f_k)[2]
            d.text((x + kw + 18, y), v, font=f_v, fill=GOLD + (255,))
            y += 46
        return y

    y_end = max(col(120, left), col(1020, right))
    d.text((120, y_end + 20),
           "Also shipped: mute.blocked-commands, screens.* (server-name, appeal-link, "
           "date-format), reason-presets, support.discord-invite.",
           font=F(INTER, 20), fill=MUTED + (255,))
    d.text((120, y_end + 52),
           "lang/en.yml holds every player-facing string. Excerpt of the shipped defaults.",
           font=F(INTER, 20), fill=MUTED + (255,))
    g.footer(d)
    img.convert("RGB").save(out / "config.jpg", quality=92)
    print("wrote", out / "config.jpg")


def main():
    out = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    out.mkdir(parents=True, exist_ok=True)
    hero(out)
    features_img(out)
    gui_img(out)
    install_img(out)
    config_img(out)


if __name__ == "__main__":
    main()
