package id.payu.portal.application.service;

import id.payu.portal.config.PortalConfig;
import id.payu.portal.interfaces.dto.ServiceStatusResponse;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fase 5C: public-safe service status aggregation.
 *
 * <p>Service list comes from the existing {@link PortalConfig} registry (the
 * same source the OpenAPI aggregation uses) — no hardcoded list. Health is
 * probed at {@code <service url>/q/health} with a short per-service timeout,
 * in parallel, and cached for a short TTL. A failing service never fails the
 * whole snapshot: it is reported as {@code down} (or {@code unknown} when its
 * configured URL is malformed). The response contains only name/status/
 * timestamp — internal URLs, hosts and exception details never leave here.
 *
 * <p>v1 = current status only. Historical uptime (30/90d) from Prometheus is
 * NOT included: the portal has no Prometheus query configuration today, and
 * inventing figures would be worse than stating current status plainly.
 */
@ApplicationScoped
public class StatusService {

    static final String DISCLAIMER =
            "Current status only (v1) — no historical uptime / SLA figures are published here.";

    private final PortalConfig config;
    private final HttpClient httpClient;
    private final Duration cacheTtl;
    private final Duration healthTimeout;

    private ServiceStatusResponse cached;
    private Instant cachedAt;

    @Inject
    StatusService(PortalConfig config,
                  @ConfigProperty(name = "portal.status.cache-ttl", defaultValue = "30s") Duration cacheTtl) {
        this(config, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build(),
                cacheTtl, Duration.ofSeconds(2));
    }

    // Visible for testing
    StatusService(PortalConfig config, HttpClient httpClient, Duration cacheTtl, Duration healthTimeout) {
        this.config = config;
        this.httpClient = httpClient;
        this.cacheTtl = cacheTtl;
        this.healthTimeout = healthTimeout;
    }

    public synchronized ServiceStatusResponse snapshot() {
        if (cached != null && cachedAt != null && Instant.now().isBefore(cachedAt.plus(cacheTtl))) {
            return cached;
        }
        List<PortalConfig.ServiceConfig> services = new ArrayList<>(config.services().values());
        Instant probedAt = Instant.now();

        List<ServiceStatusResponse.ServiceStatus> statuses;
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<ServiceStatusResponse.ServiceStatus>> futures = services.stream()
                    .map(s -> CompletableFuture.supplyAsync(() -> probe(s, probedAt), executor))
                    .toList();
            statuses = new ArrayList<>(futures.stream().map(CompletableFuture::join).toList());
        }
        statuses.sort((a, b) -> a.name().compareTo(b.name()));

        cached = new ServiceStatusResponse(probedAt.toString(), DISCLAIMER, statuses);
        cachedAt = probedAt;
        return cached;
    }

    private ServiceStatusResponse.ServiceStatus probe(PortalConfig.ServiceConfig service, Instant probedAt) {
        String name = service.name();
        String status;
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(service.url() + "/q/health"))
                    .timeout(healthTimeout)
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            status = response.statusCode() == 200 ? "up" : "down";
        } catch (IllegalArgumentException e) {
            // Malformed configured URL — classification problem, not an outage signal.
            Log.warnf("Status probe skipped for %s: malformed health URL", name);
            status = "unknown";
        } catch (Exception e) {
            Log.warnf("Status probe failed for %s: %s", name, e.getMessage());
            status = "down";
        }
        return new ServiceStatusResponse.ServiceStatus(name, status, probedAt.toString());
    }

    /** Minimal server-rendered page from the same snapshot as {@code GET /status}. */
    public String renderHtml() {
        ServiceStatusResponse snapshot = snapshot();
        StringBuilder rows = new StringBuilder();
        for (ServiceStatusResponse.ServiceStatus s : snapshot.services()) {
            rows.append("<tr><td>").append(escapeHtml(s.name()))
                    .append("</td><td class=\"st-").append(escapeHtml(s.status())).append("\">")
                    .append(escapeHtml(s.status()))
                    .append("</td><td>").append(escapeHtml(s.timestamp()))
                    .append("</td></tr>\n");
        }
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta http-equiv="refresh" content="60">
                <title>PayU Service Status</title>
                <style>
                  body { font-family: system-ui, sans-serif; margin: 2rem; color: #111; }
                  table { border-collapse: collapse; }
                  th, td { border: 1px solid #ccc; padding: 0.4rem 0.8rem; text-align: left; }
                  .st-up { color: #067d2e; font-weight: 600; }
                  .st-down { color: #b3261e; font-weight: 600; }
                  .st-unknown { color: #8a6d00; font-weight: 600; }
                </style>
                </head>
                <body>
                <h1>PayU Service Status</h1>
                <p>Generated: %s</p>
                <p>%s</p>
                <table>
                <thead><tr><th>Service</th><th>Status</th><th>Checked at (UTC)</th></tr></thead>
                <tbody>
                %s</tbody>
                </table>
                </body>
                </html>
                """.formatted(escapeHtml(snapshot.generatedAt()), escapeHtml(snapshot.disclaimer()), rows);
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
