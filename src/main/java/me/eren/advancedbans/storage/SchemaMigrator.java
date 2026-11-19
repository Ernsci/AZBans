package me.eren.advancedbans.storage;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Versioned schema migrations.
 *
 * <p>v1: original AdvancedBans 1.0.0 schema (unversioned).
 * <p>v2: network support - {@code punishments} gains {@code server_id}, {@code scope} and
 * {@code updated_at}; audit tables gain {@code server_id}; new {@code sync_changes} changelog
 * table powers cross-server polling.</p>
 *
 * The migrator is idempotent and safe to run on every boot.
 */
final class SchemaMigrator {

    static final int CURRENT_VERSION = 2;

    private static final String PUNISHMENTS_V2 =
            "CREATE TABLE IF NOT EXISTS punishments (id VARCHAR(6) NOT NULL PRIMARY KEY, type VARCHAR(16) NOT NULL, "
                    + "target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, target_ip VARCHAR(64), "
                    + "reason VARCHAR(200) NOT NULL, staff_uuid VARCHAR(36), staff_name VARCHAR(32) NOT NULL, "
                    + "created BIGINT NOT NULL, expires BIGINT, status VARCHAR(16) NOT NULL, lifted_by VARCHAR(64), "
                    + "lifted_reason VARCHAR(200), server_id VARCHAR(64) NOT NULL DEFAULT 'network', "
                    + "scope VARCHAR(16) NOT NULL DEFAULT 'network', updated_at BIGINT NOT NULL DEFAULT 0)";

    private SchemaMigrator() {
    }

