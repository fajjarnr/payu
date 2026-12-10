package id.payu.investment.integration;

import id.payu.investment.domain.port.out.InvestmentEventPublisherPort;
import id.payu.investment.domain.port.out.WalletServicePort;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Deposit purchase idempotency over real HTTP (RestTemplate; MockMvc async
 * handling raced transaction commit in loop 24 audit). Wallet port stubbed:
 * idempotent debit is a no-op. Replay verified by mock invocation count and
 * deposit row count.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
@Import(InvestmentTestConfig.class)
@ActiveProfiles("test")
@org.testcontainers.junit.jupiter.Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("Deposit Integration Tests")
class DepositIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private WalletServicePort walletServicePort;

    @MockitoBean
    private InvestmentEventPublisherPort eventPublisherPort;

    @BeforeEach
    void cleanAccounts() {
        jdbcTemplate.execute(
                "TRUNCATE investment_accounts, deposits, gold_holdings, investment_transactions CASCADE");
    }

    private String baseUrl() {
        return "http://localhost:" + port + "/api/v1/investments";
    }

    private HttpHeaders authHeadersWithIdempotency(String key) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", InvestmentTestConfig.bearerToken());
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Idempotency-Key", key);
        return headers;
    }

    private String createOwnedAccountId() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl() + "/accounts", HttpMethod.POST,
                new HttpEntity<>(authHeadersWithIdempotency(UUID.randomUUID().toString())), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(response.getBody()).path("data").path("id").asText();
    }

    @Test
    @DisplayName("Should fail when buying deposit with invalid account")
    void testBuyDepositInvalidAccount() {
        HttpEntity<Map<String, Object>> request = new HttpEntity<>(
                Map.of("accountId", "00000000-0000-0000-0000-000000000000",
                        "amount", 1000000, "tenure", 3),
                authHeadersWithIdempotency(UUID.randomUUID().toString()));

        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl() + "/deposits", HttpMethod.POST, request, String.class);

        // Account lookup throws inside the circuit-breaker boundary; the
        // fallback wraps it as a 500 (current prod behavior, pinned here).
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    @DisplayName("Should replay deposit purchase without double debit or double row")
    void testBuyDepositIdempotency() throws Exception {
        String accountId = createOwnedAccountId();
        String idempotencyKey = "test-idempotency-key-" + UUID.randomUUID();

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(
                Map.of("accountId", accountId, "amount", 1000000, "tenure", 1),
                authHeadersWithIdempotency(idempotencyKey));

        ResponseEntity<String> first = restTemplate.exchange(
                baseUrl() + "/deposits", HttpMethod.POST, request, String.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> second = restTemplate.exchange(
                baseUrl() + "/deposits", HttpMethod.POST, request, String.class);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);

        verify(walletServicePort, times(1))
                .deductBalance(anyString(), any(BigDecimal.class), anyString());
        Integer depositCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM deposits WHERE account_id = ?", Integer.class, accountId);
        assertThat(depositCount).isEqualTo(1);
    }
}
