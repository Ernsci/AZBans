package me.eren.advancedbans.service;

import me.eren.advancedbans.util.DurationParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.logging.Logger;

/**
 * Parses and validates {@code templates.yml}: named punishment presets (reason + duration)
 * and, for warn-type templates, an escalation ladder (N warns within a window escalates to
 * mute/ban). Parsing is deliberately Bukkit-free: the plugin passes a plain map tree coming
 * from the YAML loader, which keeps this class unit-testable.
 */
public final class TemplateManager {

    /** What a template does. WARN issues a warning; the others issue the matching punishment. */
    public enum Action {
        WARN,
        TEMPMUTE,
        TEMPBAN,
        PERMBAN
    }

    public record EscalationStep(int when, Action action, long durationMillis, String reason) {
    }

    public record Template(String name, Action action, Long durationMillis, String reason,
                           boolean withIp, long windowMillis, List<EscalationStep> escalation) {
        public boolean isWarn() {
            return action == Action.WARN;
        }
    }

    public record LoadResult(Map<String, Template> templates, List<String> errors) {
        public Optional<Template> find(String name) {
            if (name == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(templates.get(name.trim().toLowerCase(Locale.ROOT)));
        }
    }

    private TemplateManager() {
    }

    public static LoadResult parse(Object root, Logger log, long minDurationMillis, long maxDurationMillis,
                                   int reasonMaxLength, long defaultWindowDays) {
        Map<String, Template> out = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        if (root == null) {
            return new LoadResult(Map.of(), errors);
        }
        if (!(root instanceof Map<?, ?> rootMap)) {
            errors.add("templates.yml must contain a YAML mapping under 'templates:'");
            return new LoadResult(Map.of(), errors);
        }
        for (Map.Entry<?, ?> entry : rootMap.entrySet()) {
            String name = String.valueOf(entry.getKey()).trim().toLowerCase(Locale.ROOT);
            if (name.isBlank()) {
                errors.add("template with a blank name skipped");
                continue;
            }
            if (!(entry.getValue() instanceof Map<?, ?> raw)) {
                errors.add("template '" + name + "' is not a mapping; skipped");
                continue;
            }
            try {
                Template template = parseTemplate(name, raw, minDurationMillis, maxDurationMillis,
                        reasonMaxLength, defaultWindowDays);
                out.put(name, template);
            } catch (IllegalArgumentException e) {
                errors.add("template '" + name + "' skipped: " + e.getMessage());
                if (log != null) {
                    log.warning("templates.yml: template '" + name + "' skipped: " + e.getMessage());
                }
            }
        }
        return new LoadResult(Collections.unmodifiableMap(new TreeMap<>(out)), errors);
    }