    /** All SQL built by this class uses internal constants only; guard identifiers anyway. */
    private static String identifier(String name) {
        if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IllegalArgumentException("unsafe SQL identifier: " + name);
        }
        return name;
    }

    static void migrate(Connection c, boolean sqlite, Logger log) throws SQLException {
        int version = readVersion(c);
        if (version >= CURRENT_VERSION) {
            log.info("Database schema is up to date (v" + version + ").");
            return;
        }
        boolean fresh = !tableExists(c, sqlite, "punishments");
        if (fresh) {
            createFresh(c, sqlite);
            writeVersion(c, CURRENT_VERSION);
            log.info("Database initialized (v" + CURRENT_VERSION + ").");
            return;
        }
        log.info("Migrating database from v" + version + " to v" + CURRENT_VERSION + "...");
        upgradeToV2(c, sqlite);
        writeVersion(c, CURRENT_VERSION);
        log.info("Database migration complete (v" + CURRENT_VERSION + ").");
    }

    private static int readVersion(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
            try (ResultSet rs = st.executeQuery("SELECT MAX(version) FROM schema_version")) {
                if (rs.next()) {
                    int v = rs.getInt(1);
                    if (!rs.wasNull()) {
                        return v;
                    }
                }
            }
        }
        return 0;
    }

    private static void writeVersion(Connection c, int version) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("DELETE FROM schema_version");
            st.execute("INSERT INTO schema_version (version) VALUES (" + version + ")");
        }
    }

    private static void createFresh(Connection c, boolean sqlite) throws SQLException {
        executeDdl(c, PUNISHMENTS_V2);
        executeDdl(c, "CREATE TABLE IF NOT EXISTS players (uuid VARCHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, first_seen BIGINT NOT NULL, last_seen BIGINT NOT NULL)");
        executeDdl(c, "CREATE TABLE IF NOT EXISTS player_ips (uuid VARCHAR(36) NOT NULL, ip VARCHAR(64) NOT NULL, first_seen BIGINT NOT NULL, last_seen BIGINT NOT NULL, PRIMARY KEY (uuid, ip))");
        executeDdl(c, "CREATE TABLE IF NOT EXISTS warns (id INTEGER PRIMARY KEY" + (sqlite ? "" : " AUTO_INCREMENT") + ", target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, reason VARCHAR(200) NOT NULL, staff_uuid VARCHAR(36), staff_name VARCHAR(32) NOT NULL, created BIGINT NOT NULL, server_id VARCHAR(64) NOT NULL DEFAULT 'network')");
        executeDdl(c, "CREATE TABLE IF NOT EXISTS notes (id INTEGER PRIMARY KEY" + (sqlite ? "" : " AUTO_INCREMENT") + ", target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, author VARCHAR(32) NOT NULL, text VARCHAR(200) NOT NULL, created BIGINT NOT NULL, server_id VARCHAR(64) NOT NULL DEFAULT 'network')");
        executeDdl(c, "CREATE TABLE IF NOT EXISTS tp_log (id INTEGER PRIMARY KEY" + (sqlite ? "" : " AUTO_INCREMENT") + ", staff_uuid VARCHAR(36) NOT NULL, staff_name VARCHAR(32) NOT NULL, target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, from_loc VARCHAR(128) NOT NULL, to_loc VARCHAR(128) NOT NULL, created BIGINT NOT NULL, server_id VARCHAR(64) NOT NULL DEFAULT 'network')");
        executeDdl(c, "CREATE TABLE IF NOT EXISTS join_attempts (id INTEGER PRIMARY KEY" + (sqlite ? "" : " AUTO_INCREMENT") + ", uuid VARCHAR(36) NOT NULL, name VARCHAR(32) NOT NULL, ip VARCHAR(64) NOT NULL, punishment_id VARCHAR(6) NOT NULL, matched VARCHAR(16) NOT NULL, created BIGINT NOT NULL, server_id VARCHAR(64) NOT NULL DEFAULT 'network')");
        executeDdl(c, "CREATE TABLE IF NOT EXISTS ip_exempt (uuid VARCHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, added_by VARCHAR(32) NOT NULL, server_id VARCHAR(64) NOT NULL DEFAULT 'network')");
        createV2Indexes(c);
        executeDdl(c, createSyncChangesSql(sqlite));
    }

    private static void upgradeToV2(Connection c, boolean sqlite) throws SQLException {
        addColumnIfMissing(c, sqlite, "punishments", "server_id", "server_id VARCHAR(64) NOT NULL DEFAULT 'network'");
        addColumnIfMissing(c, sqlite, "punishments", "scope", "scope VARCHAR(16) NOT NULL DEFAULT 'network'");
        addColumnIfMissing(c, sqlite, "punishments", "updated_at", "updated_at BIGINT NOT NULL DEFAULT 0");
        executeDdl(c, "UPDATE punishments SET updated_at = created WHERE updated_at = 0");
        addColumnIfMissing(c, sqlite, "warns", "server_id", "server_id VARCHAR(64) NOT NULL DEFAULT 'network'");
        addColumnIfMissing(c, sqlite, "notes", "server_id", "server_id VARCHAR(64) NOT NULL DEFAULT 'network'");
        addColumnIfMissing(c, sqlite, "tp_log", "server_id", "server_id VARCHAR(64) NOT NULL DEFAULT 'network'");
        addColumnIfMissing(c, sqlite, "join_attempts", "server_id", "server_id VARCHAR(64) NOT NULL DEFAULT 'network'");
        addColumnIfMissing(c, sqlite, "ip_exempt", "server_id", "server_id VARCHAR(64) NOT NULL DEFAULT 'network'");
        createV2Indexes(c);
        executeDdl(c, createSyncChangesSql(sqlite));
    }

    private static String createSyncChangesSql(boolean sqlite) {
        if (sqlite) {
            return "CREATE TABLE IF NOT EXISTS sync_changes (seq INTEGER PRIMARY KEY AUTOINCREMENT, at BIGINT NOT NULL, "
                    + "action VARCHAR(16) NOT NULL, punishment_id VARCHAR(6))";
        }
        return "CREATE TABLE IF NOT EXISTS sync_changes (seq BIGINT PRIMARY KEY AUTO_INCREMENT, at BIGINT NOT NULL, "
                + "action VARCHAR(16) NOT NULL, punishment_id VARCHAR(6))";
    }

    private static void createV2Indexes(Connection c) throws SQLException {
        executeDdl(c, "CREATE INDEX IF NOT EXISTS idx_punishments_target ON punishments (target_uuid, created)");
        executeDdl(c, "CREATE INDEX IF NOT EXISTS idx_punishments_updated ON punishments (updated_at)");
        executeDdl(c, "CREATE INDEX IF NOT EXISTS idx_player_ips_ip ON player_ips (ip, last_seen)");
        executeDdl(c, "CREATE INDEX IF NOT EXISTS idx_join_attempts_uuid ON join_attempts (uuid, created)");
    }

    private static boolean tableExists(Connection c, boolean sqlite, String table) throws SQLException {
        try (Statement st = c.createStatement()) {
            if (sqlite) {
                try (ResultSet rs = st.executeQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='" + identifier(table) + "'")) {
                    return rs.next();
                }
            }
            try (ResultSet rs = st.executeQuery(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = '" + table + "'")) {
                return rs.next();
            }
        }
    }

    private static void addColumnIfMissing(Connection c, boolean sqlite, String table, String column, String definition)
            throws SQLException {
        Set<String> columns = new HashSet<>();
        try (Statement st = c.createStatement()) {
            if (sqlite) {
                try (ResultSet rs = st.executeQuery("PRAGMA table_info(" + identifier(table) + ")")) {
                    while (rs.next()) {
                        columns.add(rs.getString("name").toLowerCase());
                    }
                }
            } else {
                try (ResultSet rs = st.executeQuery(
                        "SELECT column_name FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = '" + identifier(table) + "'")) {
                    while (rs.next()) {
                        columns.add(rs.getString(1).toLowerCase());
                    }
                }
            }
        }
        if (columns.contains(column.toLowerCase())) {
            return;
        }
        executeDdl(c, "ALTER TABLE " + identifier(table) + " ADD COLUMN " + definition);
    }

    private static void executeDdl(Connection c, String ddl) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute(ddl);
        }
    }
}
