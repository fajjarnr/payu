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
 * WhatsApp sender via Meta Cloud API (graph.facebook.com) — generic HTTP, no SDK.
 * Config: NOTIFICATION_WHATSAPP_ACCESS_TOKEN / NOTIFICATION_WHATSAPP_PHONE_NUMBER_ID
 * (payu.whatsapp.* properties, env-backed). Empty config -> fail-closed (false),
 * never log-only success. Plain-text messages only; templates are a follow-up.
 */
@ApplicationScoped
public class WhatsAppSender {

    private static final Logger LOG = Logger.getLogger(WhatsAppSender.class);

    @ConfigProperty(name = "payu.whatsapp.access-token")
    java.util.Optional<String> accessToken;

    @ConfigProperty(name = "payu.whatsapp.phone-number-id")
    java.util.Optional<String> phoneNumberId;

    @ConfigProperty(name = "payu.whatsapp.api-base-url", defaultValue = "https://graph.facebook.com/v21.0")
    String apiBaseUrl = "https://graph.facebook.com/v21.0";

    public boolean send(Notification notification) {
        String token = accessToken != null && accessToken.isPresent() ? accessToken.get() : null;
        String phoneId = phoneNumberId != null && phoneNumberId.isPresent() ? phoneNumberId.get() : null;
        if (token == null || token.isBlank() || phoneId == null || phoneId.isBlank()) {
            LOG.errorf("WhatsApp not delivered: payu.whatsapp.access-token/phone-number-id not configured — fail-closed");
            return false;
        }
        String to = notification.getRecipient() == null ? "" : notification.getRecipient().replaceAll("[^0-9]", "");
        String body = "{\"messaging_product\":\"whatsapp\",\"recipient_type\":\"individual\","
                + "\"to\":\"" + to + "\",\"type\":\"text\","
                + "\"text\":{\"body\":\"" + jsonEscape(notification.getTitle() + "\n" + notification.getBody()) + "\"}}";
        try {
            HttpResponse<String> resp = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create(apiBaseUrl + "/" + phoneId + "/messages"))
                            .timeout(Duration.ofSeconds(10))
                            .header("Authorization", "Bearer " + token)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                LOG.infof("WhatsApp sent to: %s", RecipientMasker.mask(notification.getRecipient()));
                return true;
            }
            LOG.errorf("WhatsApp provider returned HTTP %d for %s", resp.statusCode(), RecipientMasker.mask(notification.getRecipient()));
            return false;
        } catch (Exception e) {
            LOG.errorf("WhatsApp send failed: %s", e.getMessage());
            return false;
        }
    }

    private static String jsonEscape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