    private static Template parseTemplate(String name, Map<?, ?> raw, long minDurationMillis,
                                          long maxDurationMillis, int reasonMaxLength, long defaultWindowDays) {
        String typeRaw = string(raw.get("type"));
        Action action = switch (typeRaw.toLowerCase(Locale.ROOT)) {
            case "warn" -> Action.WARN;
            case "tempmute" -> Action.TEMPMUTE;
            case "tempban" -> Action.TEMPBAN;
            case "permban" -> Action.PERMBAN;
            default -> throw new IllegalArgumentException("type must be warn, tempmute, tempban or permban (got '" + typeRaw + "')");
        };
        String reason = string(raw.get("reason"));
        if (reason.isBlank()) {
            throw new IllegalArgumentException("reason is required and must not be blank");
        }
        if (reason.length() > reasonMaxLength) {
            throw new IllegalArgumentException("reason exceeds " + reasonMaxLength + " characters");
        }

        Long durationMillis = null;
        if (action == Action.TEMPMUTE || action == Action.TEMPBAN) {
            String durationRaw = string(raw.get("duration"));
            if (durationRaw.isBlank()) {
                throw new IllegalArgumentException("duration is required for type " + typeRaw);
            }
            durationMillis = parseDuration(durationRaw, minDurationMillis, maxDurationMillis);
        }

        boolean withIp = bool(raw.get("with-ip"), false);
        long windowMillis = defaultWindowDays * 86_400_000L;
        Object windowRaw = raw.get("window-days");
        if (windowRaw != null) {
            long windowDays = longNumber(windowRaw, "window-days");
            if (windowDays < 1 || windowDays > 365) {
                throw new IllegalArgumentException("window-days must be between 1 and 365");
            }
            windowMillis = windowDays * 86_400_000L;
        }

        List<EscalationStep> steps = new ArrayList<>();
        Object escalationRaw = raw.get("escalation");
        if (escalationRaw != null) {
            if (action != Action.WARN) {
                throw new IllegalArgumentException("escalation is only supported for warn templates");
            }
            if (!(escalationRaw instanceof List<?> list)) {
                throw new IllegalArgumentException("escalation must be a list of steps");
            }
            int previousWhen = 1;
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> stepRaw)) {
                    throw new IllegalArgumentException("escalation steps must be mappings");
                }
                EscalationStep step = parseEscalationStep(stepRaw, previousWhen, minDurationMillis,
                        maxDurationMillis, reasonMaxLength);
                steps.add(step);
                previousWhen = step.when();
            }
        }
        return new Template(name, action, durationMillis, reason, withIp, windowMillis, List.copyOf(steps));
    }

    private static EscalationStep parseEscalationStep(Map<?, ?> raw, int previousWhen, long minDurationMillis,
                                                      long maxDurationMillis, int reasonMaxLength) {
        int when = (int) longNumber(raw.get("when"), "escalation.when");
        if (when <= previousWhen) {
            throw new IllegalArgumentException("escalation.when must be a number greater than the previous step");
        }
        String actionRaw = string(raw.get("action")).toLowerCase(Locale.ROOT);
        Action action = switch (actionRaw) {
            case "tempmute" -> Action.TEMPMUTE;
            case "tempban" -> Action.TEMPBAN;
            case "permban" -> Action.PERMBAN;
            default -> throw new IllegalArgumentException("escalation.action must be tempmute, tempban or permban (got '" + actionRaw + "')");
        };
        long durationMillis = 0;
        if (action != Action.PERMBAN) {
            String durationRaw = string(raw.get("duration"));
            if (durationRaw.isBlank()) {
                throw new IllegalArgumentException("escalation step with action " + actionRaw + " requires a duration");
            }
            durationMillis = parseDuration(durationRaw, minDurationMillis, maxDurationMillis);
        }
        String reason = string(raw.get("reason"));
        if (reason.isBlank()) {
            reason = "Repeated rule violations";
        }
        if (reason.length() > reasonMaxLength) {
            throw new IllegalArgumentException("escalation reason exceeds " + reasonMaxLength + " characters");
        }
        return new EscalationStep(when, action, durationMillis, reason);
    }

    /** Picks the highest escalation step whose threshold the warn count has reached; empty if none. */
    public static Optional<EscalationStep> matchEscalation(Template template, long warnCount) {
        Optional<EscalationStep> match = Optional.empty();
        for (EscalationStep step : template.escalation()) {
            if (warnCount >= step.when()) {
                match = Optional.of(step);
            }
        }
        return match;
    }

    private static long parseDuration(String raw, long min, long max) {
        long millis;
        try {
            millis = DurationParser.parseToMillis(raw);
        } catch (DurationParser.DurationParseException e) {
            throw new IllegalArgumentException("invalid duration '" + raw + "': " + e.getMessage());
        }
        if (millis < min || millis > max) {
            throw new IllegalArgumentException("duration '" + raw + "' is outside the configured limits");
        }
        return millis;
    }

    private static String string(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static boolean bool(Object value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        return Boolean.parseBoolean(String.valueOf(value).trim());
    }

    private static long longNumber(Object value, String field) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " must be a number (got '" + value + "')");
        }
    }
}
