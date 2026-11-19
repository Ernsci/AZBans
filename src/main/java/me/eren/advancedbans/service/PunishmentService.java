package me.eren.advancedbans.service;

import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.model.PunishmentType;
import me.eren.advancedbans.storage.Database;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public final class PunishmentService {

    private final Plugin plugin;
    private final Logger log;
    private final Database db;
    private final String serverId;
    private final Map<UUID, Punishment> directByPlayer = new ConcurrentHashMap<>();
    private final Map<String, Punishment> ipBansByIp = new ConcurrentHashMap<>();
    private final Map<UUID, Punishment> mutesByPlayer = new ConcurrentHashMap<>();

    public PunishmentService(Plugin plugin, Logger log, Database db, String serverId) {
        this.plugin = plugin;
        this.log = log;
        this.db = db;
        this.serverId = serverId;
    }

    public String serverId() {
        return serverId;
    }

    public void loadActive() {
        directByPlayer.clear();
        ipBansByIp.clear();
        mutesByPlayer.clear();
        List<Punishment> active = db.loadActivePunishments();
        long now = System.currentTimeMillis();
        for (Punishment p : active) {
            if (!p.isActiveAt(now)) {
                continue;
            }
            if (!p.appliesTo(serverId)) {
                continue;
            }
            cachePunishment(p);
        }
        log.info("Loaded " + (directByPlayer.size() + mutesByPlayer.size()) + " active punishments into memory.");
    }

    private void cachePunishment(Punishment p) {
        if (p.type() == PunishmentType.TEMPMUTE) {
            mutesByPlayer.put(p.targetUuid(), p);
            return;
        }
        directByPlayer.put(p.targetUuid(), p);
        if (p.targetIp() != null && !p.targetIp().isBlank()) {
            ipBansByIp.put(p.targetIp(), p);
        }
    }

    private void uncachePunishment(Punishment p) {
        if (p.type() == PunishmentType.TEMPMUTE) {
            mutesByPlayer.remove(p.targetUuid(), p);
        } else {
            directByPlayer.remove(p.targetUuid(), p);
            if (p.targetIp() != null) {
                ipBansByIp.remove(p.targetIp(), p);
            }
        }
    }

    public Punishment activeDirectBan(UUID uuid) {
        Punishment p = directByPlayer.get(uuid);
        if (p == null) {
            return null;
        }
        if (!p.isActiveAt(System.currentTimeMillis())) {
            directByPlayer.remove(uuid, p);
            return null;
        }
        return p;
    }

    public Punishment activeMute(UUID uuid) {
        Punishment p = mutesByPlayer.get(uuid);
        if (p == null) {
            return null;
        }
        if (!p.isActiveAt(System.currentTimeMillis())) {
            mutesByPlayer.remove(uuid, p);
            return null;
        }
        return p;
    }

    public Punishment activeIpBan(String normalizedIp) {
        if (normalizedIp == null || normalizedIp.isBlank()) {
            return null;
        }
        Punishment p = ipBansByIp.get(normalizedIp);
        if (p == null) {
            return null;
        }
        if (!p.isActiveAt(System.currentTimeMillis())) {
            ipBansByIp.remove(normalizedIp, p);
            return null;
        }
        return p;
    }

    public boolean isMuted(UUID uuid) {
        return activeMute(uuid) != null;
    }

    public List<Punishment> allActiveDirectBans() {
        long now = System.currentTimeMillis();
        List<Punishment> out = new ArrayList<>();
        for (Punishment p : directByPlayer.values()) {
            if (p.isActiveAt(now)) {
                out.add(p);
            }
        }
        return out;
    }

    public List<Punishment> allActiveMutes() {
        long now = System.currentTimeMillis();
        List<Punishment> out = new ArrayList<>();
        for (Punishment p : mutesByPlayer.values()) {
            if (p.isActiveAt(now)) {
                out.add(p);
            }
        }
        return out;
    }

    /**
     * Issues a punishment on this server: updates the local cache immediately and persists via a
     * single transaction (which also writes the cross-server changelog). Failures in the database
     * do not revert the local cache; the database is authoritative on the next reload/sync.
     */
    public void issue(Punishment p, boolean silent) {
        Punishment previous = p.type() == PunishmentType.TEMPMUTE ? mutesByPlayer.get(p.targetUuid()) : directByPlayer.get(p.targetUuid());
        if (previous != null) {
            uncachePunishment(previous);
        }
        cachePunishment(p);
        db.supply(() -> {
            db.issuePunishment(p);
            return null;
        });
    }

    /** Applies a punishment state read from the shared database (used by the sync poller and boot load). */
    public void applyRemote(Punishment p) {
        if (!p.appliesTo(serverId)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (p.isActiveAt(now)) {
            // A previously cached row may exist under this id; drop it first so the remote
            // snapshot (with its server-stamping intact) is what the cache holds.
            removeFromCache(p.id());
            cachePunishment(p);
            return;
        }
        removeFromCache(p.id());
    }

    /** Removes a punishment from the local cache by id (used by the sync poller for lifted/expired rows). */
    public void removeFromCache(String id) {
        removeById(directByPlayer.values(), id);
        removeById(mutesByPlayer.values(), id);
        removeById(ipBansByIp.values(), id);
    }

    private void removeById(Iterable<Punishment> values, String id) {
        List<Punishment> matches = new ArrayList<>();
        for (Punishment p : values) {
            if (p.id().equals(id)) {
                matches.add(p);
            }
        }
        for (Punishment p : matches) {
            uncachePunishment(p);
        }
    }

    public boolean liftDirectBan(UUID target, String liftedBy, String reason) {
        Punishment p = activeDirectBan(target);
        if (p == null) {
            return false;
        }
        uncachePunishment(p);
        db.supply(() -> {
            db.liftPunishment(p, liftedBy, reason);
            return null;
        });
        return true;
    }

    public boolean liftMute(UUID target, String liftedBy, String reason) {
        Punishment p = activeMute(target);
        if (p == null) {
            return false;
        }
        uncachePunishment(p);
        db.supply(() -> {
            db.liftPunishment(p, liftedBy, reason);
            return null;
        });
        return true;
    }

    public void expireTick() {
        long now = System.currentTimeMillis();
        List<Punishment> expired = new ArrayList<>();
        for (Map.Entry<UUID, Punishment> e : directByPlayer.entrySet()) {
            if (!e.getValue().isActiveAt(now)) {
                expired.add(e.getValue());
                directByPlayer.remove(e.getKey(), e.getValue());
            }
        }
        for (Map.Entry<String, Punishment> e : ipBansByIp.entrySet()) {
            if (!e.getValue().isActiveAt(now)) {
                ipBansByIp.remove(e.getKey(), e.getValue());
            }
        }
        for (Map.Entry<UUID, Punishment> e : mutesByPlayer.entrySet()) {
            if (!e.getValue().isActiveAt(now)) {
                expired.add(e.getValue());
                mutesByPlayer.remove(e.getKey(), e.getValue());
            }
        }
        // Expiry is deterministic by wall clock, but still persist it so other servers see the
        // transition and the changelog triggers a cross-server cache refresh.
        db.supply(() -> {
            db.expireDue(now);
            return null;
        });
    }

    public Collection<UUID> knownSuspendedUuids() {
        return new ArrayList<>(directByPlayer.keySet());
    }

    public static void fire(Event event) {
        try {
            Bukkit.getPluginManager().callEvent(event);
        } catch (Throwable t) {
            Bukkit.getLogger().warning("AdvancedBans event dispatch failed: " + t.getMessage());
        }
    }
}
