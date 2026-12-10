package id.payu.notification.adapter.sender;

import id.payu.notification.domain.Notification;
import id.payu.notification.domain.RecipientMasker;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * FCM HTTP v1 push sender (ADR-0027): POST {base}/v1/projects/{project}/messages:send
 * with OAuth2 bearer token from config (NOTIFICATION_FCM_ACCESS_TOKEN).
 * Limitation: token is a plain config value (operator refreshes via Vault/ESO);
 * google-auth service-account flow is a follow-up when credentials land.
 * Empty project/token -> fail-closed (false), never log-only success.
 */
@ApplicationScoped
public class FcmPushSender {

    private static final Logger LOG = Logger.getLogger(FcmPushSender.class);

    @ConfigProperty(name = "payu.fcm.project-id")
    java.util.Optional<String> projectId;

    @ConfigProperty(name = "payu.fcm.access-token")
    java.util.Optional<String> accessToken;

    @ConfigProperty(name = "payu.fcm.api-base-url", defaultValue = "https://fcm.googleapis.com")
    String apiBaseUrl = "https://fcm.googleapis.com";

    public boolean send(Notification notification) {
        String pid = projectId != null && projectId.isPresent() ? projectId.get() : null;
        String token = accessToken != null && accessToken.isPresent() ? accessToken.get() : null;
        if (pid == null || pid.isBlank() || "not-configured".equals(pid)
                || token == null || token.isBlank() || "not-configured".equals(token)) {
            LOG.errorf("FCM not delivered: payu.fcm.project-id/access-token not configured — fail-closed");
            return false;
        }
        String body = "{\"message\":{\"token\":\"" + jsonEscape(notification.getRecipient())
                + "\",\"notification\":{\"title\":\"" + jsonEscape(notification.getTitle())
                + "\",\"body\":\"" + jsonEscape(notification.getBody()) + "\"}}}";
        try {
            HttpResponse<String> resp = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create(apiBaseUrl + "/v1/projects/" + pid + "/messages:send"))
                            .timeout(Duration.ofSeconds(10))
                            .header("Authorization", "Bearer " + token)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                LOG.infof("FCM push sent to: %s", RecipientMasker.mask(notification.getRecipient()));
                return true;
            }
            LOG.errorf("FCM provider returned HTTP %d for %s", resp.statusCode(), RecipientMasker.mask(notification.getRecipient()));
            return false;
        } catch (Exception e) {
            LOG.errorf("FCM send failed: %s", e.getMessage());
            return false;
        }
    }

    private static String jsonEscape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
