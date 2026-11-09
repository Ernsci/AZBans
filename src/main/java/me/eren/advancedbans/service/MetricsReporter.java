package me.eren.advancedbans.service;

import me.eren.advancedbans.util.ServerIdentity;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

/**
 * Self-hosted usage metrics. Pings the license server with
 * {plugin, pluginVersion, mcVersion, fingerprint, players} on enable and
 * every 6 hours; the server counts distinct fingerprints per plugin.
 * Anonymous aggregate stats only, same spirit as bStats, no third party.
 */
public final class MetricsReporter {

    // Same hardcoded license server as the license client.
    private static final String METRICS_URL = "https://license-server-l6uh.onrender.com/api/metrics";
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final long PERIOD_SECONDS = 6 * 3600L;

    private static final AtomicReference<ScheduledExecutorService> EXECUTOR = new AtomicReference<>();

    private MetricsReporter() {
    }

    public static void start(Plugin plugin, boolean enabled) {
        Logger log = plugin.getLogger();
        if (!enabled) {
            log.info("Metrics disabled by config.");
            return;
        }
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "AdvancedBans-Metrics");
            t.setDaemon(true);
            return t;
        });
        EXECUTOR.set(executor);
        Runnable report = () -> send(plugin);
        executor.execute(report);
        executor.scheduleAtFixedRate(report, PERIOD_SECONDS, PERIOD_SECONDS, TimeUnit.SECONDS);
        log.info("Anonymous usage metrics enabled (self-hosted).");
    }

    /** Called from the plugin's onDisable so pings stop with the server. */
    public static void shutdown() {
        stop();
    }

    public static void stop() {
        ScheduledExecutorService executor = EXECUTOR.get();
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    private static void send(Plugin plugin) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
        String body = "{\"plugin\":\"" + esc(plugin.getPluginMeta().getName())
                + "\",\"pluginVersion\":\"" + esc(plugin.getPluginMeta().getVersion())
                + "\",\"mcVersion\":\"" + esc(Bukkit.getBukkitVersion())
                + "\",\"fingerprint\":\"" + ServerIdentity.compute()
                + "\",\"players\":" + Bukkit.getOnlinePlayers().size() + "}";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(METRICS_URL))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                plugin.getLogger().warning("Metrics ping failed: HTTP " + response.statusCode());
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Metrics ping failed: " + e.getMessage());
        }
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
