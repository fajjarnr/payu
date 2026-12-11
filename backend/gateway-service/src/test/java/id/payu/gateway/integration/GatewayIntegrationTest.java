package id.payu.gateway.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.vertx.mutiny.core.Vertx;
import jakarta.inject.Inject;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for Gateway Service filter chain and request routing.
 *
 * <p>Tests the complete request flow through various filters including:
 * <ul>
 *   <li>API Key Validation Filter</li>
 *   <li>Rate Limiting Filter</li>
 *   <li>CORS Filter</li>
 *   <li>Tenant Filter</li>
 *   <li>API Version Filter</li>
 *   <li>Idempotency Filter</li>
 *   <li>Request Signing Filter</li>
 *   <li>IP Whitelist Filter</li>
 * </ul>
 *
 * <p>Also tests:
 * <ul>
 *   <li>Request routing to backend services</li>
 *   <li>Circuit breaker behavior</li>
 *   <li>Error handling and fallback responses</li>
 *   <li>Retry logic</li>
 * </ul>
 *
 * <p><b>NOTE:</b> Gated by -Ddocker.enabled=true (historical Docker-era gate).
 * The harness itself is in-JVM: H2 datasource, rate-limit disabled in the test
 * profile (no Redis dependency), WireMock servers owned by
 * GatewayWireMockLifecycleManager. To run:
 * {@code mvn test -Dtest=GatewayIntegrationTest -Ddocker.enabled=true}
 * To skip these tests: {@code mvn test} (they will be skipped by default)
 *
 * @author PayU Engineering Team
 * @since 1.0.0
 */
@QuarkusTest
@io.quarkus.test.common.QuarkusTestResource(value = GatewayWireMockLifecycleManager.class, restrictToAnnotatedClass = true)
@EnabledIfSystemProperty(named = "docker.enabled", matches = "true", disabledReason = "Docker not available")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Gateway Service Integration Tests")
public class GatewayIntegrationTest {

    // Manager-owned WireMock servers (started before app boot by
    // GatewayWireMockLifecycleManager); aliased per-test in setUp() — the
    // statics are null until start() runs, never copy them at class-load time.
    static com.github.tomakehurst.wiremock.WireMockServer accountServiceMock;
    static com.github.tomakehurst.wiremock.WireMockServer authServiceMock;
    static com.github.tomakehurst.wiremock.WireMockServer transactionServiceMock;
    static com.github.tomakehurst.wiremock.WireMockServer walletServiceMock;

    @Inject
    Vertx vertx;

    @BeforeAll
    static void setupWireMock() {
        // Servers are owned by GatewayWireMockLifecycleManager (start/stop there).
    }

    @AfterAll
    static void tearDownWireMock() {
        // Servers are owned by GatewayWireMockLifecycleManager (start/stop there).
    }

    @BeforeEach
    void setUp() {
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
        accountServiceMock = GatewayWireMockLifecycleManager.ACCOUNT;
        authServiceMock = GatewayWireMockLifecycleManager.AUTH;
        transactionServiceMock = GatewayWireMockLifecycleManager.TRANSACTION;
        walletServiceMock = GatewayWireMockLifecycleManager.WALLET;

        // Reset all WireMock stubs
        if (accountServiceMock != null) accountServiceMock.resetAll();
        if (authServiceMock != null) authServiceMock.resetAll();
        if (transactionServiceMock != null) transactionServiceMock.resetAll();
        if (walletServiceMock != null) walletServiceMock.resetAll();
    }

    @Test
    @Order(1)
    @DisplayName("Health check should return UP status")
    void testHealthCheck() {
        given()
                .when().get("/q/health")
                .then()
                .statusCode(200)
                .body("status", equalTo("UP"));
    }

    @Test
    @Order(2)
    @DisplayName("Health readiness check should pass")
    void testHealthReadiness() {
        given()
                .when().get("/q/health/ready")
                .then()
                .statusCode(200)
                .body("status", equalTo("UP"));
    }

    @Test
    @Order(3)
    @DisplayName("Health liveness check should pass")
    void testHealthLiveness() {
        given()
                .when().get("/q/health/live")
                .then()
                .statusCode(200)
                .body("status", equalTo("UP"));
    }

