package me.eren.advancedbans.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class TimeFormatter {

    public record RemainingSettings(List<String> units, String separator, boolean dropZero,
                                    boolean secondsUnderMinuteOnly) {
    }

    private TimeFormatter() {
    }

    public static String formatDate(long epochMillis, String pattern, String zoneId) {
        ZoneId zone;
        try {
            zone = ZoneId.of(zoneId);
        } catch (Exception e) {
            zone = ZoneId.of("UTC");
        }
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).withZone(zone);
        return fmt.format(Instant.ofEpochMilli(epochMillis));
    }

    public static long remainingMillis(Long expires, long now) {
        if (expires == null) {
            return -1;
        }
        return Math.max(0, expires - now);
    }

    public static String formatRemaining(long millis, RemainingSettings settings) {
        if (millis < 0) {
            return "";
        }
        if (millis < 1000) {
            return "0s";
        }
        long totalSeconds = millis / 1000;
        long days = totalSeconds / 86_400;
        long hours = (totalSeconds % 86_400) / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        List<String> units = settings.units();
        StringBuilder sb = new StringBuilder();
        boolean any = false;
        for (String unit : units) {
            long value = switch (unit.toLowerCase(Locale.ROOT)) {
                case "days" -> days;
                case "hours" -> hours;
                case "minutes" -> minutes;
                case "seconds" -> seconds;
                default -> -1;
            };
            if (value < 0) {
                continue;
            }
            if ("seconds".equals(unit.toLowerCase(Locale.ROOT)) && settings.secondsUnderMinuteOnly()) {
                if (days > 0 || hours > 0 || minutes > 0) {
                    continue;
                }
            }
            if (value == 0 && settings.dropZero()) {
                continue;
            }
            if (any) {
                sb.append(settings.separator());
            }
            sb.append(value).append(suffix(unit));
            any = true;
        }
        if (!any) {
            if (secondsUnderMinuteOnly(settings) && totalSeconds < 60) {
                return totalSeconds + "s";
            }
            return "0s";
        }
        return sb.toString();
    }

    private static boolean secondsUnderMinuteOnly(RemainingSettings settings) {
        return settings.secondsUnderMinuteOnly();
    }

    private static String suffix(String unit) {
        return switch (unit.toLowerCase(Locale.ROOT)) {
            case "days" -> "d";
            case "hours" -> "h";
            case "minutes" -> "m";
            case "seconds" -> "s";
            default -> "";
        };
    }
}
