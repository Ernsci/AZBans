package me.eren.advancedbans.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DurationParser {

    private static final Pattern TOKEN = Pattern.compile("(\\d+)\\s*(mo|[smhdwy])");

    private DurationParser() {
    }

    public static final class DurationParseException extends Exception {
        public DurationParseException(String input, String detail) {
            super("Invalid duration '" + input + "': " + detail);
        }
    }

    public static long parseToMillis(String input) throws DurationParseException {
        if (input == null || input.isBlank()) {
            throw new DurationParseException(String.valueOf(input), "empty duration");
        }
        String raw = input.trim().toLowerCase().replaceAll("\\s+", "");
        if (raw.startsWith("-")) {
            throw new DurationParseException(input, "negative durations are not allowed");
        }
        Matcher m = TOKEN.matcher(raw);
        long total = 0;
        int matchedEnd = 0;
        boolean found = false;
        while (m.find()) {
            if (m.start() != matchedEnd) {
                throw new DurationParseException(input, "unexpected characters near '" + raw.substring(matchedEnd) + "'");
            }
            long amount;
            try {
                amount = Long.parseLong(m.group(1));
            } catch (NumberFormatException e) {
                throw new DurationParseException(input, "number too large in '" + m.group(0) + "'");
            }
            long mult = switch (m.group(2)) {
                case "s" -> 1000L;
                case "m" -> 60_000L;
                case "h" -> 3_600_000L;
                case "d" -> 86_400_000L;
                case "w" -> 604_800_000L;
                case "mo" -> 2_592_000_000L;
                case "y" -> 31_536_000_000L;
                default -> throw new DurationParseException(input, "unknown unit '" + m.group(2) + "'");
            };
            try {
                total = Math.addExact(total, Math.multiplyExact(amount, mult));
            } catch (ArithmeticException e) {
                throw new DurationParseException(input, "duration is too large");
            }
            matchedEnd = m.end();
            found = true;
        }
        if (!found || matchedEnd != raw.length()) {
            throw new DurationParseException(input, "use units s, m, h, d, w, mo, y (for example 1h, 7d, 1d12h)");
        }
        if (total <= 0) {
            throw new DurationParseException(input, "duration must be greater than zero");
        }
        return total;
    }
}