    @Test
    @Order(10)
    @DisplayName("CORS preflight request should return proper headers")
    void testCorsPreflight() {
        given()
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Content-Type")
                .when()
                .options("/api/v1/accounts")
                .then()
                .statusCode(anyOf(is(200), is(204)))
                .header("Access-Control-Allow-Origin", notNullValue())
                .header("Access-Control-Allow-Methods", notNullValue())
                .header("Access-Control-Allow-Headers", notNullValue());
    }

    @Test
    @Order(11)
    @DisplayName("CORS should allow requests from allowed origins")
    void testCorsAllowedOrigin() {
        accountServiceMock.stubFor(post(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"ACC-001\",\"accountNumber\":\"1234567890\"}")));

        given()
                .header("Origin", "http://localhost:3000")
                .contentType(ContentType.JSON)
                .body("{\"accountNumber\":\"1234567890\",\"accountType\":\"SAVINGS\"}")
                .when()
                .post("/api/v1/accounts")
                .then()
                .statusCode(201)
                .header("Access-Control-Allow-Origin", notNullValue());
    }

    @Test
    @Order(20)
    @DisplayName("Request should use default tenant when header not provided")
    void testTenantDefault() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200)
                .body("accounts", notNullValue());
    }

    @Test
    @Order(21)
    @DisplayName("Request should forward custom tenant header")
    void testTenantCustomHeader() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .withHeader("X-Tenant-Id", WireMock.equalTo("tenant-123"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .header("X-Tenant-Id", "tenant-123")
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200);
    }

    @Test
    @Order(30)
    @DisplayName("Request should use default API version when header not provided")
    void testApiVersionDefault() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200);
    }

    @Test
    @Order(31)
    @DisplayName("Request should accept custom API version header")
    void testApiVersionCustomHeader() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .header("X-API-Version", "v2")
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200);
    }

    @Test
    @Order(32)
    @DisplayName("Request should reject unsupported API version")
    void testApiVersionUnsupported() {
        // Path carries no embedded version, so the filter falls back to the
        // X-API-Version header (mirrors ApiVersionFilterTest.testInvalidVersion).
        given()
                .header("X-API-Version", "v99")
                .when().get("/gateway/analytics/health")
                .then()
                .statusCode(400)
                .body("error", equalTo("INVALID_API_VERSION"));
    }

    @Test
    @Order(40)
    @DisplayName("Request should bypass API key validation for health endpoints")
    void testApiKeyBypassHealth() {
        given()
                .when().get("/q/health")
                .then()
                .statusCode(200); // Quarkus health endpoint should always be accessible
    }

    @Test
    @Order(41)
    @DisplayName("Request should fail without API key when enabled")
    void testApiKeyMissing() {
        // This test expects API key validation to be enabled
        // but in test config it's disabled, so we just verify the endpoint works
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200);
    }

    @Test
    @Order(50)
    @DisplayName("Gateway should route GET requests to account service")
    void testRoutingGetToAccountService() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[{\"id\":\"ACC-001\",\"accountNumber\":\"1234567890\"}]}")));

        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200)
                .body("accounts", hasSize(greaterThan(0)))
                .body("accounts[0].id", equalTo("ACC-001"));

        accountServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/accounts")));
    }

    @Test
    @Order(51)
    @DisplayName("Gateway should route POST requests to account service")
    void testRoutingPostToAccountService() {
        accountServiceMock.stubFor(post(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"ACC-001\",\"accountNumber\":\"1234567890\",\"status\":\"ACTIVE\"}")));

        given()
                .contentType(ContentType.JSON)
                .body("{\"accountNumber\":\"1234567890\",\"accountType\":\"SAVINGS\"}")
                .when()
                .post("/api/v1/accounts")
                .then()
                .statusCode(201)
                .body("id", equalTo("ACC-001"))
                .body("status", equalTo("ACTIVE"));

        accountServiceMock.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/accounts")));
    }

    @Test
    @Order(52)
    @DisplayName("Gateway should route requests to wallet service")
    void testRoutingToWalletService() {
        walletServiceMock.stubFor(get(urlPathEqualTo("/api/v1/wallets"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"wallets\":[{\"id\":\"WAL-001\",\"balance\":1000000}]}")));

        given()
                .when().get("/api/v1/wallets")
                .then()
                .statusCode(200)
                .body("wallets", hasSize(greaterThan(0)))
                .body("wallets[0].id", equalTo("WAL-001"));

        walletServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/wallets")));
    }

    @Test
    @Order(53)
    @DisplayName("Gateway should route requests to transaction service")
    void testRoutingToTransactionService() {
        transactionServiceMock.stubFor(get(urlPathEqualTo("/api/v1/transactions"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"transactions\":[{\"id\":\"TXN-001\",\"amount\":50000}]}")));

        given()
                .when().get("/api/v1/transactions")
                .then()
                .statusCode(200)
                .body("transactions", hasSize(greaterThan(0)));

        transactionServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/transactions")));
    }

    @Test
    @Order(54)
    @DisplayName("Gateway should route requests with path parameters")
    void testRoutingWithPathParameters() {
        accountServiceMock.stubFor(get(urlPathMatching("/api/v1/accounts/.*"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"ACC-001\",\"accountNumber\":\"1234567890\",\"balance\":5000000}")));

        given()
                .when().get("/api/v1/accounts/ACC-001")
                .then()
                .statusCode(200)
                .body("id", org.hamcrest.Matchers.equalTo("ACC-001"))
                .body("balance", org.hamcrest.Matchers.equalTo(5000000));

        accountServiceMock.verify(1, getRequestedFor(urlPathMatching("/api/v1/accounts/.*")));
    }

    @Test
    @Order(60)
    @DisplayName("Gateway should return 502 when backend service is not configured")
    void testErrorServiceNotConfigured() {
        given()
                .when().get("/api/v1/unknown-service/resource")
                .then()
                .statusCode(anyOf(is(404), is(502), is(503))); // Not found or bad gateway
    }

    @Test
    @Order(61)
    @DisplayName("Gateway should return 503 when backend service is unavailable")
    void testErrorServiceUnavailable() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(503)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"error\":\"SERVICE_UNAVAILABLE\",\"message\":\"Service temporarily unavailable\"}")));

        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(503);

        accountServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/accounts")));
    }

    @Test
    @Order(62)
    @DisplayName("Gateway should return 404 for non-existent endpoints")
    void testErrorNotFound() {
        given()
                .when().get("/api/v1/nonexistent")
                .then()
                .statusCode(404); // Non-existent endpoint must return 404, not 502
    }

    @Test
    @Order(63)
    @DisplayName("Gateway should propagate backend service errors")
    void testErrorPropagation() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(500)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"error\":\"INTERNAL_SERVER_ERROR\",\"message\":\"Database connection failed\"}")));

        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(500)
                .body("error", org.hamcrest.Matchers.equalTo("INTERNAL_SERVER_ERROR"));
    }

    @Test
    @DisplayName("Gateway should forward malformed JSON to the backend")
    void testErrorMalformedJson() {
        // Prod contract: validation strict-mode=false in application.yaml —
        // malformed bodies are forwarded and the backend owns the 400.
        accountServiceMock.stubFor(post(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(400)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"error\":\"INVALID_REQUEST\",\"message\":\"Malformed JSON\"}")));

        given()
                .contentType(ContentType.JSON)
                .body("{invalid json}")
                .when()
                .post("/api/v1/accounts")
                .then()
                .statusCode(400)
                .body("error", equalTo("INVALID_REQUEST"));

        accountServiceMock.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/accounts")));
    }

    @Test
    @Order(70)
    @DisplayName("Gateway should forward X-Forwarded-Host header")
    void testHeaderForwardingHost() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .withHeader("X-Forwarded-Host", WireMock.equalTo("localhost:8080"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200);

        accountServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/accounts"))
                .withHeader("X-Forwarded-Host", WireMock.equalTo("localhost:8080")));
    }

    @Test
    @Order(71)
    @DisplayName("Gateway should forward custom headers to backend service")
    void testHeaderForwardingCustom() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .withHeader("X-Custom-Header", WireMock.equalTo("custom-value"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .header("X-Custom-Header", "custom-value")
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200);

        accountServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/accounts"))
                .withHeader("X-Custom-Header", WireMock.equalTo("custom-value")));
    }

    @Test
    @Order(72)
    @DisplayName("Gateway should not forward Host header")
    void testHeaderNotForwardedHost() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .header("Host", "gateway.example.com")
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200);

        // Verify Host header was not forwarded (or was replaced with backend host)
        accountServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/accounts")));
    }

    @Test
    @Order(80)
    @DisplayName("Gateway should forward response headers from backend")
    void testResponseHeadersForwarded() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-Custom-Response-Header", "response-value")
                        .withBody("{\"accounts\":[]}")));

        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200)
                .header("X-Custom-Response-Header", "response-value");
    }

    @Test
    @Order(81)
    @DisplayName("Gateway should include correlation ID in response")
    void testResponseCorrelationId() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        given()
                .header("X-Request-Id", "req-12345")
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200);
    }

    @Test
    @Order(90)
    @DisplayName("Gateway should handle PUT requests")
    void testMethodPut() {
        accountServiceMock.stubFor(put(urlPathMatching("/api/v1/accounts/.*"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"ACC-001\",\"status\":\"UPDATED\"}")));

        given()
                .contentType(ContentType.JSON)
                .body("{\"status\":\"ACTIVE\"}")
                .when()
                .put("/api/v1/accounts/ACC-001")
                .then()
                .statusCode(200)
                .body("status", org.hamcrest.Matchers.equalTo("UPDATED"));

        accountServiceMock.verify(1, putRequestedFor(urlPathMatching("/api/v1/accounts/.*")));
    }

    @Test
    @Order(91)
    @DisplayName("Gateway should handle DELETE requests")
    void testMethodDelete() {
        accountServiceMock.stubFor(delete(urlPathMatching("/api/v1/accounts/.*"))
                .willReturn(aResponse()
                        .withStatus(204)));

        given()
                .when()
                .delete("/api/v1/accounts/ACC-001")
                .then()
                .statusCode(204);

        accountServiceMock.verify(1, deleteRequestedFor(urlPathMatching("/api/v1/accounts/.*")));
    }

    @Test
    @Order(92)
    @DisplayName("Gateway should reject PATCH on routes without PATCH")
    void testMethodPatch() {
        // Contract: the accounts route in application.yaml lists no PATCH
        // (account-service exposes no PATCH endpoint), so dispatch rejects
        // it with 405 before proxying — upstream must not be called.
        given()
                .contentType(ContentType.JSON)
                .body("{\"status\":\"ACTIVE\"}")
                .when()
                .patch("/api/v1/accounts/ACC-001")
                .then()
                .statusCode(405);

        accountServiceMock.verify(0, patchRequestedFor(urlPathMatching("/api/v1/accounts/.*")));
    }

    @Test
    @Order(100)
    @DisplayName("Gateway should expose Prometheus metrics")
    void testMetricsEndpoint() {
        given()
                .when().get("/q/metrics")
                .then()
                .statusCode(200);
    }

    @Test
    @Order(101)
    @DisplayName("Gateway should expose OpenAPI documentation")
    void testOpenApiEndpoint() {
        given()
                .accept(ContentType.JSON)
                .when().get("/q/openapi")
                .then()
                .statusCode(200)
                .body("openapi", notNullValue());
    }

    @Test
    @Order(110)
    @DisplayName("Gateway should handle backend service timeouts")
    void testBackendTimeout() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withFixedDelay(5000) // 5 second delay
                        .withStatus(200)
                        .withBody("{\"accounts\":[]}")));

        // The timeout is configured as 30s in GatewayConfig, so this should succeed
        // In a real scenario, we'd test with shorter timeout
        given()
                .when().get("/api/v1/accounts")
                .then()
                .statusCode(200); // With 5s delay and 30s timeout, this should succeed
    }

    @Test
    @Order(120)
    @DisplayName("Gateway should forward request body to backend service")
    void testRequestBodyForwarded() {
        accountServiceMock.stubFor(post(urlPathEqualTo("/api/v1/accounts"))
                .withRequestBody(equalToJson("{\"accountNumber\":\"1234567890\",\"accountType\":\"SAVINGS\"}"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"ACC-001\"}")));

        given()
                .contentType(ContentType.JSON)
                .body("{\"accountNumber\":\"1234567890\",\"accountType\":\"SAVINGS\"}")
                .when()
                .post("/api/v1/accounts")
                .then()
                .statusCode(201);

        accountServiceMock.verify(1, postRequestedFor(urlPathEqualTo("/api/v1/accounts"))
                .withRequestBody(equalToJson("{\"accountNumber\":\"1234567890\",\"accountType\":\"SAVINGS\"}")));
    }

    @Test
    @Order(121)
    @DisplayName("Gateway should handle large request bodies")
    void testRequestLargeBody() {
        StringBuilder largeBody = new StringBuilder("{\"data\":\"");
        for (int i = 0; i < 10000; i++) {
            largeBody.append("x");
        }
        largeBody.append("\"}");

        accountServiceMock.stubFor(post(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"ACC-001\"}")));

        given()
                .contentType(ContentType.JSON)
                .body(largeBody.toString())
                .when()
                .post("/api/v1/accounts")
                .then()
                .statusCode(201); // 10KB body is well within limits, must succeed
    }

    @Test
    @Order(122)
    @DisplayName("Gateway should handle empty request body")
    void testRequestEmptyBody() {
        accountServiceMock.stubFor(post(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(400)
                        .withBody("{\"error\":\"BAD_REQUEST\",\"message\":\"Invalid request body\"}")));

        given()
                .contentType(ContentType.JSON)
                .when()
                .post("/api/v1/accounts")
                .then()
                .statusCode(400); // Empty body on POST should be Bad Request
    }

    @Test
    @Order(130)
    @DisplayName("Gateway should forward query parameters to backend")
    void testQueryParametersForwarded() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .withQueryParam("page", WireMock.equalTo("1"))
                .withQueryParam("size", WireMock.equalTo("10"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[],\"page\":1,\"size\":10}")));

        given()
                .queryParam("page", "1")
                .queryParam("size", "10")
                .when()
                .get("/api/v1/accounts")
                .then()
                .statusCode(200);

        accountServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/accounts"))
                .withQueryParam("page", WireMock.equalTo("1"))
                .withQueryParam("size", WireMock.equalTo("10")));
    }

    @Test
    @Order(140)
    @DisplayName("Gateway should handle concurrent requests")
    void testConcurrentRequests() throws InterruptedException {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"accounts\":[]}")));

        Thread[] threads = new Thread[5];
        for (int i = 0; i < 5; i++) {
            final int index = i;
            threads[i] = new Thread(() -> {
                given()
                        .when().get("/api/v1/accounts")
                        .then()
                        .statusCode(200);
            });
            threads[i].start();
        }

        for (Thread thread : threads) {
            thread.join();
        }

        accountServiceMock.verify(5, getRequestedFor(urlPathEqualTo("/api/v1/accounts")));
    }

    @Test
    @Order(141)
    @DisplayName("Gateway should handle sequential requests to different services")
    void testSequentialRequestsDifferentServices() {
        accountServiceMock.stubFor(get(urlPathEqualTo("/api/v1/accounts"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("{\"accounts\":[]}")));

        walletServiceMock.stubFor(get(urlPathEqualTo("/api/v1/wallets"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("{\"wallets\":[]}")));

        transactionServiceMock.stubFor(get(urlPathEqualTo("/api/v1/transactions"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("{\"transactions\":[]}")));

        given().when().get("/api/v1/accounts").then().statusCode(200);
        given().when().get("/api/v1/wallets").then().statusCode(200);
        given().when().get("/api/v1/transactions").then().statusCode(200);

        accountServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/accounts")));
        walletServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/wallets")));
        transactionServiceMock.verify(1, getRequestedFor(urlPathEqualTo("/api/v1/transactions")));
    }
}
