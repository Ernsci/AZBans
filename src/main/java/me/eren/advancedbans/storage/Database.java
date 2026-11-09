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
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public final class Database {

    public record AltsRow(UUID uuid, String name, long lastSeen) {
    }

    public record WarnRow(long created, String reason) {
    }

    public record NoteRow(String author, String text, long created) {
    }

    private final Logger log;
    private final File dataFolder;
    private final String type;
    private final String host;
    private final int port;
    private final String dbName;
    private final String user;
    private final String pass;
    private final int poolSize;

    private HikariDataSource dataSource;
    private ExecutorService executor;
    private boolean sqlite;

    public Database(Logger log, File dataFolder, String type, String host, int port,
                    String dbName, String user, String pass, int poolSize) {
        this.log = log;
        this.dataFolder = dataFolder;
        this.type = type;
        this.host = host;
        this.port = port;
        this.dbName = dbName;
        this.user = user;
        this.pass = pass;
        this.poolSize = poolSize;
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
        } else {
            hc.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + dbName
                    + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8");
            hc.setUsername(user);
            hc.setPassword(pass);
        }
        dataSource = new HikariDataSource(hc);
        migrate();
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
        return dataSource.getConnection();
    }

    private void migrate() {
        try (Connection c = connection(); Statement st = c.createStatement()) {
            long autoInc = sqlite ? 0 : 0;
            executeDdl(c, "CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
            executeDdl(c, "CREATE TABLE IF NOT EXISTS players (uuid VARCHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, first_seen BIGINT NOT NULL, last_seen BIGINT NOT NULL)");
            executeDdl(c, "CREATE TABLE IF NOT EXISTS player_ips (uuid VARCHAR(36) NOT NULL, ip VARCHAR(64) NOT NULL, first_seen BIGINT NOT NULL, last_seen BIGINT NOT NULL, PRIMARY KEY (uuid, ip))");
            executeDdl(c, "CREATE TABLE IF NOT EXISTS punishments (id VARCHAR(6) NOT NULL PRIMARY KEY, type VARCHAR(16) NOT NULL, target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, target_ip VARCHAR(64), reason VARCHAR(200) NOT NULL, staff_uuid VARCHAR(36), staff_name VARCHAR(32) NOT NULL, created BIGINT NOT NULL, expires BIGINT, status VARCHAR(16) NOT NULL, lifted_by VARCHAR(64), lifted_reason VARCHAR(200))");
            executeDdl(c, "CREATE TABLE IF NOT EXISTS warns (id INTEGER PRIMARY KEY" + (sqlite ? "" : " AUTO_INCREMENT") + ", target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, reason VARCHAR(200) NOT NULL, staff_uuid VARCHAR(36), staff_name VARCHAR(32) NOT NULL, created BIGINT NOT NULL)");
            executeDdl(c, "CREATE TABLE IF NOT EXISTS notes (id INTEGER PRIMARY KEY" + (sqlite ? "" : " AUTO_INCREMENT") + ", target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, author VARCHAR(32) NOT NULL, text VARCHAR(200) NOT NULL, created BIGINT NOT NULL)");
            executeDdl(c, "CREATE TABLE IF NOT EXISTS tp_log (id INTEGER PRIMARY KEY" + (sqlite ? "" : " AUTO_INCREMENT") + ", staff_uuid VARCHAR(36) NOT NULL, staff_name VARCHAR(32) NOT NULL, target_uuid VARCHAR(36) NOT NULL, target_name VARCHAR(32) NOT NULL, from_loc VARCHAR(128) NOT NULL, to_loc VARCHAR(128) NOT NULL, created BIGINT NOT NULL)");
            executeDdl(c, "CREATE TABLE IF NOT EXISTS join_attempts (id INTEGER PRIMARY KEY" + (sqlite ? "" : " AUTO_INCREMENT") + ", uuid VARCHAR(36) NOT NULL, name VARCHAR(32) NOT NULL, ip VARCHAR(64) NOT NULL, punishment_id VARCHAR(6) NOT NULL, matched VARCHAR(16) NOT NULL, created BIGINT NOT NULL)");
            executeDdl(c, "CREATE TABLE IF NOT EXISTS ip_exempt (uuid VARCHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL, added_by VARCHAR(32) NOT NULL)");
            executeDdl(c, "CREATE INDEX IF NOT EXISTS idx_punishments_target ON punishments (target_uuid, created)");
            executeDdl(c, "CREATE INDEX IF NOT EXISTS idx_player_ips_ip ON player_ips (ip, last_seen)");
            executeDdl(c, "CREATE INDEX IF NOT EXISTS idx_join_attempts_uuid ON join_attempts (uuid, created)");
        } catch (SQLException e) {
            log.severe("Database migration failed: " + e.getMessage());
            throw new IllegalStateException(e);
        }
    }

    private void executeDdl(Connection c, String ddl) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute(ddl);
        }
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

    public void insertPunishment(Punishment p) {
        for (int attempt = 0; attempt < 5; attempt++) {
            try (Connection c = connection();
                 PreparedStatement ps = c.prepareStatement(
                         "INSERT INTO punishments (id, type, target_uuid, target_name, target_ip, reason, staff_uuid, staff_name, created, expires, status, lifted_by, lifted_reason) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, p.id());
                ps.setString(2, p.type().name());
                ps.setString(3, p.targetUuid().toString());
                ps.setString(4, p.targetName());
                ps.setString(5, p.targetIp());
                ps.setString(6, p.reason());
                ps.setString(7, p.staffUuid());
                ps.setString(8, p.staffName());
                ps.setLong(9, p.created());
                if (p.expires() == null) {
                    ps.setNull(10, java.sql.Types.BIGINT);
                } else {
                    ps.setLong(10, p.expires());
                }
                ps.setString(11, p.status().name());
                ps.setString(12, p.liftedBy());
                ps.setString(13, p.liftedReason());
                ps.executeUpdate();
                return;
            } catch (SQLException e) {
                if (attempt == 4) {
                    log.severe("insertPunishment failed: " + e.getMessage());
                    return;
                }
                Punishment dup = p;
                p = new Punishment(IdGenerator.nextId(), dup.type(), dup.targetUuid(), dup.targetName(),
                        dup.targetIp(), dup.reason(), dup.staffUuid(), dup.staffName(), dup.created(),
                        dup.expires(), dup.status(), dup.liftedBy(), dup.liftedReason());
            }
        }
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
             PreparedStatement ps = c.prepareStatement("SELECT * FROM punishments WHERE status = 'ACTIVE' AND " + typeClause + " ORDER BY created DESC LIMIT ? OFFSET ?")) {
            ps.setInt(1, pageSize);
            ps.setInt(2, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (mapPunishment(rs).isActiveAt(System.currentTimeMillis())) {
                        out.add(mapPunishment(rs));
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
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM punishments WHERE status = 'ACTIVE' AND " + typeClause + " AND (expires IS NULL OR expires > ?)")) {
            ps.setLong(1, System.currentTimeMillis());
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

    public void updatePunishmentStatus(String id, PunishmentStatus status, String liftedBy, String liftedReason) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("UPDATE punishments SET status = ?, lifted_by = ?, lifted_reason = ? WHERE id = ?")) {
            ps.setString(1, status.name());
            ps.setString(2, liftedBy);
            ps.setString(3, liftedReason);
            ps.setString(4, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("updatePunishmentStatus failed: " + e.getMessage());
        }
    }

    public void expireInDb(long now) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("UPDATE punishments SET status = 'EXPIRED' WHERE status = 'ACTIVE' AND expires IS NOT NULL AND expires <= ?")) {
            ps.setLong(1, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("expireInDb failed: " + e.getMessage());
        }
    }

    // ---- warns / notes / tp / attempts / exempt ----

    public void insertWarn(UUID targetUuid, String targetName, String reason, String staffUuid, String staffName, long now) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO warns (target_uuid, target_name, reason, staff_uuid, staff_name, created) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, targetUuid.toString());
            ps.setString(2, targetName);
            ps.setString(3, reason);
            ps.setString(4, staffUuid);
            ps.setString(5, staffName);
            ps.setLong(6, now);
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
             PreparedStatement ps = c.prepareStatement("INSERT INTO notes (target_uuid, target_name, author, text, created) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, targetUuid.toString());
            ps.setString(2, targetName);
            ps.setString(3, author);
            ps.setString(4, text);
            ps.setLong(5, now);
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
             PreparedStatement ps = c.prepareStatement("INSERT INTO tp_log (staff_uuid, staff_name, target_uuid, target_name, from_loc, to_loc, created) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, staffUuid);
            ps.setString(2, staffName);
            ps.setString(3, targetUuid.toString());
            ps.setString(4, targetName);
            ps.setString(5, from);
            ps.setString(6, to);
            ps.setLong(7, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("insertTpLog failed: " + e.getMessage());
        }
    }

    public void insertJoinAttempt(UUID uuid, String name, String ip, String punishmentId, String matched, long now) {
        try (Connection c = connection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO join_attempts (uuid, name, ip, punishment_id, matched, created) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, ip);
            ps.setString(4, punishmentId);
            ps.setString(5, matched);
            ps.setLong(6, now);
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
                ? "INSERT INTO ip_exempt (uuid, name, added_by) VALUES (?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET name = excluded.name"
                : "INSERT INTO ip_exempt (uuid, name, added_by) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE name = VALUES(name)";
        try (Connection c = connection(); PreparedStatement ps = c.prepareStatement(upsertSql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, addedBy);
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
        String expiresStr = rs.getString("expires");
        long expiresValue = rs.getLong("expires");
        boolean expiresNull = rs.wasNull();
        Long expires = expiresNull ? null : expiresValue;
        String staffUuid = rs.getString("staff_uuid");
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
                rs.getString("lifted_reason"));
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
