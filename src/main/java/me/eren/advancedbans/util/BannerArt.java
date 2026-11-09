package me.eren.advancedbans.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Prints the ASCII startup banner (plugin name in block letters + version).
 * Same pattern for every plugin: title from the plugin name, version from
 * plugin meta, "By: AzStudio" credit line.
 */
public final class BannerArt {

    private static final Map<Character, String[]> FONT = new LinkedHashMap<>();

    static {
        put('A', "111", "101", "111", "101", "101");
        put('B', "110", "101", "110", "101", "110");
        put('C', "011", "100", "100", "100", "011");
        put('D', "110", "101", "101", "101", "110");
        put('E', "111", "100", "110", "100", "111");
        put('F', "111", "100", "110", "100", "100");
        put('G', "011", "100", "101", "101", "011");
        put('H', "101", "101", "111", "101", "101");
        put('I', "011", "010", "010", "010", "011");
        put('J', "001", "001", "001", "101", "010");
        put('K', "101", "101", "110", "101", "101");
        put('L', "100", "100", "100", "100", "111");
        put('M', "101", "111", "101", "101", "101");
        put('N', "101", "111", "111", "101", "101");
        put('O', "111", "101", "101", "101", "111");
        put('P', "110", "101", "110", "100", "100");
        put('Q', "111", "101", "101", "110", "011");
        put('R', "110", "101", "110", "101", "101");
        put('S', "011", "100", "010", "001", "110");
        put('T', "111", "010", "010", "010", "010");
        put('U', "101", "101", "101", "101", "111");
        put('V', "101", "101", "101", "111", "010");
        put('W', "101", "101", "101", "111", "101");
        put('X', "101", "101", "010", "101", "101");
        put('Y', "101", "101", "010", "010", "010");
        put('Z', "111", "001", "010", "100", "111");
        put('0', "111", "101", "101", "101", "111");
        put('1', "010", "110", "010", "010", "111");
        put('2', "111", "001", "111", "100", "111");
        put('3', "111", "001", "111", "001", "111");
        put('4', "101", "101", "111", "001", "001");
        put('5', "111", "100", "111", "001", "111");
        put('6', "111", "100", "111", "101", "111");
        put('7', "111", "001", "010", "010", "010");
        put('8', "111", "101", "111", "101", "111");
        put('9', "111", "101", "111", "001", "111");
        put('-', "000", "000", "111", "000", "000");
        put('.', "000", "000", "000", "000", "010");
        put(' ', "00", "00", "00", "00", "00");
    }

    private BannerArt() {
    }

    private static void put(char c, String... rows) {
        FONT.put(c, rows);
    }

    public static void print(Plugin plugin) {
        String title = plugin.getPluginMeta().getName().toUpperCase();
        String version = plugin.getPluginMeta().getVersion();
        for (String line : render(title)) {
            Bukkit.getConsoleSender().sendMessage("§6§l" + line);
        }
        Bukkit.getConsoleSender().sendMessage("§7By: AzStudio - V " + version);
        Bukkit.getConsoleSender().sendMessage("");
    }

    static String[] render(String text) {
        String[] lines = new String[5];
        for (int r = 0; r < 5; r++) {
            StringBuilder sb = new StringBuilder();
            for (char c : text.toUpperCase().toCharArray()) {
                String[] glyph = FONT.getOrDefault(c, FONT.get(' '));
                sb.append(glyph[r].replace('1', '█').replace('0', ' ')).append(" ");
            }
            lines[r] = sb.toString().stripTrailing();
        }
        return lines;
    }
}
