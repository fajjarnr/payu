package id.payu.partner.adapter.client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WalletSettlementAdapterTest {

    private HttpServer server;
    private AtomicBoolean walletCallsUseServiceToken;
    private AtomicInteger tokenRequests;
    private AtomicInteger reserveCalls;
    private AtomicInteger commitCalls;
    private AtomicInteger creditCalls;
    private AtomicInteger transferCalls;
    private java.util.concurrent.atomic.AtomicReference<String> capturedIdempotencyKeys;

    @BeforeEach
    void setUp() throws IOException {
        walletCallsUseServiceToken = new AtomicBoolean(true);
        tokenRequests = new AtomicInteger();
        reserveCalls = new AtomicInteger();
        commitCalls = new AtomicInteger();
        creditCalls = new AtomicInteger();
        transferCalls = new AtomicInteger();
        capturedIdempotencyKeys = new java.util.concurrent.atomic.AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/realms/payu/protocol/openid-connect/token", exchange -> {
            tokenRequests.incrementAndGet();
            respond(exchange, 200, "{\"access_token\":\"service-token\",\"expires_in\":300}");
        });
        server.createContext("/api/v1/wallets/ACC-001/reserve", exchange -> {
            reserveCalls.incrementAndGet();
            this.checkServiceToken(exchange);
        });
        server.createContext("/api/v1/wallets/reservations/res-1/commit", exchange -> {
            commitCalls.incrementAndGet();
            this.checkServiceToken(exchange);
        });
        server.createContext("/api/v1/wallets/ACC-002/credit", exchange -> {
            creditCalls.incrementAndGet();
            this.checkServiceToken(exchange);
        });
        server.createContext("/api/v1/wallets/transfer", exchange -> {
            transferCalls.incrementAndGet();
            capturedIdempotencyKeys.set(exchange.getRequestHeaders().getFirst("X-Idempotency-Key"));
            this.checkServiceToken(exchange);
        });
        server.createContext("/api/v1/wallets/transfer/reverse", exchange -> {
            capturedIdempotencyKeys.set(exchange.getRequestHeaders().getFirst("X-Idempotency-Key"));
            this.checkServiceToken(exchange);
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void settlesWithPlatformTokenAndCachesItAcrossWalletCalls() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        WalletSettlementAdapter adapter = new WalletSettlementAdapter(
                baseUrl,
                baseUrl,
                "payu",
                "payu-backend",
                "backend-secret");

        adapter.settle("ACC-001", "ACC-002", java.math.BigDecimal.ONE, "IDR", "snap-ref-1");

        assertTrue(walletCallsUseServiceToken.get());
        assertEquals(1, tokenRequests.get());
    }

    @Test
    void settleIsSingleAtomicTransferCall() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        WalletSettlementAdapter adapter = new WalletSettlementAdapter(
                baseUrl, baseUrl, "payu", "payu-backend", "backend-secret");

        adapter.settle("ACC-001", "ACC-002", java.math.BigDecimal.ONE, "IDR", "snap-ref-2");

        assertEquals(1, transferCalls.get());
        assertEquals(0, reserveCalls.get());
        assertEquals(0, commitCalls.get());
        assertEquals(0, creditCalls.get());
    }

    @Test
    void reversesWithPlatformToken() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        WalletSettlementAdapter adapter = new WalletSettlementAdapter(
                baseUrl, baseUrl, "payu", "payu-backend", "backend-secret");

        adapter.reverse("ACC-001", "ACC-002", java.math.BigDecimal.ONE, "IDR",
                UUID.randomUUID(), "refund");

        assertTrue(walletCallsUseServiceToken.get());
        assertEquals(1, tokenRequests.get());
    }

    @Test
    void idempotencyKeyIsDeterministicUuidPerReference() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        WalletSettlementAdapter adapter = new WalletSettlementAdapter(
                baseUrl, baseUrl, "payu", "payu-backend", "backend-secret");

        adapter.settle("ACC-001", "ACC-002", java.math.BigDecimal.ONE, "IDR", "snap-ref-44");
        String firstKey = capturedIdempotencyKeys.get();
        adapter.settle("ACC-001", "ACC-002", java.math.BigDecimal.ONE, "IDR", "snap-ref-44");
        String retryKey = capturedIdempotencyKeys.get();
        adapter.settle("ACC-001", "ACC-002", java.math.BigDecimal.ONE, "IDR", "snap-ref-45");
        String otherKey = capturedIdempotencyKeys.get();
        UUID refundId = UUID.randomUUID();
        adapter.reverse("ACC-001", "ACC-002", java.math.BigDecimal.ONE, "IDR", refundId, "refund");
        String refundKey = capturedIdempotencyKeys.get();

        var uuidShape = java.util.regex.Pattern.compile(
                "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
        assertTrue(uuidShape.matcher(firstKey).matches(), "transfer key must be UUID-shaped: " + firstKey);
        assertEquals(firstKey, retryKey, "same reference must reuse the same key");
        assertTrue(!firstKey.equals(otherKey), "different reference must derive a different key");
        assertTrue(uuidShape.matcher(refundKey).matches(), "refund key must be UUID-shaped: " + refundKey);
        adapter.settle("ACC-001", "ACC-002", java.math.BigDecimal.ONE, "IDR", refundId.toString());
        String transferSameIdKey = capturedIdempotencyKeys.get();
        assertTrue(!refundKey.equals(transferSameIdKey),
                "same identifier across transfer/refund domains must derive different keys");
        assertTrue(!firstKey.equals(refundKey), "transfer and refund domains must not collide");
    }

    private void checkServiceToken(HttpExchange exchange) throws IOException {
        walletCallsUseServiceToken.set(
                "Bearer service-token".equals(exchange.getRequestHeaders().getFirst("Authorization")));
        respond(exchange, 200, "{}");
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, response.length);
        try (var output = exchange.getResponseBody()) {
            output.write(response);
        }
    }
}
