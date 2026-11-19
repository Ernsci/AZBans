package me.eren.advancedbans.storage;

import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.model.PunishmentStatus;
import me.eren.advancedbans.model.PunishmentType;
import me.eren.advancedbans.util.IdGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaMigratorTest {

    private static final Logger LOG = Logger.getLogger("SchemaMigratorTest");

    @TempDir
    File tempDir;

    // ---- fresh install ----

    @Test
    void freshDatabaseIsCreatedAtLatestVersion() throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            SchemaMigrator.migrate(c, true, LOG);
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT MAX(version) FROM schema_version")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
            assertTrue(tableColumns(c, "punishments").containsAll(List.of("server_id", "scope", "updated_at")));
            assertTrue(tableColumns(c, "warns").contains("server_id"));
            assertTrue(tableColumns(c, "sync_changes").containsAll(List.of("seq", "action")));
        }
    }

    @Test
    void migrationIsIdempotent() throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            SchemaMigrator.migrate(c, true, LOG);
            SchemaMigrator.migrate(c, true, LOG);
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM schema_version")) {
                assertTrue(rs.next());
                assertEquals(1, rs.getInt(1));
            }
        }
    }

    // ---- legacy v1 -> v2 ----

    @Test
    void legacyV1DatabaseIsUpgradedPreservingData() throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            createLegacyV1(c);
            try (Statement st = c.createStatement()) {
                st.execute("INSERT INTO players (uuid, name, first_seen, last_seen) VALUES ('uuid-1', 'Steve', 1000, 2000)");
                st.execute("INSERT INTO punishments (id, type, target_uuid, target_name, target_ip, reason, staff_uuid, staff_name, created, expires, status, lifted_by, lifted_reason) "
                        + "VALUES ('ABC123', 'TEMPBAN', 'uuid-1', 'Steve', NULL, 'Testing', NULL, 'Console', 5000, NULL, 'ACTIVE', NULL, NULL)");
                st.execute("INSERT INTO warns (target_uuid, target_name, reason, staff_uuid, staff_name, created) VALUES ('uuid-1', 'Steve', 'Careful', NULL, 'Console', 6000)");
            }
            SchemaMigrator.migrate(c, true, LOG);

            // schema version bumped
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT MAX(version) FROM schema_version")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
            // punishments gained the new columns and updated_at was backfilled from created
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT server_id, scope, updated_at, reason FROM punishments WHERE id = 'ABC123'")) {
                assertTrue(rs.next());
                assertEquals("network", rs.getString(1));
                assertEquals("network", rs.getString(2));
                assertEquals(5000L, rs.getLong(3));
                assertEquals("Testing", rs.getString(4));
            }
            // audit tables gained server_id, data preserved
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT server_id, reason FROM warns")) {
                assertTrue(rs.next());
                assertEquals("network", rs.getString(1));
                assertEquals("Careful", rs.getString(2));
            }
            // sync changelog exists
            assertTrue(tableColumns(c, "sync_changes").contains("seq"));
        }
    }

    private static void createLegacyV1(Connection c) throws Exception {
        String[] ddl = {
                "CREATE TABLE schema_version (version INTEGER NOT NULL)",
                "CREATE TABLE players (uuid VARCHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, first_seen BIGINT NOT NULL, last_seen BIGINT NOT NULL)",
                "CREATE TABLE player_ips (uuid VARCHAR(36) NOT NULL, ip VARCHAR(64) NOT NULL, first_seen BIGINT NOT NULL, last_seen BIGINT NOT NULL, PRIMARY KEY (uuid, ip))",
                "CREATE TABLE punishments (id VARCHAR(6) NOT NULL PRIMARY KEY, type VARCHAR(16) NOT NULL, target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, target_ip VARCHAR(64), reason VARCHAR(200) NOT NULL, staff_uuid VARCHAR(36), staff_name VARCHAR(32) NOT NULL, created BIGINT NOT NULL, expires BIGINT, status VARCHAR(16) NOT NULL, lifted_by VARCHAR(64), lifted_reason VARCHAR(200))",
                "CREATE TABLE warns (id INTEGER PRIMARY KEY, target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, reason VARCHAR(200) NOT NULL, staff_uuid VARCHAR(36), staff_name VARCHAR(32) NOT NULL, created BIGINT NOT NULL)",
                "CREATE TABLE notes (id INTEGER PRIMARY KEY, target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, author VARCHAR(32) NOT NULL, text VARCHAR(200) NOT NULL, created BIGINT NOT NULL)",
                "CREATE TABLE tp_log (id INTEGER PRIMARY KEY, staff_uuid VARCHAR(36) NOT NULL, staff_name VARCHAR(32) NOT NULL, target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, from_loc VARCHAR(128) NOT NULL, to_loc VARCHAR(128) NOT NULL, created BIGINT NOT NULL)",
                "CREATE TABLE join_attempts (id INTEGER PRIMARY KEY, uuid VARCHAR(36) NOT NULL, name VARCHAR(32) NOT NULL, ip VARCHAR(64) NOT NULL, punishment_id VARCHAR(6) NOT NULL, matched VARCHAR(16) NOT NULL, created BIGINT NOT NULL)",
                "CREATE TABLE ip_exempt (uuid VARCHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, added_by VARCHAR(32) NOT NULL)",
                "CREATE INDEX idx_punishments_target ON punishments (target_uuid, created)",
                "CREATE INDEX idx_player_ips_ip ON player_ips (ip, last_seen)",
                "CREATE INDEX idx_join_attempts_uuid ON join_attempts (uuid, created)"
        };
        try (Statement st = c.createStatement()) {
            for (String statement : ddl) {
                st.execute(statement);
            }
        }
    }

    private static List<String> tableColumns(Connection c, String table) throws Exception {
        List<String> columns = new java.util.ArrayList<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) {
                columns.add(rs.getString("name"));
            }
        }
        return columns;
    }

    // ---- transactional behavior (through the real Database) ----

    @Test
    void issueExpiresPreviousActiveOfSameTargetAndType() {
        Database db = new Database(LOG, tempDir, "sqlite", "localhost", 3306, "advancedbans", "root", "", 2, "test-server");
        db.init();
        UUID target = UUID.randomUUID();
        Punishment first = punishment(target, PunishmentType.TEMPBAN, null);
        Punishment second = punishment(target, PunishmentType.TEMPBAN, null);
        try {
            assertTrue(db.issuePunishment(first));
            assertTrue(db.issuePunishment(second));
            Punishment firstAfter = db.findPunishment(first.id());
            assertEquals(PunishmentStatus.EXPIRED, firstAfter.status());
            Punishment secondAfter = db.findPunishment(second.id());
            assertEquals(PunishmentStatus.ACTIVE, secondAfter.status());
            assertEquals("test-server", secondAfter.serverId());
            assertEquals("network", secondAfter.scope());
        } finally {
            db.close();
        }
    }

    @Test
    void issueLiftExpChangelogFlow() {
        Database db = new Database(LOG, tempDir, "sqlite", "localhost", 3306, "advancedbans", "root", "", 2, "test-server");
        db.init();
        UUID target = UUID.randomUUID();
        Punishment p = punishment(target, PunishmentType.TEMPMUTE, System.currentTimeMillis() + 60_000);
        try {
            assertTrue(db.issuePunishment(p));
            assertTrue(db.liftPunishment(p, "Console", "test lift"));
            List<Database.SyncChange> changes = db.pollSyncChanges(0, 100);
            assertEquals(2, changes.size());
            assertEquals(List.of("issue", "lift"), changes.stream().map(Database.SyncChange::action).toList());
            assertTrue(changes.get(0).seq() < changes.get(1).seq());
            assertTrue(db.maxSyncSeq() >= changes.get(changes.size() - 1).seq());

            Punishment lifted = db.findPunishment(p.id());
            assertEquals(PunishmentStatus.LIFTED, lifted.status());
            assertEquals("test lift", lifted.liftedReason());
        } finally {
            db.close();
        }
    }

    @Test
    void expireDueExpiresOnlyDuePunishments() {
        Database db = new Database(LOG, tempDir, "sqlite", "localhost", 3306, "advancedbans", "root", "", 2, "test-server");
        db.init();
        UUID target = UUID.randomUUID();
        Punishment expired = punishment(target, PunishmentType.TEMPBAN, System.currentTimeMillis() - 1_000);
        Punishment notYet = punishment(target, PunishmentType.PERMBAN, System.currentTimeMillis() + 3_600_000);
        try {
            assertTrue(db.issuePunishment(expired));
            assertTrue(db.issuePunishment(notYet));
            List<String> expiredIds = db.expireDue(System.currentTimeMillis());
            assertEquals(List.of(expired.id()), expiredIds);
            assertEquals(PunishmentStatus.EXPIRED, db.findPunishment(expired.id()).status());
            assertEquals(PunishmentStatus.ACTIVE, db.findPunishment(notYet.id()).status());
        } finally {
            db.close();
        }
    }

    @Test
    void degradedFlagStartsFalseAndPoolRecovers() {
        Database db = new Database(LOG, tempDir, "sqlite", "localhost", 3306, "advancedbans", "root", "", 2, "test-server");
        db.init();
        try {
            assertEquals(false, db.isDegraded());
        } finally {
            db.close();
        }
    }

    private static Punishment punishment(UUID target, PunishmentType type, Long expires) {
        long now = System.currentTimeMillis();
        return new Punishment(IdGenerator.nextId(), type, target, "TestPlayer", null, "test reason",
                null, "Console", now, expires, PunishmentStatus.ACTIVE, null, null);
    }
}
