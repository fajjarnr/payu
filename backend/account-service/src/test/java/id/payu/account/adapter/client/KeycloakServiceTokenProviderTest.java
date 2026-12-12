package id.payu.account.adapter.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Loop 178 pins (AUTH-CONVERTER-003): client-credentials token fetch with
 * caching (partner WalletSettlementAdapter pattern) — one HTTP call within
 * validity, refetch near expiry, fail-closed on missing access_token.
 */
class KeycloakServiceTokenProviderTest {

    private HttpServer server;
    private AtomicInteger tokenRequests;
    private AtomicReference<String> tokenBody;
    private KeycloakServiceTokenProvider provider;

    @BeforeEach
    void setUp() throws IOException {
        tokenRequests = new AtomicInteger();
        tokenBody = new AtomicReference<>("{\"access_token\":\"svc-token-1\",\"expires_in\":300}");
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/realms/payu/protocol/openid-connect/token", exchange -> {
            tokenRequests.incrementAndGet();
            byte[] body = tokenBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        provider = new KeycloakServiceTokenProvider(
                "http://localhost:" + server.getAddress().getPort(), "payu", "payu-backend", "test-secret");
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void bearerTokenFetchesOnceAndCachesWithinValidity() {
        assertThat(provider.bearerToken()).isEqualTo("svc-token-1");
        assertThat(provider.bearerToken()).isEqualTo("svc-token-1");
        assertThat(tokenRequests.get()).isEqualTo(1);
    }

    @Test
    void nearExpiryRefetches() {
        tokenBody.set("{\"access_token\":\"short-lived\",\"expires_in\":31}");
        assertThat(provider.bearerToken()).isEqualTo("short-lived");

        tokenBody.set("{\"access_token\":\"fresh\",\"expires_in\":300}");
        assertThat(provider.bearerToken()).isEqualTo("fresh");
        assertThat(tokenRequests.get()).isEqualTo(2);
    }

    @Test
    void missingAccessTokenFailsClosed() {
        tokenBody.set("{\"expires_in\":300}");

        assertThatThrownBy(provider::bearerToken)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("access_token");
    }
}
