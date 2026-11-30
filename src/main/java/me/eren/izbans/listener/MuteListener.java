package me.eren.izbans.listener;

import me.eren.izbans.config.PluginConfig;
import me.eren.izbans.model.Punishment;
import me.eren.izbans.screens.ScreenRenderer;
import me.eren.izbans.service.PunishmentService;
import me.eren.izbans.util.SchedulerCompat;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

public final class MuteListener implements Listener {

    private final Plugin plugin;
    private final PluginConfig config;
    private final ScreenRenderer screens;
    private final PunishmentService punishments;

    public MuteListener(Plugin plugin, PluginConfig config, ScreenRenderer screens, PunishmentService punishments) {
        this.plugin = plugin;
        this.config = config;
        this.screens = screens;
        this.punishments = punishments;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        Punishment mute = punishments.activeMute(player.getUniqueId());
        if (mute == null) {
            return;
        }
        event.setCancelled(true);
        SchedulerCompat.runGlobal(plugin, () -> player.sendMessage(
                screens.kickComponent("mute-chat", mute, player.getName(), false)));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        Punishment mute = punishments.activeMute(player.getUniqueId());
        if (mute == null) {
            return;
        }
        String message = event.getMessage();
        if (!message.startsWith("/")) {
            return;
        }
        String command = message.substring(1).split("\\s+")[0].toLowerCase();
        if (!config.muteBlockedCommands.contains(command)) {
            return;
        }
        event.setCancelled(true);
        player.sendMessage(screens.kickComponent("mute-command", mute, player.getName(), false));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (punishments.activeMute(uuid) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBookEdit(PlayerEditBookEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (punishments.activeMute(uuid) != null) {
            event.setCancelled(true);
        }
    }
}
