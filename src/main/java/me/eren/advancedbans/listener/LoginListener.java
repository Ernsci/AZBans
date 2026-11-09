package me.eren.advancedbans.listener;

import me.eren.advancedbans.config.PluginConfig;
import me.eren.advancedbans.lang.LangManager;
import me.eren.advancedbans.model.Punishment;
import me.eren.advancedbans.screens.ScreenRenderer;
import me.eren.advancedbans.service.PlayerKnowledgeService;
import me.eren.advancedbans.service.PunishmentService;
import me.eren.advancedbans.storage.Database;
import me.eren.advancedbans.util.IpUtil;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class LoginListener implements Listener {

    private final Plugin plugin;
    private final PluginConfig config;
    private final LangManager lang;
    private final ScreenRenderer screens;
    private final PunishmentService punishments;
    private final PlayerKnowledgeService knowledge;
    private final Database db;
    private final Set<UUID> ipExempt;
    private final Map<UUID, Long> alertByUuid = new ConcurrentHashMap<>();
    private final Map<String, Long> alertByIp = new ConcurrentHashMap<>();

    public LoginListener(Plugin plugin, PluginConfig config, LangManager lang, ScreenRenderer screens,
                         PunishmentService punishments, PlayerKnowledgeService knowledge,
                         Database db, Set<UUID> ipExempt) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.screens = screens;
        this.punishments = punishments;
        this.knowledge = knowledge;
        this.db = db;
        this.ipExempt = ipExempt;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        UUID uuid = event.getUniqueId();
        String name = event.getName();
        String ip = event.getAddress() != null ? event.getAddress().getHostAddress() : "";
        long now = System.currentTimeMillis();
        String ipKey = IpUtil.normalizeKey(ip, config.ipv6PrefixLength);

        Punishment direct = punishments.activeDirectBan(uuid);
        if (direct != null) {
            String screen = direct.expires() == null ? "permban" : "tempban";
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                    screens.kickComponent(screen, direct, name, false));
            onBlocked(uuid, name, ip, direct.id(), "direct", now);
            return;
        }
        if (!ipExempt.contains(uuid)) {
            Punishment ipBan = punishments.activeIpBan(ipKey);
            if (ipBan != null) {
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                        screens.kickComponent("ip-linked", ipBan, name, true));
                onBlocked(uuid, name, ip, ipBan.id(), "ip-linked", now);
            }
        }
    }

    private void onBlocked(UUID uuid, String name, String ip, String punishmentId, String matched, long now) {
        db.supply(() -> {
            db.insertJoinAttempt(uuid, name, ip, punishmentId, matched, now);
            return null;
        });
        if (!config.rejoinAlertEnabled) {
            return;
        }
        long limitMillis = config.rejoinAlertRateLimitSeconds * 1000;
        Long lastUuid = alertByUuid.get(uuid);
        Long lastIp = alertByIp.get(ip.toLowerCase(Locale.ROOT));
        if ((lastUuid != null && now - lastUuid < limitMillis)
                || (lastIp != null && now - lastIp < limitMillis)) {
            return;
        }
        if (lastUuid == null || now - lastUuid >= limitMillis) {
            alertByUuid.put(uuid, now);
        }
        if (lastIp == null || now - lastIp >= limitMillis) {
            alertByIp.put(ip.toLowerCase(Locale.ROOT), now);
        }
        Bukkit.getScheduler().runTask(plugin, () ->
                Bukkit.getOnlinePlayers().stream()
                        .filter(p -> p.hasPermission("advancedbans.notify"))
                        .forEach(p -> p.sendMessage(lang.get("notify.rejoin-attempt",
                                Placeholder.unparsed("name", name),
                                Placeholder.unparsed("match", matched),
                                Placeholder.unparsed("id", punishmentId),
                                Placeholder.unparsed("ip", IpUtil.maskForDisplay(ip, p.hasPermission("advancedbans.view.ip")))))));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        knowledge.record(uuid, name);
        String ip = player.getAddress() != null ? player.getAddress().getAddress().getHostAddress() : "";
        db.supply(() -> {
            long now = System.currentTimeMillis();
            db.recordPlayer(uuid, name, now);
            if (!ip.isBlank()) {
                db.recordPlayerIp(uuid, ip, now);
            }
            return null;
        });

        Punishment mute = punishments.activeMute(uuid);
        if (mute != null && lang.hasScreen("mute-join")) {
            player.sendMessage(screens.kickComponent("mute-join", mute, name, false));
        }
    }
}
