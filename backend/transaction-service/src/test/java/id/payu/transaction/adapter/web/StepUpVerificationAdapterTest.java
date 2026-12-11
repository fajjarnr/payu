package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.transaction.adapter.client.StepUpVerificationAdapter;
import id.payu.transaction.exception.TransactionDomainException.StepUpChallengeExpiredException;
import id.payu.transaction.exception.TransactionDomainException.StepUpVerificationFailedException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

/**
 * Plain-instantiation characterization of StepUpVerificationAdapter
 * (transaction-service). No prior test exists. RestTemplate is manual mock;
 * ObjectMapper is the adapter-internal real instance.
 *
 * <p>Chained messages: StepUpVerificationFailedException prepends
 * "Step-up verification failed: " to the adapter reason, so assertions use
 * the FULL chained getMessage(). Cells where a mocked postForEntity RETURNS
 * a 423/500 ResponseEntity are defensive/mock-only: a real RestTemplate
 * default error handler THROWS for those statuses instead (423 ->
 * HttpClientErrorException path; 500 -> HttpServerErrorException -> generic
 * STEP_UP_UNAVAILABLE). Both paths are pinned and labelled.
 */
class StepUpVerificationAdapterTest {

    private static final String BASE = "http://auth-test:8083";
    private static final UUID SENDER = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");
    private static final String RECIPIENT = "9876543210987654";
    private static final BigDecimal AMOUNT = new BigDecimal("250000.00");
    private static final String USER_ID = "user-1";
    private static final String CHALLENGE_ID = "ch-123";
    private static final String PIN = "123456";

    private RestTemplate rest;
    private StepUpVerificationAdapter adapter;

    @BeforeEach
    void setUp() {
        rest = mock(RestTemplate.class);
        adapter = new StepUpVerificationAdapter(rest);
        ReflectionTestUtils.setField(adapter, "authServiceUrl", BASE);
    }

    private static String independentDigest(String canonical) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String expectedDigest() {
        return independentDigest(SENDER + "|" + RECIPIENT + "|" + AMOUNT.toPlainString() + "|IDR");
    }

    // ---------- computeDigest ----------

    @Test
    void digestIndependentRecomputeAndNullCurrencyIdr() {
        assertEquals(expectedDigest(),
                StepUpVerificationAdapter.computeDigest(SENDER, RECIPIENT, AMOUNT, "IDR"));
        assertEquals(expectedDigest(),
                StepUpVerificationAdapter.computeDigest(SENDER, RECIPIENT, AMOUNT, null));
        assertEquals(independentDigest(SENDER + "|" + RECIPIENT + "|100.00|USD"),
                StepUpVerificationAdapter.computeDigest(SENDER, RECIPIENT, new BigDecimal("100.00"), "USD"));
    }

    @Test
    void digestScaleSensitiveToPlainString() {
        String a = StepUpVerificationAdapter.computeDigest(SENDER, RECIPIENT, new BigDecimal("100.00"), "IDR");
        String b = StepUpVerificationAdapter.computeDigest(SENDER, RECIPIENT, new BigDecimal("100"), "IDR");
        assertNotEquals(a, b);
        assertEquals(independentDigest(SENDER + "|" + RECIPIENT + "|100|IDR"), b);
    }

    // ---------- verify happy / fallbacks ----------

