package id.payu.billing.integration;

import id.payu.billing.domain.port.out.WalletPort;
import id.payu.billing.interfaces.dto.CreatePaymentRequest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import id.payu.outbox.service.OutboxService;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

/**
 * Integration tests for Billing Service.
 *
 * Note: These tests require Docker to be running for PostgreSQL Testcontainers.
 * To run these tests: mvn test -Dtest=BillingIntegrationTest -Ddocker.enabled=true
 * To skip these tests: mvn test (they will be skipped by default)
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
@EnabledIfSystemProperty(named = "docker.enabled", matches = "true", disabledReason = "Docker not available")
public class BillingIntegrationTest {

    @LocalServerPort
    int port;

    @org.springframework.beans.factory.annotation.Autowired
    org.springframework.boot.resttestclient.TestRestTemplate restTemplate;

    @MockitoBean
    WalletPort walletPort;

    @MockitoBean
    OutboxService outboxService;

    @MockitoBean
    org.springframework.security.oauth2.jwt.JwtDecoder jwtDecoder;

    @MockitoBean
    id.payu.commons.idempotency.IdempotencyService idempotencyService;

    @BeforeEach
    void setup() {
        RestAssured.port = port;
        // Distributed idempotency repository needs HotRod (absent in IT); stub
        // the service so the interceptor admits the request without a cache.
        Mockito.when(idempotencyService.get(Mockito.anyString(), Mockito.any()))
                .thenReturn(java.util.Optional.empty());
        Mockito.when(idempotencyService.startRequest(Mockito.anyString(), Mockito.any()))
                .thenReturn(true);
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
        // Real-port resource-server chain: stub decoder for the test token
        // (exact-case ACC-001 claims mirror PaymentController ownership checks).
        Mockito.when(jwtDecoder.decode("test-token"))
                .thenReturn(org.springframework.security.oauth2.jwt.Jwt.withTokenValue("test-token")
                        .header("alg", "none")
                        .claim("account_id", "ACC-001")
                        .claim("sub", "ACC-001")
                        .build());
    }

    @MockitoBean
    id.payu.billing.domain.port.out.BillerPort billerPort;

    @Test
    void testCreatePaymentFlow() throws Exception {
        // Mock Wallet Service response (GRPC-009: mock the port, not the dead REST client)
        WalletPort.ReserveResult mockResult = new WalletPort.ReserveResult("res-123", "RESERVED");

        Mockito.when(walletPort.reserveBalance(Mockito.anyString(), Mockito.any(), Mockito.anyString()))
                .thenReturn(mockResult);
        // Biller provider absent in IT: stub success so payment completes
        // (real adapter fails closed to PROCESSING/reconciliation).
        Mockito.when(billerPort.pay(Mockito.anyString(), Mockito.anyString(), Mockito.any(), Mockito.anyString()))
                .thenReturn(new id.payu.billing.domain.port.out.BillerPort.PaymentResult(
                        "00", "Sukses", "BILLER-TX-1", "SUCCESS", java.time.Instant.now()));

        // Correct order: accountId, billerCode, customerId, amount
        CreatePaymentRequest request = new CreatePaymentRequest(
                "ACC-001", "PLN", "1234567890", new BigDecimal("50000")
        );

        String paymentId = given()
                .contentType(ContentType.JSON)
                .header("X-Idempotency-Key", java.util.UUID.randomUUID().toString())
                .header("Authorization", "Bearer test-token")
                .body(request)
        .when()
                .post("/api/v1/payments")
        .then()
                .statusCode(200)
                .body("data.status", equalTo("COMPLETED"))
                .body("data.totalAmount", equalTo(52500))
                .body("data.id", notNullValue())
                .extract().path("data.id");

        var headers = new org.springframework.http.HttpHeaders();
        headers.setBearerAuth("test-token");
        var getResp = restTemplate.exchange("/api/v1/payments/" + paymentId,
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(headers), String.class);
        org.assertj.core.api.Assertions.assertThat(getResp.getStatusCode().value()).isEqualTo(200);
        var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(getResp.getBody());
        org.assertj.core.api.Assertions.assertThat(node.path("data").path("status").asText()).isEqualTo("COMPLETED");
        org.assertj.core.api.Assertions.assertThat(node.path("data").path("id").asText()).isEqualTo(paymentId);

        Mockito.verify(outboxService, Mockito.timeout(5000)).createEvent(
                Mockito.eq("BillPaymentEntity"),
                Mockito.anyString(),
                Mockito.eq("PaymentCompleted"),
                Mockito.any(Map.class)
        );
    }
}
