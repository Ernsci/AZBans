package me.eren.advancedbans.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.model.PunishmentStatus;
import me.eren.advancedbans.model.PunishmentType;
import me.eren.advancedbans.util.IdGenerator;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public final class Database {

    public record AltsRow(UUID uuid, String name, long lastSeen) {
    }

    public record WarnRow(long created, String reason) {
    }

    public record NoteRow(String author, String text, long created) {
    }

    public record SyncChange(long seq, String action, String punishmentId) {
    }

    public record StaffStats(long tempbans, long permbans, long mutes, long kicks,
                             long lifts, long warns, long notes, long servers, Long lastAction) {
        public boolean isEmpty() {
            return tempbans == 0 && permbans == 0 && mutes == 0 && kicks == 0
                    && warns == 0 && notes == 0 && lifts == 0 && lastAction == null;
        }
    }

    /** Consecutive connection failures before the database is considered down. */
    private static final int DEGRADED_THRESHOLD = 3;

    private final Logger log;
    private final File dataFolder;
    private final String type;
    private final String host;
    private final int port;
    private final String dbName;
    private final String user;
    private final String pass;
    private final int poolSize;
    private final String serverId;

    private HikariDataSource dataSource;
    private ExecutorService executor;
    private boolean sqlite;

    private final AtomicInteger consecutiveFailures = new AtomicInteger();
    private volatile boolean degraded;

    public Database(Logger log, File dataFolder, String type, String host, int port,
                    String dbName, String user, String pass, int poolSize, String serverId) {
        this.log = log;
        this.dataFolder = dataFolder;
        this.type = type;
        this.host = host;
        this.port = port;
        this.dbName = dbName;
        this.user = user;
        this.pass = pass;
        this.poolSize = poolSize;
        this.serverId = serverId == null || serverId.isBlank() ? "network" : serverId;
    }

    public String serverId() {
        return serverId;
    }

    public void init() {
        this.executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "AdvancedBans-DB");
            t.setDaemon(true);
            return t;
        });
        sqlite = !"mysql".equalsIgnoreCase(type);
        HikariConfig hc = new HikariConfig();
        hc.setPoolName("AdvancedBans");
        hc.setMaximumPoolSize(Math.max(1, poolSize));
        hc.setMinimumIdle(1);
        hc.setConnectionTimeout(5000);
        hc.setIdleTimeout(600_000);
        if (sqlite) {
            dataFolder.mkdirs();
            File dbFile = new File(dataFolder, "advancedbans.db");
            hc.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
            // SQLite is single-writer: one connection serializes every statement and avoids
            // SQLITE_BUSY between our own executor threads. Wait briefly for locks regardless.
            hc.setMaximumPoolSize(1);
            hc.setMinimumIdle(1);
            hc.setConnectionInitSql("PRAGMA busy_timeout = 5000");
        } else {
            hc.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + dbName
                    + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8&useUnicode=true"
                    + "&connectTimeout=5000&socketTimeout=10000");
            hc.setUsername(user);
            hc.setPassword(pass);
        }
        dataSource = new HikariDataSource(hc);
        try (Connection c = connection()) {
            SchemaMigrator.migrate(c, sqlite, log);
        } catch (SQLException e) {
            log.severe("Database migration failed: " + e.getMessage());
            throw new IllegalStateException(e);
        }
    }

    /** True once the pool has failed {@value #DEGRADED_THRESHOLD} consecutive times; clears on recovery. */
    public boolean isDegraded() {
        return degraded;
    }

    public ExecutorService executor() {
        return executor;
    }

    public <T> CompletableFuture<T> supply(java.util.function.Supplier<T> supplier) {
        return CompletableFuture.supplyAsync(supplier, executor);
    }

    public CompletableFuture<Void> run(Runnable runnable) {
        return CompletableFuture.runAsync(runnable, executor);
    }

    private Connection connection() throws SQLException {
        try {
            Connection c = dataSource.getConnection();
            if (consecutiveFailures.getAndSet(0) > 0 && degraded) {
                degraded = false;
                log.info("Database connection recovered.");
            }
            return c;
        } catch (SQLException e) {
            int failures = consecutiveFailures.incrementAndGet();
            if (failures >= DEGRADED_THRESHOLD && !degraded) {
                degraded = true;
                log.severe("Database appears to be DOWN after " + failures + " consecutive failures. "
                        + "Punishments remain cached but new changes will be lost until recovery. Last error: " + e.getMessage());
            }
            throw e;
        }
    }

    // ---- sync changelog (Phase: network synchronization) ----

    public long maxSyncSeq() {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT COALESCE(MAX(seq), 0) FROM sync_changes");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        } catch (SQLException e) {
            log.warning("maxSyncSeq failed: " + e.getMessage());
            return 0;
        }
    }

    public List<SyncChange> pollSyncChanges(long lastSeq, int limit) {
        List<SyncChange> out = new ArrayList<>();
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT seq, action, punishment_id FROM sync_changes WHERE seq > ? ORDER BY seq ASC LIMIT ?")) {
            ps.setLong(1, lastSeq);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new SyncChange(rs.getLong(1), rs.getString(2), rs.getString(3)));
                }
            }
        } catch (SQLException e) {
            log.warning("pollSyncChanges failed: " + e.getMessage());
        }
        return out;
    }

    public Punishment findPunishment(String id) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM punishments WHERE id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapPunishment(rs);
                }
            }
        } catch (SQLException e) {
            log.warning("findPunishment failed: " + e.getMessage());
        }
        return null;
    }

    // ---- players ----

    public void recordPlayer(UUID uuid, String name, long now) {
        String upsertSql = sqlite
                ? "INSERT INTO players (uuid, name, first_seen, last_seen) VALUES (?, ?, ?, ?) " +
                  "ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, last_seen = excluded.last_seen"
                : "INSERT INTO players (uuid, name, first_seen, last_seen) VALUES (?, ?, ?, ?) " +
                  "ON DUPLICATE KEY UPDATE name = VALUES(name), last_seen = VALUES(last_seen)";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(upsertSql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setLong(3, now);
            ps.setLong(4, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("recordPlayer failed: " + e.getMessage());
        }
    }

    public void recordPlayerIp(UUID uuid, String ip, long now) {
        String upsertSql = sqlite
                ? "INSERT INTO player_ips (uuid, ip, first_seen, last_seen) VALUES (?, ?, ?, ?) " +
                  "ON CONFLICT(uuid, ip) DO UPDATE SET last_seen = excluded.last_seen"
                : "INSERT INTO player_ips (uuid, ip, first_seen, last_seen) VALUES (?, ?, ?, ?) " +
                  "ON DUPLICATE KEY UPDATE last_seen = VALUES(last_seen)";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(upsertSql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, ip);
            ps.setLong(3, now);
            ps.setLong(4, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("recordPlayerIp failed: " + e.getMessage());
        }
    }

    public List<String[]> loadAllPlayers() {
        List<String[]> out = new ArrayList<>();
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT uuid, name FROM players");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new String[]{rs.getString(1), rs.getString(2)});
            }
        } catch (SQLException e) {
            log.warning("loadAllPlayers failed: " + e.getMessage());
        }
        return out;
    }

    public Optional<String> lastIpFor(UUID uuid) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT ip FROM player_ips WHERE uuid = ? ORDER BY last_seen DESC LIMIT 1")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.ofNullable(rs.getString(1));
                }
            }
            return Optional.empty();
        } catch (SQLException e) {
            log.warning("lastIpFor failed: " + e.getMessage());
            return Optional.empty();
        }
    }

    public List<AltsRow> altsForIp(String ip, UUID exclude) {
        List<AltsRow> out = new ArrayList<>();
        String sql = "SELECT p.uuid, p.name, pi.last_seen FROM player_ips pi " +
                "JOIN players p ON p.uuid = pi.uuid WHERE pi.ip = ? ORDER BY pi.last_seen DESC";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, ip);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID u = UUID.fromString(rs.getString(1));
                    if (u.equals(exclude)) {
                        continue;
                    }
                    out.add(new AltsRow(u, rs.getString(2), rs.getLong(3)));
                }
            }
        } catch (SQLException e) {
            log.warning("altsForIp failed: " + e.getMessage());
        }
        return out;
    }

    // ---- punishments ----

    /**
     * Issues a punishment atomically: expires any still-active punishment of the same target and
     * type, inserts the new row and writes a {@code sync_changes} entry - or rolls all of it back.
     * Returns false when the transaction failed and nothing was persisted.
     */
    public boolean issuePunishment(Punishment p) {
        String punishmentId = p.id();
        for (int attempt = 0; attempt < 2; attempt++) {
            try (Connection c = connection()) {
                boolean oldAutoCommit = c.getAutoCommit();
                c.setAutoCommit(false);
                try {
                    long now = System.currentTimeMillis();
                    try (PreparedStatement expire = c.prepareStatement(
                            "UPDATE punishments SET status = 'EXPIRED', updated_at = ? WHERE target_uuid = ? AND type = ? AND status = 'ACTIVE'")) {
                        expire.setLong(1, now);
                        expire.setString(2, p.targetUuid().toString());
                        expire.setString(3, p.type().name());
                        expire.executeUpdate();
                    }
                    try (PreparedStatement ins = c.prepareStatement(
                            "INSERT INTO punishments (id, type, target_uuid, target_name, target_ip, reason, staff_uuid, staff_name, created, expires, status, lifted_by, lifted_reason, server_id, scope, updated_at) "
                                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                        ins.setString(1, punishmentId);
                        ins.setString(2, p.type().name());
                        ins.setString(3, p.targetUuid().toString());
                        ins.setString(4, p.targetName());
                        ins.setString(5, p.targetIp());
                        ins.setString(6, p.reason());
                        ins.setString(7, p.staffUuid());
                        ins.setString(8, p.staffName());
                        ins.setLong(9, p.created());
                        if (p.expires() == null) {
                            ins.setNull(10, Types.BIGINT);
                        } else {
                            ins.setLong(10, p.expires());
                        }
                        ins.setString(11, p.status().name());
                        ins.setString(12, p.liftedBy());
                        ins.setString(13, p.liftedReason());
                        ins.setString(14, p.serverId() == null || p.serverId().isBlank() ? serverId : p.serverId());
                        ins.setString(15, p.scope() == null || p.scope().isBlank() ? "network" : p.scope());
                        ins.setLong(16, now);
                        ins.executeUpdate();
                    }
                    writeSyncChange(c, now, "issue", punishmentId);
                    c.commit();
                    c.setAutoCommit(oldAutoCommit);
                    return true;
                } catch (SQLException e) {
                    try {
                        c.rollback();
                    } catch (SQLException rollbackFailure) {
                        log.warning("issuePunishment rollback failed: " + rollbackFailure.getMessage());
                    }
                    c.setAutoCommit(oldAutoCommit);
                    if (attempt == 0 && isDuplicateKey(e)) {
                        punishmentId = IdGenerator.nextId();
                        log.warning("Punishment id collision, retrying with a fresh id.");
                        continue;
                    }
                    log.severe("issuePunishment failed: " + e.getMessage());
                    return false;
                }
            } catch (SQLException e) {
                log.severe("issuePunishment failed: " + e.getMessage());
                return false;
            }
        }
        return false;
    }

    /**
     * Marks a punishment LIFTED and records a changelog entry atomically.
     * Returns false when the transaction failed.
     */
    public boolean liftPunishment(Punishment p, String liftedBy, String liftedReason) {
        try (Connection c = connection()) {
            boolean oldAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                long now = System.currentTimeMillis();
                try (PreparedStatement upd = c.prepareStatement(
                        "UPDATE punishments SET status = ?, lifted_by = ?, lifted_reason = ?, updated_at = ? WHERE id = ?")) {
                    upd.setString(1, PunishmentStatus.LIFTED.name());
                    upd.setString(2, liftedBy);
                    upd.setString(3, liftedReason);
                    upd.setLong(4, now);
                    upd.setString(5, p.id());
                    upd.executeUpdate();
                }
                writeSyncChange(c, now, "lift", p.id());
                c.commit();
                c.setAutoCommit(oldAutoCommit);
                return true;
            } catch (SQLException e) {
                try {
                    c.rollback();
                } catch (SQLException rollbackFailure) {
                    log.warning("liftPunishment rollback failed: " + rollbackFailure.getMessage());
                }
                c.setAutoCommit(oldAutoCommit);
                log.severe("liftPunishment failed: " + e.getMessage());
                return false;
            }
        } catch (SQLException e) {
            log.severe("liftPunishment failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * Expires ACTIVE punishments whose time is up and records changelog entries for each.
     * Returns the expired ids so callers can drop them from caches.
     */
    public List<String> expireDue(long now) {
        List<String> expiredIds = new ArrayList<>();
        try (Connection c = connection()) {
            boolean oldAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                try (PreparedStatement select = c.prepareStatement(
                        "SELECT id FROM punishments WHERE status = 'ACTIVE' AND expires IS NOT NULL AND expires <= ?")) {
                    select.setLong(1, now);
                    try (ResultSet rs = select.executeQuery()) {
                        while (rs.next()) {
                            expiredIds.add(rs.getString(1));
                        }
                    }
                }
                if (expiredIds.isEmpty()) {
                    c.commit();
                    c.setAutoCommit(oldAutoCommit);
                    return expiredIds;
                }
                for (String id : expiredIds) {
                    try (PreparedStatement upd = c.prepareStatement(
                            "UPDATE punishments SET status = 'EXPIRED', updated_at = ? WHERE id = ? AND status = 'ACTIVE'")) {
                        upd.setLong(1, now);
                        upd.setString(2, id);
                        upd.executeUpdate();
                    }
                    writeSyncChange(c, now, "expire", id);
                }
                c.commit();
                c.setAutoCommit(oldAutoCommit);
                return expiredIds;
            } catch (SQLException e) {
                try {
                    c.rollback();
                } catch (SQLException rollbackFailure) {
                    log.warning("expireDue rollback failed: " + rollbackFailure.getMessage());
                }
                c.setAutoCommit(oldAutoCommit);
                log.warning("expireDue failed: " + e.getMessage());
                return List.of();
            }
        } catch (SQLException e) {
            log.warning("expireDue failed: " + e.getMessage());
            return List.of();
        }
    }

    private void writeSyncChange(Connection c, long now, String action, String punishmentId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sync_changes (at, action, punishment_id) VALUES (?, ?, ?)")) {
            ps.setLong(1, now);
            ps.setString(2, action);
            ps.setString(3, punishmentId);
            ps.executeUpdate();
        }
    }

    private boolean isDuplicateKey(SQLException e) {
        String state = e.getSQLState();
        if (state != null && (state.startsWith("23") || state.equals("23000"))) {
            return true;
        }
        String message = e.getMessage();
        return message != null && (message.toLowerCase().contains("duplicate") || message.toLowerCase().contains("unique"));
    }

    public List<Punishment> loadActivePunishments() {
        List<Punishment> out = new ArrayList<>();
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM punishments WHERE status = 'ACTIVE'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(mapPunishment(rs));
            }
        } catch (SQLException e) {
            log.warning("loadActivePunishments failed: " + e.getMessage());
        }
        return out;
    }

    public List<Punishment> historyFor(UUID uuid, int page, int pageSize) {
        List<Punishment> out = new ArrayList<>();
        int offset = (page - 1) * pageSize;
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM punishments WHERE target_uuid = ? ORDER BY created DESC LIMIT ? OFFSET ?")) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, pageSize);
            ps.setInt(3, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(mapPunishment(rs));
                }
            }
        } catch (SQLException e) {
            log.warning("historyFor failed: " + e.getMessage());
        }
        return out;
    }

    public int countHistoryFor(UUID uuid) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM punishments WHERE target_uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            log.warning("countHistoryFor failed: " + e.getMessage());
        }
        return 0;
    }

    public List<Punishment> activePunishmentsOfType(PunishmentType type, int page, int pageSize) {
        List<Punishment> out = new ArrayList<>();
        int offset = (page - 1) * pageSize;
        String typeClause = type == PunishmentType.TEMPMUTE ? "type = 'TEMPMUTE'" : "type IN ('TEMPBAN', 'PERMBAN')";
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM punishments WHERE status = 'ACTIVE' AND " + typeClause + " AND (scope = 'network' OR server_id = ?) ORDER BY created DESC LIMIT ? OFFSET ?")) {
            ps.setString(1, serverId);
            ps.setInt(2, pageSize);
            ps.setInt(3, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Punishment p = mapPunishment(rs);
                    if (p.isActiveAt(System.currentTimeMillis())) {
                        out.add(p);
                    }
                }
            }
        } catch (SQLException e) {
            log.warning("activePunishmentsOfType failed: " + e.getMessage());
        }
        return out;
    }

    public int countActiveOfType(PunishmentType type) {
        String typeClause = type == PunishmentType.TEMPMUTE ? "type = 'TEMPMUTE'" : "type IN ('TEMPBAN', 'PERMBAN')";
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM punishments WHERE status = 'ACTIVE' AND " + typeClause + " AND (scope = 'network' OR server_id = ?) AND (expires IS NULL OR expires > ?)")) {
            ps.setString(1, serverId);
            ps.setLong(2, System.currentTimeMillis());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            log.warning("countActiveOfType failed: " + e.getMessage());
        }
        return 0;
    }

    public List<Punishment> staffHistory(String staffName, int page, int pageSize) {
        List<Punishment> out = new ArrayList<>();
        int offset = (page - 1) * pageSize;
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM punishments WHERE staff_name = ? ORDER BY created DESC LIMIT ? OFFSET ?")) {
            ps.setString(1, staffName);
            ps.setInt(2, pageSize);
            ps.setInt(3, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(mapPunishment(rs));
                }
            }
        } catch (SQLException e) {
            log.warning("staffHistory failed: " + e.getMessage());
        }
        return out;
    }

    public int countStaffHistory(String staffName) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM punishments WHERE staff_name = ?")) {
            ps.setString(1, staffName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            log.warning("countStaffHistory failed: " + e.getMessage());
        }
        return 0;
    }

    public StaffStats staffStats(String staffName, long since) {
        long tempbans = 0, permbans = 0, mutes = 0, kicks = 0, lifts = 0, warns = 0, notes = 0, servers = 0;
        Long lastAction = null;
        try (Connection c = connection()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT type, COUNT(*) FROM punishments WHERE staff_name = ? AND created >= ? GROUP BY type")) {
                ps.setString(1, staffName);
                ps.setLong(2, since);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String type = rs.getString(1);
                        long n = rs.getLong(2);
                        switch (type) {
                            case "TEMPBAN" -> tempbans = n;
                            case "PERMBAN" -> permbans = n;
                            case "TEMPMUTE" -> mutes = n;
                            case "KICK" -> kicks = n;
                            default -> {
                            }
                        }
                    }
                }
            }
            lifts = queryLong(c, "SELECT COUNT(*) FROM punishments WHERE lifted_by = ? AND created >= ?", staffName, since);
            warns = queryLong(c, "SELECT COUNT(*) FROM warns WHERE staff_name = ? AND created >= ?", staffName, since);
            notes = queryLong(c, "SELECT COUNT(*) FROM notes WHERE author = ? AND created >= ?", staffName, since);
            servers = queryLong(c, "SELECT COUNT(DISTINCT server_id) FROM punishments WHERE staff_name = ? AND created >= ?", staffName, since);
            try (PreparedStatement ps = c.prepareStatement("SELECT MAX(created) FROM punishments WHERE staff_name = ?")) {
                ps.setString(1, staffName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        long v = rs.getLong(1);
                        if (!rs.wasNull()) {
                            lastAction = v;
                        }
                    }
                }
            }
        } catch (SQLException e) {
            log.warning("staffStats failed: " + e.getMessage());
        }
        return new StaffStats(tempbans, permbans, mutes, kicks, lifts, warns, notes, servers, lastAction);
    }

    private long queryLong(Connection c, String sql, String arg, long since) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, arg);
            ps.setLong(2, since);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        }
    }

    // ---- warns / notes / tp / attempts / exempt ----

    public void insertWarn(UUID targetUuid, String targetName, String reason, String staffUuid, String staffName, long now) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO warns (target_uuid, target_name, reason, staff_uuid, staff_name, created, server_id) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, targetUuid.toString());
            ps.setString(2, targetName);
            ps.setString(3, reason);
            ps.setString(4, staffUuid);
            ps.setString(5, staffName);
            ps.setLong(6, now);
            ps.setString(7, serverId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("insertWarn failed: " + e.getMessage());
        }
    }

    public long countWarnsWithin(UUID targetUuid, long since) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM warns WHERE target_uuid = ? AND created >= ?")) {
            ps.setString(1, targetUuid.toString());
            ps.setLong(2, since);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        } catch (SQLException e) {
            log.warning("countWarnsWithin failed: " + e.getMessage());
        }
        return 0;
    }

    public List<WarnRow> warnsFor(UUID targetUuid) {
        List<WarnRow> out = new ArrayList<>();
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT created, reason FROM warns WHERE target_uuid = ? ORDER BY created DESC")) {
            ps.setString(1, targetUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new WarnRow(rs.getLong(1), rs.getString(2)));
                }
            }
        } catch (SQLException e) {
            log.warning("warnsFor failed: " + e.getMessage());
        }
        return out;
    }

    public void insertNote(UUID targetUuid, String targetName, String author, String text, long now) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO notes (target_uuid, target_name, author, text, created, server_id) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, targetUuid.toString());
            ps.setString(2, targetName);
            ps.setString(3, author);
            ps.setString(4, text);
            ps.setLong(5, now);
            ps.setString(6, serverId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("insertNote failed: " + e.getMessage());
        }
    }

    public List<NoteRow> notesFor(UUID targetUuid) {
        List<NoteRow> out = new ArrayList<>();
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT author, text, created FROM notes WHERE target_uuid = ? ORDER BY created DESC")) {
            ps.setString(1, targetUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new NoteRow(rs.getString(1), rs.getString(2), rs.getLong(3)));
                }
            }
        } catch (SQLException e) {
            log.warning("notesFor failed: " + e.getMessage());
        }
        return out;
    }

    public void insertTpLog(String staffUuid, String staffName, UUID targetUuid, String targetName, String from, String to, long now) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO tp_log (staff_uuid, staff_name, target_uuid, target_name, from_loc, to_loc, created, server_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, staffUuid);
            ps.setString(2, staffName);
            ps.setString(3, targetUuid.toString());
            ps.setString(4, targetName);
            ps.setString(5, from);
            ps.setString(6, to);
            ps.setLong(7, now);
            ps.setString(8, serverId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("insertTpLog failed: " + e.getMessage());
        }
    }

    public void insertJoinAttempt(UUID uuid, String name, String ip, String punishmentId, String matched, long now) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO join_attempts (uuid, name, ip, punishment_id, matched, created, server_id) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, ip);
            ps.setString(4, punishmentId);
            ps.setString(5, matched);
            ps.setLong(6, now);
            ps.setString(7, serverId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("insertJoinAttempt failed: " + e.getMessage());
        }
    }

    public long countJoinAttempts(UUID uuid) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM join_attempts WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        } catch (SQLException e) {
            log.warning("countJoinAttempts failed: " + e.getMessage());
        }
        return 0;
    }

    public void purgeIpHistory(long cutoff) {
        try (Connection c = connection();
             PreparedStatement ps1 = c.prepareStatement("DELETE FROM player_ips WHERE last_seen < ?");
             PreparedStatement ps2 = c.prepareStatement("DELETE FROM join_attempts WHERE created < ?")) {
            ps1.setLong(1, cutoff);
            ps1.executeUpdate();
            ps2.setLong(1, cutoff);
            ps2.executeUpdate();
        } catch (SQLException e) {
            log.warning("purgeIpHistory failed: " + e.getMessage());
        }
    }

    public List<String[]> loadIpExempt() {
        List<String[]> out = new ArrayList<>();
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("SELECT uuid, name FROM ip_exempt");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new String[]{rs.getString(1), rs.getString(2)});
            }
        } catch (SQLException e) {
            log.warning("loadIpExempt failed: " + e.getMessage());
        }
        return out;
    }

    public void addIpExempt(UUID uuid, String name, String addedBy) {
        String upsertSql = sqlite
                ? "INSERT INTO ip_exempt (uuid, name, added_by, server_id) VALUES (?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET name = excluded.name"
                : "INSERT INTO ip_exempt (uuid, name, added_by, server_id) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE name = VALUES(name)";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(upsertSql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, addedBy);
            ps.setString(4, serverId);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("addIpExempt failed: " + e.getMessage());
        }
    }

    public void removeIpExempt(UUID uuid) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM ip_exempt WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("removeIpExempt failed: " + e.getMessage());
        }
    }

    private Punishment mapPunishment(ResultSet rs) throws SQLException {
        long expiresValue = rs.getLong("expires");
        boolean expiresNull = rs.wasNull();
        Long expires = expiresNull ? null : expiresValue;
        String staffUuid = rs.getString("staff_uuid");
        String serverIdValue = rs.getString("server_id");
        String scopeValue = rs.getString("scope");
        return new Punishment(
                rs.getString("id"),
                PunishmentType.valueOf(rs.getString("type")),
                UUID.fromString(rs.getString("target_uuid")),
                rs.getString("target_name"),
                rs.getString("target_ip"),
                rs.getString("reason"),
                staffUuid,
                rs.getString("staff_name"),
                rs.getLong("created"),
                expires,
                PunishmentStatus.valueOf(rs.getString("status")),
                rs.getString("lifted_by"),
                rs.getString("lifted_reason"),
                serverIdValue == null || serverIdValue.isBlank() ? "network" : serverIdValue,
                scopeValue == null || scopeValue.isBlank() ? "network" : scopeValue);
    }

    public void close() {
        if (executor != null) {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException e) {
                executor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        if (dataSource != null) {
            dataSource.close();
        }
    }
}
