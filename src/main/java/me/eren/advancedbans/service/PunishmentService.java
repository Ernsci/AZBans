package me.eren.advancedbans.service;

import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.model.PunishmentStatus;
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
    private final Map<UUID, Punishment> directByPlayer = new ConcurrentHashMap<>();
    private final Map<String, Punishment> ipBansByIp = new ConcurrentHashMap<>();
    private final Map<UUID, Punishment> mutesByPlayer = new ConcurrentHashMap<>();

    public PunishmentService(Plugin plugin, Logger log, Database db) {
        this.plugin = plugin;
        this.log = log;
        this.db = db;
    }

    public void loadActive() {
        List<Punishment> active = db.loadActivePunishments();
        long now = System.currentTimeMillis();
        for (Punishment p : active) {
            if (!p.isActiveAt(now)) {
                continue;
            }
            cachePunishment(p);
        }
        log.info("Loaded " + (directByPlayer.size() + mutesByPlayer.size()) + " active punishments into memory.");
    }

    private void cachePunishment(Punishment p) {
        if (p.type() == PunishmentType.TEMPMUTE) {
            mutesByPlayer.put(p.targetUuid(), p);
        } else {
            directByPlayer.put(p.targetUuid(), p);
            if (p.targetIp() != null && !p.targetIp().isBlank()) {
                ipBansByIp.put(p.targetIp(), p);
            }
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

    public void issue(Punishment p, boolean silent) {
        if (p.type() == PunishmentType.TEMPMUTE) {
            Punishment existing = mutesByPlayer.get(p.targetUuid());
            if (existing != null && existing.isActiveAt(System.currentTimeMillis())) {
                db.updatePunishmentStatus(existing.id(), PunishmentStatus.EXPIRED, existing.liftedBy(), existing.liftedReason());
            }
        } else {
            Punishment existing = directByPlayer.get(p.targetUuid());
            if (existing != null && existing.isActiveAt(System.currentTimeMillis())) {
                db.updatePunishmentStatus(existing.id(), PunishmentStatus.EXPIRED, existing.liftedBy(), existing.liftedReason());
            }
        }
        cachePunishment(p);
        db.supply(() -> {
            db.insertPunishment(p);
            return null;
        });
    }

    public boolean liftDirectBan(UUID target, String liftedBy, String reason) {
        Punishment p = activeDirectBan(target);
        if (p == null) {
            return false;
        }
        uncachePunishment(p);
        db.supply(() -> {
            db.updatePunishmentStatus(p.id(), PunishmentStatus.LIFTED, liftedBy, reason);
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
            db.updatePunishmentStatus(p.id(), PunishmentStatus.LIFTED, liftedBy, reason);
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
        if (!expired.isEmpty()) {
            db.supply(() -> {
                db.expireInDb(now);
                return null;
            });
        }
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
