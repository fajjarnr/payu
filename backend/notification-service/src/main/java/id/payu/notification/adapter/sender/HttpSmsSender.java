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
 * Generic HTTP SMS sender: POST {to,message} JSON to a configured provider URL
 * with an API key header. No vendor is hard-coded (none is proven in repo);
 * point NOTIFICATION_SMS_PROVIDER_URL/API_KEY at the chosen provider.
 * Empty config -> fail-closed (false), never log-only success.
 */
@ApplicationScoped
public class HttpSmsSender {

    private static final Logger LOG = Logger.getLogger(HttpSmsSender.class);

    @ConfigProperty(name = "payu.sms.provider-url")
    java.util.Optional<String> providerUrl;

    @ConfigProperty(name = "payu.sms.api-key")
    java.util.Optional<String> apiKey;

    public boolean send(Notification notification) {
        String url = providerUrl != null && providerUrl.isPresent() ? providerUrl.get() : null;
        String key = apiKey != null && apiKey.isPresent() ? apiKey.get() : null;
        if (url == null || url.isBlank() || key == null || key.isBlank()) {
            LOG.errorf("SMS not delivered: payu.sms.provider-url/api-key not configured — fail-closed");
            return false;
        }
        String to = notification.getRecipient() == null ? "" : notification.getRecipient().replaceAll("[^0-9+]", "");
        String body = "{\"to\":\"" + to + "\",\"message\":\""
                + jsonEscape(notification.getTitle() + " " + notification.getBody()) + "\"}";
        try {
            HttpResponse<String> resp = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(10))
                            .header("Authorization", "Bearer " + key)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                LOG.infof("SMS sent via HTTP provider to: %s", RecipientMasker.mask(notification.getRecipient()));
                return true;
            }
            LOG.errorf("SMS provider returned HTTP %d for %s", resp.statusCode(), RecipientMasker.mask(notification.getRecipient()));
            return false;
        } catch (Exception e) {
            LOG.errorf("SMS send failed: %s", e.getMessage());
            return false;
        }
    }

    private static String jsonEscape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
