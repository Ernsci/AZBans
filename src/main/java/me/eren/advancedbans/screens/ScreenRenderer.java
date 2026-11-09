package me.eren.advancedbans.screens;

import me.eren.advancedbans.config.PluginConfig;
import me.eren.advancedbans.lang.LangManager;
import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.util.TimeFormatter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.List;
import java.util.logging.Logger;

public final class ScreenRenderer {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final LangManager lang;
    private final PluginConfig config;
    private final Logger log;

    private boolean loggedTempbanFallback;
    private boolean loggedPermbanFallback;
    private boolean loggedIpLinkedFallback;
    private boolean loggedMuteChatFallback;
    private boolean loggedMuteCommandFallback;

    public ScreenRenderer(LangManager lang, PluginConfig config, Logger log) {
        this.lang = lang;
        this.config = config;
        this.log = log;
    }

    public Component kickComponent(String screenKey, Punishment punishment, String playerName, boolean ipLinked) {
        long now = System.currentTimeMillis();
        String reason = punishment.reason();
        String id = punishment.id();
        String staff = staffDisplay(punishment);
        String issued = TimeFormatter.formatDate(punishment.created(), config.dateFormat, config.timezone);
        String expires;
        String remaining;
        if (punishment.expires() == null) {
            expires = config.permanentText;
            remaining = config.permanentText;
        } else {
            expires = TimeFormatter.formatDate(punishment.expires(), config.dateFormat, config.timezone);
            remaining = TimeFormatter.formatRemaining(Math.max(0, punishment.expires() - now), config.remainingSettings);
        }
        String type = punishment.type().name().toLowerCase();
        List<String> lines = screenLines(screenKey);
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                joined.append("\n");
            }
            joined.append(lines.get(i));
        }
        try {
            return MM.deserialize(joined.toString(),
                    Placeholder.unparsed("player", playerName),
                    Placeholder.unparsed("reason", reason),
                    Placeholder.unparsed("id", id),
                    Placeholder.unparsed("type", type),
                    Placeholder.unparsed("staff", staff),
                    Placeholder.unparsed("issued", issued),
                    Placeholder.unparsed("expires", expires),
                    Placeholder.unparsed("remaining", remaining),
                    Placeholder.unparsed("server", config.serverName),
                    Placeholder.unparsed("appeal", config.appealLink));
        } catch (Exception e) {
            log.warning("Invalid MiniMessage in screens." + screenKey + ": " + e.getMessage());
            return MM.deserialize("<red>You are banned. Reason: " + escape(reason) + "</red>");
        }
    }

    public Component sampleComponent(String screenKey) {
        long now = System.currentTimeMillis();
        long expires = now + (2L * 86_400_000L) + (3L * 3_600_000L);
        String issued = TimeFormatter.formatDate(now, config.dateFormat, config.timezone);
        String expiresStr;
        String remaining;
        if (screenKey.equals("permban")) {
            expiresStr = config.permanentText;
            remaining = config.permanentText;
        } else {
            expiresStr = TimeFormatter.formatDate(expires, config.dateFormat, config.timezone);
            remaining = TimeFormatter.formatRemaining(expires - now, config.remainingSettings);
        }
        List<String> lines = screenLines(screenKey);
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                joined.append("\n");
            }
            joined.append(lines.get(i));
        }
        try {
            return MM.deserialize(joined.toString(),
                    Placeholder.unparsed("player", "ExamplePlayer"),
                    Placeholder.unparsed("reason", "Example reason"),
                    Placeholder.unparsed("id", "ABC123"),
                    Placeholder.unparsed("type", "tempban"),
                    Placeholder.unparsed("staff", config.showStaff ? "Admin" : config.staffHiddenName),
                    Placeholder.unparsed("issued", issued),
                    Placeholder.unparsed("expires", expiresStr),
                    Placeholder.unparsed("remaining", remaining),
                    Placeholder.unparsed("server", config.serverName),
                    Placeholder.unparsed("appeal", config.appealLink));
        } catch (Exception e) {
            log.warning("Invalid MiniMessage in screens." + screenKey + ": " + e.getMessage());
            return MM.deserialize("<red>Invalid screen configuration for " + screenKey + "</red>");
        }
    }

    private String staffDisplay(Punishment p) {
        if (!config.showStaff) {
            return config.staffHiddenName;
        }
        if (p.staffUuid() == null) {
            return "Console";
        }
        return p.staffName();
    }

    private List<String> screenLines(String screenKey) {
        List<String> lines = lang.getStringList("screens." + screenKey);
        if (lines != null && !lines.isEmpty()) {
            return lines;
        }
        if (!lines.isEmpty()) {
            return lines;
        }
        switch (screenKey) {
            case "tempban", "permban" -> {
                if (!loggedTempbanFallback) {
                    log.warning("Missing or empty screen in lang/en.yml: screens." + screenKey + ", using fallback");
                    loggedTempbanFallback = true;
                }
            }
            case "ip-linked" -> {
                if (!loggedIpLinkedFallback) {
                    log.warning("Missing or empty screen in lang/en.yml: screens.ip-linked, using fallback");
                    loggedIpLinkedFallback = true;
                }
            }
            case "mute-chat" -> {
                if (!loggedMuteChatFallback) {
                    log.warning("Missing or empty screen in lang/en.yml: screens.mute-chat, using fallback");
                    loggedMuteChatFallback = true;
                }
            }
            case "mute-command" -> {
                if (!loggedMuteCommandFallback) {
                    log.warning("Missing or empty screen in lang/en.yml: screens.mute-command, using fallback");
                    loggedMuteCommandFallback = true;
                }
            }
            case "mute-join" -> {
                return List.of();
            }
        }
        return switch (screenKey) {
            case "tempban", "permban" -> List.of(
                    "<red>You are banned.", "<gray>Reason: <white><reason></white></gray>",
                    "<gray>Time left: <white><remaining></white></gray>",
                    "<gray>Ban ID: <white>#<id></white></gray>");
            case "ip-linked" -> List.of(
                    "<red>Connection blocked.", "<gray>Reason on file: <white><reason></white></gray>",
                    "<gray>Case ID: <white>#<id></white></gray>");
            case "mute-chat" -> List.of(
                    "<red>You are muted and cannot chat.</red>",
                    "<gray>Reason: <white><reason></white></gray>",
                    "<gray>Time left: <white><remaining></white></gray>");
            case "mute-command" -> List.of(
                    "<red>You are muted and cannot use this command.</red>",
                    "<gray>Reason: <white><reason></white></gray>",
                    "<gray>Time left: <white><remaining></white></gray>");
            default -> List.of("<gray>Screen not configured: " + screenKey + "</gray>");
        };
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\");
    }
}
