package me.eren.advancedbans.config;

import me.eren.advancedbans.util.DurationParser;
import me.eren.advancedbans.util.TimeFormatter;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

public final class PluginConfig {

    public final long minDurationMillis;
    public final long maxDurationMillis;
    public final int reasonMaxLength;
    public final int pageSize;
    public final boolean allowPrivateIps;
    public final int ipv6PrefixLength;
    public final List<String> muteBlockedCommands;
    public final boolean warnEscalationEnabled;
    public final int warnThreshold;
    public final long warnWindowDays;
    public final long warnMuteDurationMillis;
    public final String warnMuteReason;
    public final boolean broadcastEnabled;
    public final boolean rejoinAlertEnabled;
    public final long rejoinAlertRateLimitSeconds;
    public final long ipHistoryDays;
    public final boolean discordEnabled;
    public final String discordUrl;
    public final String discordMessage;
    public final String serverName;
    public final String appealLink;
    public final String dateFormat;
    public final String timezone;
    public final String permanentText;
    public final boolean showStaff;
    public final String staffHiddenName;
    public final TimeFormatter.RemainingSettings remainingSettings;
    public final List<String> reasonPresets;

    private PluginConfig(Builder b) {
        this.minDurationMillis = b.minDurationMillis;
        this.maxDurationMillis = b.maxDurationMillis;
        this.reasonMaxLength = b.reasonMaxLength;
        this.pageSize = b.pageSize;
        this.allowPrivateIps = b.allowPrivateIps;
        this.ipv6PrefixLength = b.ipv6PrefixLength;
        this.muteBlockedCommands = b.muteBlockedCommands;
        this.warnEscalationEnabled = b.warnEscalationEnabled;
        this.warnThreshold = b.warnThreshold;
        this.warnWindowDays = b.warnWindowDays;
        this.warnMuteDurationMillis = b.warnMuteDurationMillis;
        this.warnMuteReason = b.warnMuteReason;
        this.broadcastEnabled = b.broadcastEnabled;
        this.rejoinAlertEnabled = b.rejoinAlertEnabled;
        this.rejoinAlertRateLimitSeconds = b.rejoinAlertRateLimitSeconds;
        this.ipHistoryDays = b.ipHistoryDays;
        this.discordEnabled = b.discordEnabled;
        this.discordUrl = b.discordUrl;
        this.discordMessage = b.discordMessage;
        this.serverName = b.serverName;
        this.appealLink = b.appealLink;
        this.dateFormat = b.dateFormat;
        this.timezone = b.timezone;
        this.permanentText = b.permanentText;
        this.showStaff = b.showStaff;
        this.staffHiddenName = b.staffHiddenName;
        this.remainingSettings = b.remainingSettings;
        this.reasonPresets = b.reasonPresets;
    }

    private static final class Builder {
        long minDurationMillis = 10_000L;
        long maxDurationMillis = 86_400_000L * 365;
        int reasonMaxLength = 200;
        int pageSize = 5;
        boolean allowPrivateIps;
        int ipv6PrefixLength = 64;
        List<String> muteBlockedCommands = new ArrayList<>();
        boolean warnEscalationEnabled = true;
        int warnThreshold = 3;
        long warnWindowDays = 30;
        long warnMuteDurationMillis = 3_600_000L;
        String warnMuteReason = "Repeated rule violations";
        boolean broadcastEnabled = true;
        boolean rejoinAlertEnabled = true;
        long rejoinAlertRateLimitSeconds = 60;
        long ipHistoryDays = 90;
        boolean discordEnabled;
        String discordUrl = "";
        String discordMessage = "**<player>** was punished by **<staff>**: <type> for <reason>";
        String serverName = "Example Network";
        String appealLink = "https://example.com/appeal";
        String dateFormat = "dd MMM yyyy, HH:mm";
        String timezone = "UTC";
        String permanentText = "permanent";
        boolean showStaff = true;
        String staffHiddenName = "Staff Team";
        TimeFormatter.RemainingSettings remainingSettings = new TimeFormatter.RemainingSettings(
                List.of("days", "hours", "minutes"), " ", true, true);
        List<String> reasonPresets = new ArrayList<>();
    }

