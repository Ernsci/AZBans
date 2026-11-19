package me.eren.advancedbans.util;

import java.util.Locale;

/**
 * Leading command flags shared by every punishment command:
 * {@code -ip} (also ban the IP), {@code -s} (silent, staff notified but no broadcast),
 * {@code -server} (scope the punishment to this server only, instead of the whole network).
 */
public final class CommandFlags {

    public record Flags(boolean ip, boolean silent, boolean server, String reason) {
    }

    private CommandFlags() {
    }

    public static Flags parseLeadingFlags(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        boolean ip = false;
        boolean silent = false;
        boolean server = false;
        boolean changed = true;
        while (changed) {
            changed = false;
            if (trimmed.startsWith("-ip ") || trimmed.equals("-ip")) {
                ip = true;
                trimmed = trimmed.length() > 3 ? trimmed.substring(4).trim() : "";
                changed = true;
            } else if (trimmed.startsWith("-s ") || trimmed.equals("-s")) {
                silent = true;
                trimmed = trimmed.length() > 2 ? trimmed.substring(3).trim() : "";
                changed = true;
            } else if (trimmed.startsWith("-server ") || trimmed.equals("-server")) {
                server = true;
                trimmed = trimmed.length() > 7 ? trimmed.substring(8).trim() : "";
                changed = true;
            }
        }
        return new Flags(ip, silent, server, trimmed);
    }

    /** Punishment scope for a flag set. */
    public static String scopeOf(Flags flags) {
        return flags.server() ? "server" : "network";
    }
}
