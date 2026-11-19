package me.eren.advancedbans.service;

import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.model.PunishmentType;
import me.eren.advancedbans.screens.ScreenRenderer;
import me.eren.advancedbans.storage.Database;
import me.eren.advancedbans.util.IpUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * Cross-server punishment synchronization.
 *
 * <p>Every mutation of the shared {@code punishments} table is written to a {@code sync_changes}
 * changelog in the same transaction. This service polls that changelog for rows written by ANY
 * server, re-reads the affected punishments and applies them to the local cache. Active bans learned
 * this way are enforced immediately: matching online players on this server are kicked.</p>
 *
 * <p>The poll watermark is in-memory only. It starts at {@code MAX(seq)} after the boot-time full
 * reload, which guarantees no changes are missed or double-applied regardless of wall clocks.
 * Failures simply leave the watermark unchanged, so changes are picked up again on the next poll
 * once the database recovers.</p>
 */
public final class SyncService {

    private static final int POLL_LIMIT = 500;
    private static final int MAX_CATCHUP_ROUNDS = 10;

    private final Plugin plugin;
    private final Logger log;
    private final Database db;
    private final PunishmentService punishments;
    private final ScreenRenderer screens;
    private final int ipPrefixLength;

    private volatile boolean running;
    private final AtomicLong lastSeq = new AtomicLong();
    private BukkitTask task;

    public SyncService(Plugin plugin, Logger log, Database db, PunishmentService punishments, ScreenRenderer screens,
                       int ipPrefixLength) {
        this.plugin = plugin;
        this.log = log;
        this.db = db;
        this.punishments = punishments;
        this.screens = screens;
        this.ipPrefixLength = ipPrefixLength;
    }

    public void start(long intervalSeconds) {
        if (running) {
            return;
        }
        this.lastSeq.set(db.maxSyncSeq());
        this.running = true;
        long ticks = Math.max(1, intervalSeconds) * 20L;
        this.task = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::poll, ticks, ticks);
        log.info("Network sync enabled: polling every " + intervalSeconds + "s (changelog seq " + lastSeq.get() + ").");
    }

    public void stop() {
        running = false;
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private void poll() {
        if (!running || db.isDegraded()) {
            return;
        }
        long seq = lastSeq.get();
        for (int round = 0; round < MAX_CATCHUP_ROUNDS && running; round++) {
            List<Database.SyncChange> changes = db.pollSyncChanges(seq, POLL_LIMIT);
            if (changes.isEmpty()) {
                return;
            }
            for (Database.SyncChange change : changes) {
                try {
                    if (change.punishmentId() != null) {
                        Punishment p = db.findPunishment(change.punishmentId());
                        if (p != null) {
                            applyRemote(p);
                        } else {
                            punishments.removeFromCache(change.punishmentId());
                        }
                    }
                } catch (Exception e) {
                    // A bad changelog row must not stall the stream; the next poll re-reads from seq.
                    log.warning("Network sync: failed to apply change seq " + change.seq() + ": " + e.getMessage());
                }
                seq = Math.max(seq, change.seq());
            }
            lastSeq.set(seq);
            if (changes.size() < POLL_LIMIT) {
                return;
            }
        }
    }

    private void applyRemote(Punishment p) {
        boolean active = p.isActiveAt(System.currentTimeMillis());
        punishments.applyRemote(p);
        if (!active || !p.appliesTo(punishments.serverId())) {
            return;
        }
        if (p.type() == PunishmentType.TEMPMUTE) {
            // Mutes take effect on the next chat/command check; nothing to push live.
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> kickOnline(p));
    }

    private void kickOnline(Punishment punishment) {
        boolean ipLinked = punishment.targetIp() != null && !punishment.targetIp().isBlank();
        for (Player online : Bukkit.getOnlinePlayers()) {
            boolean match = online.getUniqueId().equals(punishment.targetUuid());
            if (!match && ipLinked && online.getAddress() != null) {
                String ip = online.getAddress().getAddress().getHostAddress();
                match = punishment.targetIp().equals(IpUtil.normalizeKey(ip, ipPrefixLength));
            }
            if (!match) {
                continue;
            }
            String screen = ipLinked && !online.getUniqueId().equals(punishment.targetUuid()) ? "ip-linked"
                    : punishment.expires() == null ? "permban" : "tempban";
            try {
                boolean sameAccount = online.getUniqueId().equals(punishment.targetUuid());
                online.kick(screens.kickComponent(screen, punishment, online.getName(), !sameAccount));
                log.info("Network sync: kicked " + online.getName() + " (punishment " + punishment.id()
                        + (sameAccount ? "" : ", matched by IP") + ").");
            } catch (Exception e) {
                log.warning("Network sync: could not kick " + online.getName() + ": " + e.getMessage());
            }
        }
    }
}
