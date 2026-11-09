package me.eren.advancedbans.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

public final class WebhookService {

    private final Logger log;
    private final boolean enabled;
    private final String url;
    private final String template;
    private final HttpClient client;

    public WebhookService(Logger log, boolean enabled, String url, String template) {
        this.log = log;
        this.enabled = enabled;
        this.url = url;
        this.template = template;
        this.client = HttpClient.newHttpClient();
    }

    public void send(String player, String staff, String type, String reason, String id, String duration) {
        if (!enabled || url == null || url.isBlank()) {
            return;
        }
        String content = template.replace("<player>", player).replace("<staff>", staff)
                .replace("<type>", type).replace("<reason>", reason).replace("<id>", id)
                .replace("<duration>", duration);
        String payload = "{\"content\":" + jsonQuote(content) + "}";
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            CompletableFuture<HttpResponse<String>> future =
                    client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            future.whenComplete((resp, err) -> {
                if (err != null) {
                    log.warning("Discord webhook failed: " + err.getMessage());
                } else if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    log.warning("Discord webhook returned HTTP " + resp.statusCode());
                }
            });
        } catch (Throwable e) {
            log.warning("Discord webhook failed: " + e.getMessage());
        }
    }

    private static String jsonQuote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append("\"");
        return sb.toString();
    }
}