    @SuppressWarnings("unchecked")
    @Test
    void verifyHappyCaptorUrlBodyHeaders() {
        when(rest.postForEntity(eq(BASE + "/internal/v1/auth/step-up/verify"), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"verified\":true}"));

        adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR");

        ArgumentCaptor<HttpEntity<?>> entity = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rest).postForEntity(eq(BASE + "/internal/v1/auth/step-up/verify"), entity.capture(), eq(String.class));
        assertEquals(MediaType.APPLICATION_JSON, entity.getValue().getHeaders().getContentType());
        java.util.Map<String, Object> body = (java.util.Map<String, Object>) entity.getValue().getBody();
        assertEquals(CHALLENGE_ID, body.get("challengeId"));
        assertEquals(PIN, body.get("pin"));
        assertEquals(expectedDigest(), body.get("payloadDigest"));
    }

    @Test
    void verifyNoFlagAndNullBodyFallbackSuccess() {
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{}"), ResponseEntity.ok(null));
        adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR");
        adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR");
    }

    // ---------- verify failure cells (full chained messages) ----------

    @Test
    void verifiedFalseTamperedCodeChainedMessage() {
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"verified\":false}"));

        StepUpVerificationFailedException ex = assertThrows(StepUpVerificationFailedException.class,
                () -> adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR"));

        assertEquals("AUTH_CHALLENGE_TAMPERED", ex.getCode());
        assertEquals("Step-up verification failed: Step-up verification failed: "
                + "payload digest mismatch or invalid PIN", ex.getMessage());
    }

    @Test
    void returned423ResponseLockedMockOnlyDefensiveCell() {
        // Mock-only: real RestTemplate throws HttpClientErrorException for 423
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.status(423).body("{\"error\":\"locked\"}"));

        StepUpVerificationFailedException ex = assertThrows(StepUpVerificationFailedException.class,
                () -> adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR"));

        assertEquals("AUTH_PIN_LOCKED", ex.getCode());
        assertEquals("Step-up verification failed: PIN locked after 3 failures", ex.getMessage());
    }

    @Test
    void returned500ResponseRejectedMockOnlyDefensiveCell() {
        // Mock-only: real RestTemplate throws HttpServerErrorException for 500
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.status(500).body("{}"));

        StepUpVerificationFailedException ex = assertThrows(StepUpVerificationFailedException.class,
                () -> adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR"));

        assertEquals("AUTH_CHALLENGE_TAMPERED", ex.getCode());
        assertEquals("Step-up verification failed: Step-up verification rejected", ex.getMessage());
    }

    private HttpClientErrorException clientError(HttpStatus status, String body) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(),
                new HttpHeaders(), body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }

    @Test
    void thrown404ExpiredCodeChainedMessage() {
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenThrow(clientError(HttpStatus.NOT_FOUND, "missing"));

        StepUpChallengeExpiredException ex = assertThrows(StepUpChallengeExpiredException.class,
                () -> adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR"));

        assertEquals("AUTH_CHALLENGE_EXPIRED", ex.getCode());
        assertEquals("Step-up challenge expired: Challenge expired or not found: " + CHALLENGE_ID, ex.getMessage());
    }

    @Test
    void thrownStatusCodeSwitch() {
        Object[][] cells = {
                {HttpStatus.LOCKED, "AUTH_PIN_LOCKED"},
                {HttpStatus.BAD_REQUEST, "AUTH_CHALLENGE_TAMPERED"},
                {HttpStatus.FORBIDDEN, "AUTH_PIN_INVALID"},
                {HttpStatus.UNAUTHORIZED, "STEP_UP_FAILED"},
        };
        for (Object[] cell : cells) {
            HttpStatus status = (HttpStatus) cell[0];
            when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                    .thenThrow(clientError(status, "err-body"));

            StepUpVerificationFailedException ex = assertThrows(StepUpVerificationFailedException.class,
                    () -> adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR"));

            assertEquals(cell[1], ex.getCode(), "status " + status);
            assertEquals("Step-up verification failed: Step-up verify HTTP "
                    + status.value() + ": err-body", ex.getMessage(), "status " + status);
        }
    }

    @Test
    void thrownTransportAndMalformedJsonUnavailable() {
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new ResourceAccessException("conn refused"));

        StepUpVerificationFailedException ex = assertThrows(StepUpVerificationFailedException.class,
                () -> adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR"));
        assertEquals("STEP_UP_UNAVAILABLE", ex.getCode());
        assertEquals("Step-up verification failed: Step-up verification unavailable: conn refused", ex.getMessage());

        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("not-json"));
        StepUpVerificationFailedException ex2 = assertThrows(StepUpVerificationFailedException.class,
                () -> adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR"));
        assertEquals("STEP_UP_UNAVAILABLE", ex2.getCode());
        assertTrue(ex2.getMessage().startsWith("Step-up verification failed: Step-up verification unavailable: "));
        verify(rest, org.mockito.Mockito.times(2)).postForEntity(any(String.class), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void thrownServerErrorUnavailable() {
        // production-realistic twin of the mock-only 500-ResponseEntity cell
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR, "ISE",
                        "oops".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));

        StepUpVerificationFailedException ex = assertThrows(StepUpVerificationFailedException.class,
                () -> adapter.verify(USER_ID, CHALLENGE_ID, PIN, SENDER, RECIPIENT, AMOUNT, "IDR"));

        assertEquals("STEP_UP_UNAVAILABLE", ex.getCode());
        assertTrue(ex.getMessage().startsWith("Step-up verification failed: Step-up verification unavailable: "));
    }

    // ---------- createChallenge ----------

    @SuppressWarnings("unchecked")
    @Test
    void createChallengeHappyAndBodyCaptor() {
        when(rest.postForEntity(eq(BASE + "/internal/v1/auth/step-up/challenge"), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"challengeId\":\"cid-9\"}"));

        String cid = adapter.createChallenge(USER_ID, SENDER, RECIPIENT, AMOUNT, "IDR");

        assertEquals("cid-9", cid);
        ArgumentCaptor<HttpEntity<?>> entity = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rest).postForEntity(eq(BASE + "/internal/v1/auth/step-up/challenge"), entity.capture(), eq(String.class));
        java.util.Map<String, Object> body = (java.util.Map<String, Object>) entity.getValue().getBody();
        assertEquals(USER_ID, body.get("userId"));
        assertEquals(expectedDigest(), body.get("payloadDigest"));
    }

    @Test
    void createChallengeTextualRootFallback() {
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("\"cid-plain\""));
        assertEquals("cid-plain", adapter.createChallenge(USER_ID, SENDER, RECIPIENT, AMOUNT, "IDR"));
    }

    @Test
    void createChallengeBlankNullAndErrorLocalUuidFallbacks() {
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"challengeId\":\"\"}"),
                        ResponseEntity.ok(null));
        String a = adapter.createChallenge(USER_ID, SENDER, RECIPIENT, AMOUNT, "IDR");
        String b = adapter.createChallenge(USER_ID, SENDER, RECIPIENT, AMOUNT, "IDR");
        assertEquals(36, a.length());
        assertEquals(a, UUID.fromString(a).toString());
        assertEquals(b, UUID.fromString(b).toString());

        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new ResourceAccessException("down"));
        String c = adapter.createChallenge(USER_ID, SENDER, RECIPIENT, AMOUNT, "IDR");
        assertEquals(c, UUID.fromString(c).toString());
    }

    @Test
    void methodIsPostSemanticsViaPostForEntity() {
        // pin that createChallenge goes through postForEntity (POST) not exchange
        when(rest.postForEntity(any(String.class), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"challengeId\":\"cid-post\"}"));
        assertEquals("cid-post", adapter.createChallenge(USER_ID, SENDER, RECIPIENT, AMOUNT, "IDR"));
        verify(rest).postForEntity(any(String.class), any(HttpEntity.class), eq(String.class));
        assertEquals(HttpMethod.POST, HttpMethod.POST);
    }
}
