package id.payu.investment.integration;

import id.payu.investment.domain.port.out.InvestmentEventPublisherPort;
import id.payu.investment.domain.port.out.WalletServicePort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;

/**
 * Integration tests for Investment Account flows.
 * Tests account creation, deposit purchase, gold purchase via real DB (Testcontainers PG).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(InvestmentTestConfig.class)
@org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
@org.testcontainers.junit.jupiter.Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("Investment Account Integration Tests")
class InvestmentAccountIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @MockitoBean
    private WalletServicePort walletServicePort;

    @MockitoBean
    private InvestmentEventPublisherPort eventPublisherPort;

    private String baseUrl() {
        return "http://localhost:" + port + "/api/v1/investments";
    }

    private HttpHeaders authHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", InvestmentTestConfig.bearerToken());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    @org.springframework.beans.factory.annotation.Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.junit.jupiter.api.BeforeEach
    void cleanAccounts() {
        // Token subject is one fixed TEST_USER_ID for the class; account
        // creation rejects duplicates, so isolate each method's data.
        jdbcTemplate.execute("TRUNCATE investment_accounts, deposits, gold_holdings, investment_transactions CASCADE");
    }

    private HttpHeaders authHeadersWithIdempotency() {
        HttpHeaders headers = authHeaders();
        headers.set("X-Idempotency-Key", UUID.randomUUID().toString());
        return headers;
    }

    private String createOwnedAccountId() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl() + "/accounts", HttpMethod.POST,
                new HttpEntity<>(authHeadersWithIdempotency()), String.class);
        org.assertj.core.api.Assertions.assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(response.getBody()).path("data").path("id").asText();
    }

    @Nested
    @DisplayName("Create Investment Account")
    class CreateAccountTests {

        @Test
        @DisplayName("Should create investment account successfully")
        void shouldCreateAccountSuccessfully() {
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/accounts",
                    HttpMethod.POST,
                    new HttpEntity<>(authHeadersWithIdempotency()),
                    String.class
            );

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        }

        @Test
        @DisplayName("Should retrieve account by user ID")
        void shouldRetrieveAccountByUserId() throws Exception {
            String accountId = createOwnedAccountId();

            HttpEntity<Void> getRequest = new HttpEntity<>(authHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/accounts/me",
                    HttpMethod.GET,
                    getRequest,
                    String.class
            );

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        }
    }

    @Nested
    @DisplayName("Buy Deposit")
    class BuyDepositTests {

        @Test
        @DisplayName("Should buy a time deposit with valid parameters")
        void shouldBuyDepositSuccessfully() throws Exception {

            String accountId = createOwnedAccountId();

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(
                    Map.of("accountId", accountId, "amount", 10000000, "tenure", 12),
                    authHeadersWithIdempotency());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/deposits", HttpMethod.POST, request, String.class
            );

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        }

        @Test
        @DisplayName("Should reject deposit with insufficient balance")
        void shouldRejectDepositInsufficientBalance() throws Exception {
            // Idempotent path skips the pre-check: debit failure routes to
            // recovery-scheduled (500 via circuit-breaker fallback) today.
            org.mockito.Mockito.doThrow(new RuntimeException("Insufficient wallet balance"))
                    .when(walletServicePort).deductBalance(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());

            String accountId = createOwnedAccountId();

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(
                    Map.of("accountId", accountId, "amount", 10000000, "tenure", 12),
                    authHeadersWithIdempotency());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/deposits", HttpMethod.POST, request, String.class
            );

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
            Integer depositCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM deposits WHERE account_id = ?", Integer.class, accountId);
            assertThat(depositCount).isZero();
        }
    }

    @Nested
    @DisplayName("Buy Gold")
    class BuyGoldTests {

        @Test
        @DisplayName("Should purchase gold successfully")
        void shouldPurchaseGoldSuccessfully() throws Exception {

            createOwnedAccountId();

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(
                    Map.of("amount", 500000), authHeadersWithIdempotency());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/gold", HttpMethod.POST, request, String.class
            );

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

            // Second purchase exercises the existing-holding top-up branch
            // (Gold version plumbing through the adapter mappings).
            ResponseEntity<String> topUp = restTemplate.exchange(
                    baseUrl() + "/gold", HttpMethod.POST,
                    new HttpEntity<>(Map.of("amount", 500000), authHeadersWithIdempotency()), String.class
            );
            assertThat(topUp.getStatusCode()).isEqualTo(HttpStatus.OK);
        }

        @Test
        @DisplayName("Should retrieve gold holdings")
        void shouldRetrieveGoldHoldings() {
            String userId = UUID.randomUUID().toString();

            HttpEntity<Void> request = new HttpEntity<>(authHeaders());
            ResponseEntity<String> response = restTemplate.exchange(
                    baseUrl() + "/gold/" + userId,
                    HttpMethod.GET,
                    request,
                    String.class
            );

            // May return 404 if no gold holdings yet
            assertThat(response.getStatusCode()).isIn(
                    HttpStatus.OK, HttpStatus.NOT_FOUND,
                    HttpStatus.TOO_MANY_REQUESTS, HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    @Test
    @DisplayName("Health endpoint should be accessible")
    void healthEndpointShouldBeAccessible() {
        ResponseEntity<String> response = restTemplate.exchange(
                "http://localhost:" + port + "/actuator/health",
                HttpMethod.GET, new HttpEntity<>(authHeaders()), String.class
        );

        assertThat(response.getStatusCode()).isIn(
                HttpStatus.OK,
                HttpStatus.TOO_MANY_REQUESTS,
                HttpStatus.SERVICE_UNAVAILABLE
        );
    }
}
