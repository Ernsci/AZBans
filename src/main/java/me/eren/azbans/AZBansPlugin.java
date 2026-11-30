package me.eren.azbans;

import me.eren.azbans.api.AZBansApi;
import me.eren.azbans.api.AZBansApiImpl;
import me.eren.azbans.command.AZBansCommand;
import me.eren.azbans.command.BukkitCommandBridge;
import me.eren.azbans.config.PluginConfig;
import me.eren.azbans.lang.LangManager;
import me.eren.azbans.listener.FreezeListener;
import me.eren.azbans.listener.LoginListener;
import me.eren.azbans.listener.MuteListener;
import me.eren.azbans.screens.ScreenRenderer;
import me.eren.azbans.service.FreezeManager;
import me.eren.azbans.service.MetricsReporter;
import me.eren.azbans.service.PlayerKnowledgeService;
import me.eren.azbans.service.PunishmentService;
import me.eren.azbans.service.SyncService;
import me.eren.azbans.service.TeleportManager;
import me.eren.azbans.service.WebhookService;
import me.eren.azbans.storage.Database;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import me.eren.azbans.util.SchedulerCompat;

public final class AZBansPlugin extends JavaPlugin {

    private PluginConfig config;
    private LangManager lang;
    private Database db;
    private PunishmentService punishments;
    private final Set<UUID> ipExempt = ConcurrentHashMap.newKeySet();
    private FreezeManager freeze;
    private TeleportManager teleports;
    private SyncService sync;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        me.eren.azbans.util.BannerArt.print(this);
        MetricsReporter.start(this, getConfig().getBoolean("metrics.enabled", true));
        FileConfiguration cfg = getConfig();
        this.config = PluginConfig.load(cfg, getLogger());
        this.lang = new LangManager(getDataFolder(), getLogger());

        String configuredServer = cfg.getString("network.server-name", "");
        String serverId = configuredServer == null || configuredServer.trim().isEmpty()
                ? me.eren.azbans.util.ServerIdentity.compute()
                : configuredServer.trim();

        String storageType = cfg.getString("storage.type", "sqlite");
        this.db = new Database(getLogger(), getDataFolder(), storageType,
                cfg.getString("storage.mysql.host", "localhost"),
                cfg.getInt("storage.mysql.port", 3306),
                cfg.getString("storage.mysql.database", "azbans"),
                cfg.getString("storage.mysql.username", "root"),
                cfg.getString("storage.mysql.password", ""),
                cfg.getInt("storage.mysql.pool-size", 4), serverId);
        try {
            db.init();
        } catch (IllegalStateException e) {
            getLogger().severe("AZBans could not start: database initialization failed. The plugin has been disabled.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PlayerKnowledgeService knowledge = new PlayerKnowledgeService(getLogger(), db);
        knowledge.loadAll();
        this.punishments = new PunishmentService(this, getLogger(), db, serverId);
        punishments.loadActive();
        this.freeze = new FreezeManager();
        this.teleports = new TeleportManager();

        for (String[] row : db.loadIpExempt()) {
            try {
                ipExempt.add(UUID.fromString(row[0]));
            } catch (IllegalArgumentException ignored) {
            }
        }

        WebhookService webhook = new WebhookService(getLogger(), config.discordEnabled, config.discordUrl, config.discordMessage);
        ScreenRenderer screens = new ScreenRenderer(lang, config, getLogger());
        me.eren.azbans.service.Templates templates = new me.eren.azbans.service.Templates(getDataFolder(), getLogger(),
                config.minDurationMillis, config.maxDurationMillis, config.reasonMaxLength, 30);

        Object rawSync = cfg.get("network.sync.enabled");
        String syncMode = rawSync == null ? "auto" : String.valueOf(rawSync).trim().toLowerCase(java.util.Locale.ROOT);

        if (syncMode.equals("true")) {
            syncMode = "on";
        } else if (syncMode.equals("false")) {
            syncMode = "off";
        }
        boolean sqliteStorage = !"mysql".equalsIgnoreCase(storageType);
        boolean syncEnabled = switch (syncMode) {
            case "on" -> true;
            case "off" -> false;
            default -> !sqliteStorage;
        };
        long syncInterval = Math.max(1, cfg.getLong("network.sync.interval-seconds", 5));
        if (syncEnabled) {
            if (sqliteStorage) {
                getLogger().warning("network.sync.enabled is 'on' but storage is sqlite: syncing with your own local file only. Use mysql for a real network.");
            }
            this.sync = new SyncService(this, getLogger(), db, punishments, screens, config.ipv6PrefixLength);
            this.sync.start(syncInterval);
        } else {
            getLogger().info("Network sync disabled (storage is sqlite or network.sync.enabled=off). Single-server mode.");
        }
        AZBansCommand command = new AZBansCommand(this, config, lang, screens, punishments, knowledge, db,
                freeze, teleports, templates, webhook, ipExempt);

        boolean paperCommands = false;
        try {
            Class.forName("io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents");
            getLifecycleManager().registerEventHandler(io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents.COMMANDS, event -> {
                event.registrar().register(command.buildAdmin(), "AZBans admin commands", java.util.List.of("ab"));
                for (com.mojang.brigadier.tree.LiteralCommandNode<io.papermc.paper.command.brigadier.CommandSourceStack> node : command.buildDirectCommands()) {
                    event.registrar().register(node, "AZBans command");
                }
            });
            paperCommands = true;
        } catch (Throwable ignored) {
            paperCommands = false;
        }
        if (!paperCommands) {
            BukkitCommandBridge.register(this, command);
        }

        getServer().getPluginManager().registerEvents(new LoginListener(this, config, lang, screens, punishments, knowledge, db, ipExempt), this);
        getServer().getPluginManager().registerEvents(new MuteListener(this, config, screens, punishments), this);
        getServer().getPluginManager().registerEvents(new FreezeListener(this, freeze), this);

        getServer().getServicesManager().register(AZBansApi.class, new AZBansApiImpl(punishments), this, ServicePriority.Normal);

        SchedulerCompat.runTimer(this, () -> {
            punishments.expireTick();
            db.supply(() -> {
                long cutoff = System.currentTimeMillis() - config.ipHistoryDays * 86_400_000L;
                db.purgeIpHistory(cutoff);
                return null;
            });
        }, 1200L, 1200L);

        getLogger().info("Network server id: " + serverId);
        getLogger().info("AZBans enabled (" + punishments.allActiveDirectBans().size() + " active bans, "
                + punishments.allActiveMutes().size() + " active mutes).");
    }

    @Override
    public void onDisable() {
        if (sync != null) {
            sync.stop();
        }
        MetricsReporter.shutdown();
        if (punishments != null) {
            try {
                db.executor().submit(() -> {
                }).get();
            } catch (Exception e) {
                getLogger().warning("Pending database work could not be flushed: " + e.getMessage());
            }
        }
        if (freeze != null) {
            freeze.clear();
        }
        if (teleports != null) {
            teleports.clear();
        }
        if (db != null) {
            db.close();
        }
        getLogger().info("AZBans disabled.");
    }
}
