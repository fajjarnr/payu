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
 * Telegram Bot API sender (ADR-0027): POST {base}/bot{token}/sendMessage with
 * recipient as chat_id. Config: NOTIFICATION_TELEGRAM_BOT_TOKEN (payu.telegram.*).
 * Empty token -> fail-closed (false), never log-only success.
 */
@ApplicationScoped
public class TelegramSender {

    private static final Logger LOG = Logger.getLogger(TelegramSender.class);

    @ConfigProperty(name = "payu.telegram.bot-token")
    java.util.Optional<String> botToken;

    @ConfigProperty(name = "payu.telegram.api-base-url", defaultValue = "https://api.telegram.org")
    String apiBaseUrl = "https://api.telegram.org";

    public boolean send(Notification notification) {
        String token = botToken != null && botToken.isPresent() ? botToken.get() : null;
        if (token == null || token.isBlank() || "not-configured".equals(token)) {
            LOG.errorf("Telegram not delivered: payu.telegram.bot-token not configured — fail-closed");
            return false;
        }
        String body = "{\"chat_id\":\"" + jsonEscape(notification.getRecipient()) + "\",\"text\":\""
                + jsonEscape(notification.getTitle() + "\n" + notification.getBody()) + "\"}";
        try {
            HttpResponse<String> resp = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create(apiBaseUrl + "/bot" + token + "/sendMessage"))
                            .timeout(Duration.ofSeconds(10))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                LOG.infof("Telegram sent to: %s", RecipientMasker.mask(notification.getRecipient()));
                return true;
            }
            LOG.errorf("Telegram provider returned HTTP %d for %s", resp.statusCode(), RecipientMasker.mask(notification.getRecipient()));
            return false;
        } catch (Exception e) {
            LOG.errorf("Telegram send failed: %s", e.getMessage());
            return false;
        }
    }

    private static String jsonEscape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
