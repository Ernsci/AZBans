package me.eren.advancedbans.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateManagerTest {

    private static final long MIN = 10_000L;
    private static final long MAX = 365L * 86_400_000L;
    private static final int REASON_MAX = 200;

    private static TemplateManager.LoadResult parse(Object root) {
        return TemplateManager.parse(root, null, MIN, MAX, REASON_MAX, 30);
    }

    @Test
    void parsesValidTemplates() {
        Map<String, Object> root = Map.of(
                "cheating", Map.of("type", "tempban", "duration", "7d", "reason", "Using cheats"),
                "griefing", Map.of(
                        "type", "warn",
                        "reason", "Griefing",
                        "window-days", 14,
                        "escalation", List.of(
                                Map.of("when", 2, "action", "tempmute", "duration", "1h", "reason", "2nd"),
                                Map.of("when", 4, "action", "tempban", "duration", "1d", "reason", "4th"))));
        TemplateManager.LoadResult result = parse(root);
        assertTrue(result.errors().isEmpty(), "errors: " + result.errors());
        TemplateManager.Template cheating = result.find("CHEATING").orElseThrow();
        assertEquals(TemplateManager.Action.TEMPBAN, cheating.action());
        assertEquals(7L * 86_400_000L, cheating.durationMillis());
        assertEquals("Using cheats", cheating.reason());
        assertFalse(cheating.isWarn());

        TemplateManager.Template griefing = result.find("griefing").orElseThrow();
        assertTrue(griefing.isWarn());
        assertEquals(14L * 86_400_000L, griefing.windowMillis());
        assertEquals(2, griefing.escalation().size());
        assertEquals(2, griefing.escalation().get(0).when());
        assertEquals(TemplateManager.Action.TEMPMUTE, griefing.escalation().get(0).action());
        assertEquals(3_600_000L, griefing.escalation().get(0).durationMillis());
    }

    @Test
    void rejectsInvalidTemplatesButKeepsValidOnes() {
        Map<String, Object> root = Map.of(
                "broken-ban", Map.of("type", "tempban", "reason", "Missing duration"),
                "broken-reason", Map.of("type", "warn", "reason", ""),
                "broken-action", Map.of("type", "warn", "reason", "x",
                        "escalation", List.of(Map.of("when", 2, "action", "warn"))),
                "good", Map.of("type", "warn", "reason", "fine"));
        TemplateManager.LoadResult result = parse(root);
        assertEquals(1, result.templates().size(), "errors: " + result.errors());
        assertTrue(result.find("good").isPresent());
        assertEquals(3, result.errors().size());
    }

    @Test
    void escalationStepsMustBeAscending() {
        Map<String, Object> root = Map.of(
                "griefing", Map.of(
                        "type", "warn",
                        "reason", "Griefing",
                        "escalation", List.of(
                                Map.of("when", 3, "action", "tempmute", "duration", "1h"),
                                Map.of("when", 2, "action", "tempban", "duration", "1d"))));
        TemplateManager.LoadResult result = parse(root);
        assertTrue(result.templates().isEmpty());
        assertEquals(1, result.errors().size());
    }

    @Test
    void escalationRequiresWarnType() {
        Map<String, Object> root = Map.of(
                "ban", Map.of(
                        "type", "tempban",
                        "duration", "1d",
                        "reason", "x",
                        "escalation", List.of(Map.of("when", 2, "action", "tempmute", "duration", "1h"))));
        TemplateManager.LoadResult result = parse(root);
        assertTrue(result.templates().isEmpty());
    }

    @Test
    void matchEscalationPicksHighestReachedStep() {
        Map<String, Object> root = Map.of(
                "spam", Map.of(
                        "type", "warn",
                        "reason", "Spam",
                        "escalation", List.of(
                                Map.of("when", 2, "action", "tempmute", "duration", "15m"),
                                Map.of("when", 3, "action", "tempmute", "duration", "1h"))));
        TemplateManager.Template spam = parse(root).find("spam").orElseThrow();
        assertEquals(Optional.empty(), TemplateManager.matchEscalation(spam, 1));
        assertEquals(Optional.of(spam.escalation().get(0)), TemplateManager.matchEscalation(spam, 2));
        assertEquals(Optional.of(spam.escalation().get(1)), TemplateManager.matchEscalation(spam, 3));
        assertEquals(Optional.of(spam.escalation().get(1)), TemplateManager.matchEscalation(spam, 99));
    }

    @Test
    void durationOutsideConfiguredLimitsIsRejected() {
        Map<String, Object> root = Map.of(
                "too-long", Map.of("type", "tempban", "duration", "400d", "reason", "x"));
        TemplateManager.LoadResult result = parse(root);
        assertTrue(result.templates().isEmpty());
    }

    @Test
    void nonTemplateRootReturnsEmpty() {
        assertTrue(parse(null).templates().isEmpty());
        assertTrue(parse("nonsense").templates().isEmpty());
    }
}
