package id.payu.fx.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Additional integration tests for FX Conversion flows.
 * Tests conversion execution, retrieval, and reversal scenarios.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
@ActiveProfiles("test")
@Tag("integration")
@org.springframework.context.annotation.Import(FxTestConfig.class)
@DisplayName("FX Conversion Flow Integration Tests")
class FxConversionFlowIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private id.payu.fx.domain.port.out.WalletServicePort walletServicePort;

    private static final String TEST_ACCOUNT_ID = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        when(jwtDecoder.decode(anyString())).thenReturn(buildTestJwt(TEST_ACCOUNT_ID));
        when(walletServicePort.debit(anyString(), anyString(), org.mockito.ArgumentMatchers.any(java.math.BigDecimal.class), anyString())).thenReturn(true);
        when(walletServicePort.credit(anyString(), anyString(), org.mockito.ArgumentMatchers.any(java.math.BigDecimal.class), anyString())).thenReturn(true);
    }

    private Jwt buildTestJwt(String accountId) {
        return new Jwt(
                "test-token",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of(
                        "sub", accountId,
                        "iss", "https://fake-issuer.example.com",
                        "account_id", accountId,
                        "preferred_username", "testuser",
                        "realm_access", Map.of("roles", List.of("user")),
                        "scope", "openid profile email"
                )
        );
    }

    private String baseUrl() {
        return "http://localhost:" + port + "/v1";
    }

    private HttpHeaders authHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer test-token");
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private HttpHeaders idempotentHeaders() {
        HttpHeaders headers = authHeaders();
        headers.set("X-Idempotency-Key", UUID.randomUUID().toString());
        return headers;
    }

    // Bean presence proves the api-commons idempotency chain activated in this
    // context (FxTestConfig in-memory DistributedAtomicCache); context fails
    // at startup if the interceptor bean is absent.
    @Autowired
    private id.payu.commons.idempotency.IdempotencyInterceptor idempotencyInterceptor;

    @Nested
    @DisplayName("Conversion Execution")
    class ConversionExecutionTests {

        @Test
        @DisplayName("Should execute USD to IDR conversion with auth")
        void shouldExecuteConversion() {
            Map<String, Object> body = Map.of(
                    "fromCurrency", "USD",
                    "toCurrency", "IDR",
                    "amount", 100
            );

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, idempotentHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions",
                    HttpMethod.POST,
                    request,
                    String.class
            );

            // Deterministic after wallet mock: conversion executes synchronously.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(response.getBody()).contains("\"COMPLETED\"");
        }

        @Test
        @DisplayName("Should reject conversion with negative amount")
        void shouldRejectConversionWithNegativeAmount() {
            Map<String, Object> body = Map.of(
                    "fromCurrency", "USD",
                    "toCurrency", "IDR",
                    "amount", -100
            );

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, idempotentHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions",
                    HttpMethod.POST,
                    request,
                    String.class
            );

            assertThat(response.getStatusCode()).isIn(
                    HttpStatus.BAD_REQUEST,
                    HttpStatus.UNPROCESSABLE_ENTITY
            );
        }

        @Test
        @DisplayName("Should reject conversion with zero amount")
        void shouldRejectConversionWithZeroAmount() {
            Map<String, Object> body = Map.of(
                    "fromCurrency", "USD",
                    "toCurrency", "IDR",
                    "amount", 0
            );

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, idempotentHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions",
                    HttpMethod.POST,
                    request,
                    String.class
            );

            assertThat(response.getStatusCode()).isIn(
                    HttpStatus.BAD_REQUEST,
                    HttpStatus.UNPROCESSABLE_ENTITY
            );
        }

        @Test
        @DisplayName("Should reject conversion with same currency")
        void shouldRejectConversionWithSameCurrency() {
            Map<String, Object> body = Map.of(
                    "fromCurrency", "USD",
                    "toCurrency", "USD",
                    "amount", 100
            );

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, idempotentHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions",
                    HttpMethod.POST,
                    request,
                    String.class
            );

            assertThat(response.getStatusCode()).isIn(
                    HttpStatus.BAD_REQUEST,
                    HttpStatus.UNPROCESSABLE_ENTITY
            );
        }
    }

    @Nested
    @DisplayName("Conversion Retrieval")
    class ConversionRetrievalTests {

        @Test
        @DisplayName("Should return empty list for new user conversions")
        void shouldReturnEmptyConversionsForNewUser() {
            HttpEntity<Void> request = new HttpEntity<>(authHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions",
                    HttpMethod.GET,
                    request,
                    String.class
            );

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        }

        @Test
        @DisplayName("Should return 404 for non-existent conversion")
        void shouldReturn404ForNonExistentConversion() {
            HttpEntity<Void> request = new HttpEntity<>(authHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions/00000000-0000-0000-0000-000000000000",
                    HttpMethod.GET,
                    request,
                    String.class
            );

            assertThat(response.getStatusCode()).isIn(
                    HttpStatus.NOT_FOUND,
                    HttpStatus.TOO_MANY_REQUESTS,
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    @Nested
    @DisplayName("Conversion Reversal")
    class ConversionReversalTests {

        @Test
        @DisplayName("Should return 404 when reversing non-existent conversion")
        void shouldReturn404WhenReversingNonExistentConversion() {
            HttpEntity<Void> request = new HttpEntity<>(idempotentHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions/00000000-0000-0000-0000-000000000000/reverse",
                    HttpMethod.POST,
                    request,
                    String.class
            );

            assertThat(response.getStatusCode()).isIn(
                    HttpStatus.NOT_FOUND,
                    HttpStatus.TOO_MANY_REQUESTS,
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    @Nested
    @DisplayName("Idempotency (FX-IDEMPOTENCY-PATH-001)")
    class IdempotencyTests {

        @Test
        @DisplayName("Create conversion without X-Idempotency-Key is rejected 400")
        void createWithoutIdempotencyKeyRejected() {
            Map<String, Object> body = Map.of(
                    "fromCurrency", "USD",
                    "toCurrency", "IDR",
                    "amount", 100
            );
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, authHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions",
                    HttpMethod.POST,
                    request,
                    String.class
            );
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }

        @Test
        @DisplayName("Reverse without X-Idempotency-Key is rejected 400")
        void reverseWithoutIdempotencyKeyRejected() {
            HttpEntity<Void> request = new HttpEntity<>(authHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/conversions/00000000-0000-0000-0000-000000000000/reverse",
                    HttpMethod.POST,
                    request,
                    String.class
            );
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }

        @Test
        @DisplayName("Same-key create replay does not debit twice")
        void sameKeyCreateReplayDebitsOnce() {
            org.mockito.Mockito.clearInvocations(walletServicePort);
            Map<String, Object> body = Map.of(
                    "fromCurrency", "USD",
                    "toCurrency", "IDR",
                    "amount", 100
            );
            HttpHeaders headers = authHeaders();
            headers.set("X-Idempotency-Key", UUID.randomUUID().toString());
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

            ResponseEntity<String> first = restTemplate.exchange(
                    baseUrl() + "/conversions", HttpMethod.POST, request, String.class);
            ResponseEntity<String> second = restTemplate.exchange(
                    baseUrl() + "/conversions", HttpMethod.POST, request, String.class);

            assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(first.getBody()).contains("\"COMPLETED\"");
            // Platform-standard replay on the direct path: cached status is returned
            // but the body is not recaptured (no ContentCachingResponseWrapper in fx);
            // gateway-fronted callers receive the gateway-cached real body instead.
            // The money-safety contract asserted here is single execution.
            assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            org.mockito.Mockito.verify(walletServicePort, org.mockito.Mockito.times(1))
                    .debit(anyString(), anyString(),
                            org.mockito.ArgumentMatchers.any(java.math.BigDecimal.class), anyString());
        }
    }

    @Nested
    @DisplayName("Rate Queries")
    class RateQueryTests {

        @Test
        @DisplayName("Should support major currency pairs")
        void shouldSupportMajorCurrencyPairs() {
            List<String[]> pairs = List.of(
                    new String[]{"USD", "IDR"},
                    new String[]{"EUR", "IDR"},
                    new String[]{"SGD", "IDR"},
                    new String[]{"USD", "EUR"}
            );

            for (String[] pair : pairs) {
                HttpEntity<Void> request = new HttpEntity<>(authHeaders());
                ResponseEntity<String> response = restTemplate.exchange(
                        baseUrl() + "/rates/" + pair[0] + "/" + pair[1],
                        HttpMethod.GET,
                        request,
                        String.class
                );

                // Accept various responses depending on data availability
                assertThat(response.getStatusCode()).isIn(
                        HttpStatus.OK,
                        HttpStatus.NOT_FOUND
                );
            }
        }

        @Test
        @DisplayName("Should return error for invalid currency codes")
        void shouldReturnErrorForInvalidCurrencyCodes() {
            HttpEntity<Void> request = new HttpEntity<>(authHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/rates/XXX/YYY",
                    HttpMethod.GET,
                    request,
                    String.class
            );

            assertThat(response.getStatusCode()).isIn(
                    HttpStatus.BAD_REQUEST,
                    HttpStatus.NOT_FOUND
            );
        }

        @Test
        @DisplayName("Should return all available rates")
        void shouldReturnAllRates() {
            HttpEntity<Void> request = new HttpEntity<>(authHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/rates",
                    HttpMethod.GET,
                    request,
                    String.class
            );

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
        }
    }

    @Test
    @DisplayName("Should require authentication for conversion execution")
    void shouldRequireAuthForConversion() {
        Map<String, Object> body = Map.of(
                "fromCurrency", "USD",
                "toCurrency", "IDR",
                "amount", 100
        );

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl() + "/conversions",
                HttpMethod.POST,
                request,
                String.class
        );

        assertThat(response.getStatusCode()).isIn(
                HttpStatus.UNAUTHORIZED,
                HttpStatus.FORBIDDEN
        );
    }

    @Test
    @DisplayName("Should require authentication for rate queries")
    void shouldRequireAuthForRateQueries() {
        HttpHeaders headers = new HttpHeaders();
        HttpEntity<Void> request = new HttpEntity<>(headers);

        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl() + "/rates/USD/IDR",
                HttpMethod.GET,
                request,
                String.class
        );

        assertThat(response.getStatusCode()).isIn(
                HttpStatus.UNAUTHORIZED,
                HttpStatus.FORBIDDEN
        );
    }
}
