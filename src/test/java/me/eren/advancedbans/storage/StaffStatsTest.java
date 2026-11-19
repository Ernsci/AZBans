package me.eren.advancedbans.storage;

import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.model.PunishmentStatus;
import me.eren.advancedbans.model.PunishmentType;
import me.eren.advancedbans.util.IdGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffStatsTest {

    private static final Logger LOG = Logger.getLogger("StaffStatsTest");

    @TempDir
    File tempDir;

    @Test
    void staffStatsAggregatesCountsPerStaff() {
        Database db = new Database(LOG, tempDir, "sqlite", "localhost", 3306, "advancedbans", "root", "", 2, "test-server");
        db.init();
        try {
            UUID target = UUID.randomUUID();
            long now = System.currentTimeMillis();

            Punishment ban = punishment(target, PunishmentType.TEMPBAN, now, "Alice", "test ban");
            Punishment kick1 = punishment(target, PunishmentType.KICK, now, "Alice", "test kick");
            Punishment kick2 = punishment(target, PunishmentType.KICK, now, "Alice", "another kick");
            Punishment bobMute = punishment(target, PunishmentType.TEMPMUTE, now, "Bob", "test mute");
            assertTrue(db.issuePunishment(ban));
            assertTrue(db.issuePunishment(kick1));
            assertTrue(db.issuePunishment(kick2));
            assertTrue(db.issuePunishment(bobMute));
            assertTrue(db.liftPunishment(ban, "Alice", "appeal accepted"));

            db.insertWarn(target, "TestPlayer", "careful", null, "Alice", now);
            db.insertNote(target, "TestPlayer", "Alice", "observed cheating", now);

            Database.StaffStats alice = db.staffStats("Alice", 0);
            assertEquals(1, alice.tempbans());
            assertEquals(0, alice.permbans());
            assertEquals(0, alice.mutes());
            assertEquals(2, alice.kicks());
            assertEquals(1, alice.lifts());
            assertEquals(1, alice.warns());
            assertEquals(1, alice.notes());
            assertEquals(1, alice.servers());
            assertEquals(now, alice.lastAction().longValue(), "lastAction is MAX(created) across everything staffed");
            assertFalse(alice.isEmpty());

            Database.StaffStats bob = db.staffStats("Bob", 0);
            assertEquals(1, bob.mutes());
            assertEquals(0, bob.kicks());
            assertFalse(bob.isEmpty());

            assertTrue(db.staffStats("Nobody", 0).isEmpty());
        } finally {
            db.close();
        }
    }

    @Test
    void staffStatsRespectsSinceWindow() {
        Database db = new Database(LOG, tempDir, "sqlite", "localhost", 3306, "advancedbans", "root", "", 2, "test-server");
        db.init();
        try {
            UUID target = UUID.randomUUID();
            long ancient = System.currentTimeMillis() - 90L * 86_400_000L;
            Punishment old = punishment(target, PunishmentType.TEMPBAN, ancient, "Alice", "ancient ban");
            assertTrue(db.issuePunishment(old));

            long since = System.currentTimeMillis() - 30L * 86_400_000L;
            Database.StaffStats stats = db.staffStats("Alice", since);
            assertEquals(0, stats.tempbans());
            assertEquals(ancient, stats.lastAction().longValue());
        } finally {
            db.close();
        }
    }

    private static Punishment punishment(UUID target, PunishmentType type, long created, String staff, String reason) {
        return new Punishment(IdGenerator.nextId(), type, target, "TestPlayer", null, reason,
                null, staff, created, type == PunishmentType.KICK ? created : null,
                type == PunishmentType.KICK ? PunishmentStatus.EXPIRED : PunishmentStatus.ACTIVE, null, null);
    }
}
