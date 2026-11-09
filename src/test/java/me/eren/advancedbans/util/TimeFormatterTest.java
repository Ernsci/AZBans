package me.eren.advancedbans.util;

import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.model.PunishmentStatus;
import me.eren.advancedbans.model.PunishmentType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimeFormatterTest {

    private static final TimeFormatter.RemainingSettings SETTINGS = new TimeFormatter.RemainingSettings(
            List.of("days", "hours", "minutes", "seconds"), " ", true, true);

    @Test
    void formatsRemainingDaysHoursMinutes() {
        long millis = 2L * 86_400_000L + 3L * 3_600_000L + 5 * 60_000L;
        assertEquals("2d 3h 5m", TimeFormatter.formatRemaining(millis, SETTINGS));
    }

    @Test
    void underOneMinuteShowsSecondsOnly() {
        assertEquals("45s", TimeFormatter.formatRemaining(45_000L, SETTINGS));
    }

    @Test
    void dropsZeroUnits() {
        long millis = 1 * 86_400_000L + 5 * 60_000L;
        assertEquals("1d 5m", TimeFormatter.formatRemaining(millis, SETTINGS));
    }

    @Test
    void expiryIsAbsoluteAndPermanentHasNoExpiry() {
        long now = 1_000_000L;
        Punishment temp = new Punishment("ABC123", PunishmentType.TEMPBAN, UUID.randomUUID(), "Steve",
                null, "reason", null, "Admin", now, now + 3_600_000L, PunishmentStatus.ACTIVE, null, null);
        Punishment perm = new Punishment("DEF456", PunishmentType.PERMBAN, UUID.randomUUID(), "Steve",
                null, "reason", null, "Admin", now, null, PunishmentStatus.ACTIVE, null, null);
        assertTrue(temp.isActiveAt(now));
        assertTrue(temp.isActiveAt(now + 3_600_000L - 1));
        assertFalse(temp.isActiveAt(now + 3_600_000L));
        assertTrue(perm.isActiveAt(now + 365 * 86_400_000L));
    }

    @Test
    void liftedIsNotActive() {
        long now = 1_000_000L;
        Punishment lifted = new Punishment("ABC123", PunishmentType.TEMPBAN, UUID.randomUUID(), "Steve",
                null, "reason", null, "Admin", now, now + 3_600_000L, PunishmentStatus.LIFTED, "Admin", "appeal");
        assertFalse(lifted.isActiveAt(now));
    }

    @Test
    void formatsDateInUtc() {
        String out = TimeFormatter.formatDate(0L, "dd MMM yyyy, HH:mm", "UTC");
        assertEquals("01 Jan 1970, 00:00", out);
    }
}
