package id.payu.notification.adapter.sender;

import com.sun.net.httpserver.HttpServer;
import id.payu.notification.domain.Notification;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fase 3: real HTTP calls for Telegram/FCM/WhatsApp/SMS senders.
 * Empty config must fail closed (return false) — never log-only success.
 */
class HttpSendersRealCallTest {

    private HttpServer server;
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            lastPath.set(ex.getRequestURI().getPath());
            lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(status.get(), resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() { server.stop(0); }

    private String base() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    private Notification n(String recipient) {
        Notification n = new Notification();
        n.setRecipient(recipient);
        n.setTitle("Halo");
        n.setBody("Isi pesan");
        n.setUserId("user-1");
        return n;
    }

    @Test
    void telegramSendsRealHttpCall() {
        TelegramSender s = new TelegramSender();
        s.botToken = Optional.of("TESTTOKEN");
        s.apiBaseUrl = base();
        assertThat(s.send(n("chat-42"))).isTrue();
        assertThat(lastPath.get()).contains("/botTESTTOKEN/sendMessage");
        assertThat(lastBody.get()).contains("\"chat_id\":\"chat-42\"").contains("Isi pesan");
    }

    @Test
    void telegramEmptyTokenFailsClosed() {
        TelegramSender s = new TelegramSender();
        s.botToken = Optional.empty();
        s.apiBaseUrl = base();
        assertThat(s.send(n("chat-42"))).isFalse();
    }

    @Test
    void telegramProviderErrorReturnsFalse() {
        status.set(500);
        TelegramSender s = new TelegramSender();
        s.botToken = Optional.of("TESTTOKEN");
        s.apiBaseUrl = base();
        assertThat(s.send(n("chat-42"))).isFalse();
    }

    @Test
    void fcmSendsRealHttpCallWithBearerToken() {
        FcmPushSender s = new FcmPushSender();
        s.projectId = Optional.of("proj-test");
        s.accessToken = Optional.of("ya29.test-token");
        s.apiBaseUrl = base();
        assertThat(s.send(n("device-token-xyz"))).isTrue();
        assertThat(lastPath.get()).contains("/v1/projects/proj-test/messages:send");
        assertThat(lastBody.get()).contains("device-token-xyz");
    }

    @Test
    void fcmMissingCredentialsFailClosed() {
        FcmPushSender s = new FcmPushSender();
        s.projectId = Optional.of("proj-test");
        s.accessToken = Optional.empty();
        s.apiBaseUrl = base();
        assertThat(s.send(n("device-token-xyz"))).isFalse();
    }

    @Test
    void whatsappSendsMetaCloudApiCall() {
        WhatsAppSender s = new WhatsAppSender();
        s.accessToken = Optional.of("WA-TOKEN");
        s.phoneNumberId = Optional.of("1234567890");
        s.apiBaseUrl = base();
        assertThat(s.send(n("+6281234567890"))).isTrue();
        assertThat(lastPath.get()).contains("/1234567890/messages");
        assertThat(lastBody.get()).contains("6281234567890").contains("text");
    }

    @Test
    void whatsappEmptyConfigFailsClosed() {
        WhatsAppSender s = new WhatsAppSender();
        s.accessToken = Optional.empty();
        s.phoneNumberId = Optional.empty();
        s.apiBaseUrl = base();
        assertThat(s.send(n("+6281234567890"))).isFalse();
    }

    @Test
    void httpSmsSendsGenericProviderCall() {
        HttpSmsSender s = new HttpSmsSender();
        s.providerUrl = Optional.of(base() + "/sms");
        s.apiKey = Optional.of("SMSKEY");
        assertThat(s.send(n("+6281234567890"))).isTrue();
        assertThat(lastPath.get()).isEqualTo("/sms");
        assertThat(lastBody.get()).contains("6281234567890");
    }

    @Test
    void httpSmsEmptyConfigFailsClosed() {
        HttpSmsSender s = new HttpSmsSender();
        s.providerUrl = Optional.empty();
        s.apiKey = Optional.empty();
        assertThat(s.send(n("+6281234567890"))).isFalse();
    }
}
