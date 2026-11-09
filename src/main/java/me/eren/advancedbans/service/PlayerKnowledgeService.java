package me.eren.advancedbans.service;

import me.eren.advancedbans.model.KnownPlayer;
import me.eren.advancedbans.storage.Database;
import org.bukkit.Bukkit;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public final class PlayerKnowledgeService {

    private final Logger log;
    private final Database db;
    private final Map<UUID, KnownPlayer> byUuid = new ConcurrentHashMap<>();
    private final Map<String, KnownPlayer> byNameLower = new ConcurrentHashMap<>();

    public PlayerKnowledgeService(Logger log, Database db) {
        this.log = log;
        this.db = db;
    }

    public void loadAll() {
        for (String[] row : db.loadAllPlayers()) {
            try {
                UUID uuid = UUID.fromString(row[0]);
                KnownPlayer kp = new KnownPlayer(uuid, row[1]);
                byUuid.put(uuid, kp);
                byNameLower.put(row[1].toLowerCase(), kp);
            } catch (IllegalArgumentException ignored) {
            }
        }
        log.info("Loaded " + byUuid.size() + " known players.");
    }

    public void record(UUID uuid, String name) {
        KnownPlayer kp = new KnownPlayer(uuid, name);
        KnownPlayer prev = byUuid.put(uuid, kp);
        if (prev != null && !prev.name().equals(name)) {
            byNameLower.remove(prev.name().toLowerCase(), prev);
        }
        byNameLower.put(name.toLowerCase(), kp);
    }

    public Optional<KnownPlayer> resolve(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        var online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return Optional.of(new KnownPlayer(online.getUniqueId(), online.getName()));
        }
        return Optional.ofNullable(byNameLower.get(name.toLowerCase()));
    }

    public Map<UUID, KnownPlayer> snapshotByUuid() {
        return new ConcurrentHashMap<>(byUuid);
    }
}
