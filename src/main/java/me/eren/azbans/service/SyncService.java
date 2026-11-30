package me.eren.azbans.service;

import me.eren.azbans.model.Punishment;
import me.eren.azbans.model.PunishmentType;
import me.eren.azbans.screens.ScreenRenderer;
import me.eren.azbans.storage.Database;
import me.eren.azbans.util.IpUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import me.eren.azbans.util.SchedulerCompat;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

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
    private Object task;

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
        if (SchedulerCompat.isFolia()) {
            long ms = Math.max(1, ticks) * 50L;
            try {
                Object scheduler = Bukkit.class.getMethod("getAsyncScheduler").invoke(null);
                java.util.function.Consumer<Object> consumer = t -> poll();
                this.task = scheduler.getClass().getMethod("runAtFixedRate", Plugin.class, java.util.function.Consumer.class, long.class, long.class, java.util.concurrent.TimeUnit.class)
                        .invoke(scheduler, plugin, consumer, ms, ms, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (Throwable t) {
                this.task = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::poll, ticks, ticks);
            }
        } else {
            this.task = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::poll, ticks, ticks);
        }
        log.info("Network sync enabled: polling every " + intervalSeconds + "s (changelog seq " + lastSeq.get() + ").");
    }

    public void stop() {
        running = false;
        if (task != null) {
            try { task.getClass().getMethod("cancel").invoke(task); } catch (Throwable ignored) {}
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
