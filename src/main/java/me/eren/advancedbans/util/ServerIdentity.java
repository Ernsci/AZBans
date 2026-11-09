package me.eren.advancedbans.util;

import org.bukkit.Bukkit;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Stable per-server identity derived from the machine (no files on disk).
 * Shared by the license client (seat identity) and the metrics reporter
 * (anonymous server count).
 */
public final class ServerIdentity {

    private ServerIdentity() {
    }

    public static String compute() {
        String host = "";
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
        }
        var worlds = Bukkit.getWorlds();
        String worldId = worlds.isEmpty() ? "no-world" : worlds.get(0).getUID().toString();
        String ip = Bukkit.getServer().getIp();
        int port = Bukkit.getServer().getPort();
        String raw = host + "|" + ip + "|" + port + "|" + worldId;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (Exception e) {
            return raw;
        }
    }
}