    public static PluginConfig load(FileConfiguration cfg, java.util.logging.Logger log) {
        Builder b = new Builder();
        b.minDurationMillis = readDuration(cfg, "durations.min", b.minDurationMillis, log);
        b.maxDurationMillis = readDuration(cfg, "durations.max", b.maxDurationMillis, log);
        b.reasonMaxLength = Math.max(1, cfg.getInt("limits.reason-max-length", 200));
        b.pageSize = Math.max(1, cfg.getInt("limits.page-size", 5));
        b.allowPrivateIps = cfg.getBoolean("ip-bans.allow-private-ips", false);
        b.ipv6PrefixLength = Math.max(0, Math.min(128, cfg.getInt("ip-bans.ipv6-prefix-length", 64)));
        for (String raw : cfg.getStringList("mute.blocked-commands")) {
            b.muteBlockedCommands.add(raw.trim().toLowerCase().replaceFirst("^/", ""));
        }
        b.warnEscalationEnabled = cfg.getBoolean("warn-escalation.enabled", true);
        b.warnThreshold = Math.max(1, cfg.getInt("warn-escalation.threshold", 3));
        b.warnWindowDays = Math.max(1, cfg.getLong("warn-escalation.window-days", 30));
        b.warnMuteDurationMillis = readDuration(cfg, "warn-escalation.mute-duration", b.warnMuteDurationMillis, log);
        b.warnMuteReason = cfg.getString("warn-escalation.mute-reason", b.warnMuteReason);
        b.broadcastEnabled = cfg.getBoolean("broadcast.enabled", true);
        b.rejoinAlertEnabled = cfg.getBoolean("alerts.rejoin-attempt", true);
        b.rejoinAlertRateLimitSeconds = Math.max(0, cfg.getLong("alerts.rate-limit-seconds", 60));
        b.ipHistoryDays = Math.max(1, cfg.getLong("retention.ip-history-days", 90));
        b.discordEnabled = cfg.getBoolean("discord.enabled", false);
        b.discordUrl = cfg.getString("discord.url", "");
        b.discordMessage = cfg.getString("discord.message", b.discordMessage);
        b.serverName = cfg.getString("screens.server-name", b.serverName);
        b.appealLink = cfg.getString("screens.appeal-link", b.appealLink);
        b.dateFormat = cfg.getString("screens.date-format", b.dateFormat);
        b.timezone = cfg.getString("screens.timezone", b.timezone);
        b.permanentText = cfg.getString("screens.permanent-text", b.permanentText);
        b.showStaff = cfg.getBoolean("screens.show-staff", true);
        b.staffHiddenName = cfg.getString("screens.staff-hidden-name", b.staffHiddenName);
        List<String> units = cfg.getStringList("screens.remaining-units");
        if (units.isEmpty()) {
            units = List.of("days", "hours", "minutes", "seconds");
        }
        b.remainingSettings = new TimeFormatter.RemainingSettings(
                List.copyOf(units),
                cfg.getString("screens.remaining-separator", " "),
                cfg.getBoolean("screens.remaining-drop-zero", true),
                cfg.getBoolean("screens.remaining-seconds-under-minute-only", true));
        b.reasonPresets = cfg.getStringList("reason-presets");
        return new PluginConfig(b);
    }

    private static long readDuration(FileConfiguration cfg, String path, long fallback, java.util.logging.Logger log) {
        String raw = cfg.getString(path, null);
        if (raw == null) {
            return fallback;
        }
        try {
            return DurationParser.parseToMillis(raw);
        } catch (DurationParser.DurationParseException e) {
            log.warning("Invalid duration at " + path + ": " + e.getMessage() + " (using default)");
            return fallback;
        }
    }
}
