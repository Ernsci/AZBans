package me.eren.advancedbans.license;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.logging.Logger;

/**
 * Validates the plugin's license against the license server.
 * Server URL and public key are hardcoded. The license key comes from
 * config.yml (license-key); if that is blank, the key baked in at build time
 * per customer (Gradle property: -PlicenseKey=...) is used.
 * No token/fingerprint files. First boot fails open when the server is
 * unreachable; a later check disables the plugin on confirmed failure.
 */
public final class LicenseClient {

    // Hardcoded license server URL. Same value in every plugin.
    private static final String LICENSE_SERVER_URL = "https://license-server-l6uh.onrender.com";
    private static final String EMBEDDED_PUBLIC_KEY =
            "MCowBQYDK2VwAyEAApxnSuxSpKDCVhYxdC0TK79b+jYeYQd/miTnA5LNqGo=";
    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    private static final long RECHECK_PERIOD_TICKS = 43200L; // 6 hours

    private final Plugin plugin;
    private final Logger log;
    private final HttpClient http;
    private final String fingerprint;

    public LicenseClient(Plugin plugin) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
        this.fingerprint = computeFingerprint();
    }

    public record ValidationResult(boolean valid, boolean confirmed, String error, JsonObject payload, String signature, String payloadJson) {
        ValidationResult(boolean valid, boolean confirmed, String error, JsonObject payload, String signature) {
            this(valid, confirmed, error, payload, signature, null);
        }
    }

    private static String computeFingerprint() {
        return me.eren.advancedbans.util.ServerIdentity.compute();
    }

    /** Config license-key wins; blank config falls back to the build-time baked key. */
    private String resolveKey() {
        String fromConfig = plugin.getConfig().getString("license-key", "").trim();
        if (!fromConfig.isEmpty()) {
            return fromConfig;
        }
        return LicenseConfig.LICENSE_KEY.trim();
    }

    private boolean noUsableKey(String key) {
        return key.isEmpty() || key.startsWith("CHANGE-ME");
    }

    /** Blocking license check. Call from the main thread during onEnable (bounded by TIMEOUT). */
    public boolean validateOrDisable() {
        String key = resolveKey();
        if (noUsableKey(key)) {
            log.severe("No license key found. Set license-key in config.yml or rebuild with -PlicenseKey=<key>. Disabling AdvancedBans.");
            return false;
        }
        ValidationResult result = fetchValidation(key);
        if (result.valid() && verify(result.payloadJson(), result.payload(), result.signature())) {
            log.info("License validated (plan: "
                    + result.payload().get("plan").getAsString() + ")");
            return true;
        }
        if (result.confirmed()) {
            log.severe("License invalid: " + result.error() + ". Disabling AdvancedBans.");
            return false;
        }
        log.warning("License server unreachable (" + result.error() + "); starting allowed. Will re-check periodically.");
        return true;
    }

    public void startPeriodicRevalidation() {
        plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            String key = resolveKey();
            if (noUsableKey(key)) {
                return;
            }
            ValidationResult result = fetchValidation(key);
            if (!result.valid() && result.confirmed()) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    log.severe("License invalid: " + result.error() + ". Disabling AdvancedBans.");
                    plugin.getServer().getPluginManager().disablePlugin(plugin);
                });
            }
        }, RECHECK_PERIOD_TICKS, RECHECK_PERIOD_TICKS);
    }

    private ValidationResult fetchValidation(String key) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(LICENSE_SERVER_URL + "/api/validate"))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(validateBody(key)))
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) {
                log.warning("License server returned an empty response (HTTP " + response.statusCode() + ")");
            }
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            if (!json.has("valid")) {
                log.warning("License server response body: " + truncate(body, 400));
                return new ValidationResult(false, true, "malformed response (HTTP " + response.statusCode() + ")", null, null);
            }
            if (!json.get("valid").getAsBoolean()) {
                String error = json.has("error") && !json.get("error").isJsonNull() ? json.get("error").getAsString() : "unknown";
                if (error.isBlank()) {
                    // Never let the real reason vanish: dump the raw body for debugging.
                    log.warning("License rejected with an empty error field. Raw response (HTTP " + response.statusCode() + "): " + truncate(body, 400));
                    error = "rejected (see raw response in the log above)";
                }
                return new ValidationResult(false, true, error, null, null);
            }
            // Verify against the payload's exact bytes as received, not a re-serialization.
            // Gson preserves field order, so the nested payload re-serializes identically.
            String payloadJson = json.getAsJsonObject("payload").toString();
            return new ValidationResult(true, true, "", json.getAsJsonObject("payload"), json.get("signature").getAsString(), payloadJson);
        } catch (Exception e) {
            log.warning("License request failed: " + e.getMessage());
            return new ValidationResult(false, false, e.getMessage(), null, null);
        }
    }

    private static String truncate(String body, int limit) {
        String oneLine = body.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= limit ? oneLine : oneLine.substring(0, limit) + "…";
    }

    private String validateBody(String key) {
        String host = "";
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
        }
        JsonObject body = new JsonObject();
        body.addProperty("licenseKey", key);
        body.addProperty("plugin", "AdvancedBans");
        body.addProperty("pluginVersion", plugin.getDescription().getVersion());
        body.addProperty("mcVersion", Bukkit.getBukkitVersion());
        body.addProperty("fingerprint", fingerprint);
        body.addProperty("host", host);
        return body.toString();
    }



    private boolean verify(String payloadJson, JsonObject payload, String signature) {
        try {
            if (payload == null || payloadJson == null || signature == null) {
                log.warning("License payload or signature is missing.");
                return false;
            }
            String payloadFingerprint = payload.get("fingerprint").getAsString();
            if (!fingerprint.equals(payloadFingerprint)) {
                log.warning("License fingerprint mismatch: this server computes '" + fingerprint
                        + "' but the license is bound to '" + payloadFingerprint
                        + "'. Reset the seat binding on the license admin dashboard (or mint a fresh key for this server) and try again.");
                return false;
            }

            PublicKey key = KeyFactory.getInstance("Ed25519")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(EMBEDDED_PUBLIC_KEY)));
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(key);
            verifier.update(payloadJson.getBytes(StandardCharsets.UTF_8));
            boolean ok = verifier.verify(Base64.getDecoder().decode(signature));
            if (!ok) {
                log.warning("License signature verification failed (signature does not match the payload).");
            }
            return ok;
        } catch (Exception e) {
            log.warning("License signature verification failed: " + e.getMessage());
            return false;
        }
    }
}
