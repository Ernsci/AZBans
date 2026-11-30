package me.eren.azbans.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collections;
import java.util.List;

public final class BukkitCommandBridge implements CommandExecutor, TabCompleter {

    private final AZBansCommand command;

    private BukkitCommandBridge(AZBansCommand command) {
        this.command = command;
    }

    public static void register(JavaPlugin plugin, AZBansCommand command) {
        BukkitCommandBridge bridge = new BukkitCommandBridge(command);
        String[] names = {"azbans","tempban","permban","tempmute","unban","unmute","kick","warn","check","history","alts","banlist","mutelist","note","freeze","tp","tphere","tpback"};
        for (String name : names) {
            PluginCommand pc = plugin.getCommand(name);
            if (pc != null) {
                pc.setExecutor(bridge);
                pc.setTabCompleter(bridge);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        return command.handleBukkit(sender, cmd.getName().toLowerCase(), args);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = command.tabBukkit(sender, cmd.getName().toLowerCase(), args);
        return out == null ? Collections.emptyList() : out;
    }
}
