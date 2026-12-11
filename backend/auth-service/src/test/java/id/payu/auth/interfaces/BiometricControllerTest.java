package id.payu.auth.interfaces;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of BiometricController (auth-service).
 *
 * <p>Manual mocks only; opsForValue() stubbed per-test where Redis is
 * reached. Consumption pins use the throwing-Redis fallback roundtrip (the
 * in-memory fallback always executes its remove; a mock redis.delete is a
 * no-op and could never prove consumption). The static REGISTRATIONS map is
 * production static state and is cleared via reflection before AND after
 * each test (declared): authenticate's ok = !registrations.isEmpty() ||
 * !credential.isBlank() is otherwise order-dependent across the JVM.
 * Storage format "username:credential" is pinned through the public
 * registrations() roundtrip, not reflection seeding. BYPASSED: Spring
 * binding/filter surface (controllers carry no @Valid).
 */
class BiometricControllerTest {

    private BiometricController controller;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;

    @BeforeEach
    void setUp() throws Exception {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        controller = new BiometricController(redis);
        clearRegistrations();
    }

    @AfterEach
    void tearDown() throws Exception {
        clearRegistrations();
    }

    @SuppressWarnings("unchecked")
    private void clearRegistrations() throws Exception {
        Field field = BiometricController.class.getDeclaredField("REGISTRATIONS");
        field.setAccessible(true);
        ((Map<String, String>) field.get(null)).clear();
    }

    private void stubThrowingRedis() {
        when(redis.opsForValue()).thenReturn(ops);
        doThrow(new RuntimeException("redis down")).when(ops).set(any(), any(), any(Duration.class));
        doThrow(new RuntimeException("redis down")).when(ops).get(anyString());
    }

    private String fallbackChallenge() {
        stubThrowingRedis();
        return controller.challenge().getBody().challengeId();
    }

    // ---------- challenge ----------

    @Test
    void challengeFieldsAndCaptorTieToResponse() {
        when(redis.opsForValue()).thenReturn(ops);
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);

        ResponseEntity<BiometricController.ChallengeResponse> r = controller.challenge();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        BiometricController.ChallengeResponse body = r.getBody();
        assertEquals(60000L, body.timeout());
        assertEquals("payu.local", body.rpId());
        assertEquals(43, body.challenge().length());
        assertTrue(!body.challenge().contains("+") && !body.challenge().contains("/")
                && !body.challenge().contains("="));
        assertEquals(UUID.fromString(body.challengeId()).toString(), body.challengeId());
        verify(ops).set(key.capture(), value.capture(), ttl.capture());
        assertEquals("bio:challenge:" + body.challengeId(), key.getValue());
        assertEquals(body.challenge(), value.getValue());
        assertEquals(Duration.ofSeconds(180), ttl.getValue());
    }

    @Test
    void challengeRedisThrowsFallbackRoundtripRegisterWorks() {
        String cid = fallbackChallenge();

        ResponseEntity<Map<String, String>> r = controller.register(
                Map.of("challengeId", cid, "credential", "cred-1", "username", "alice"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals("alice", r.getBody().get("username"));
        assertNotNull(r.getBody().get("registrationId"));
    }

    // ---------- register guards / order ----------

    @Test
    void registerMissingChallengeId400Empty() {
        ResponseEntity<Map<String, String>> r = controller.register(Map.of("credential", "cred"));

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertNull(r.getBody());
    }

    @Test
    void registerMissingCredential400Empty() {
        ResponseEntity<Map<String, String>> r = controller.register(Map.of("challengeId", "x"));

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertNull(r.getBody());
    }

    @Test
    void registerBlankCredentialBeforeChallengeLookup400Not404AndNotConsumed() {
        String cid = fallbackChallenge();

        ResponseEntity<Map<String, String>> blank = controller.register(
                Map.of("challengeId", "never-issued", "credential", " "));
        assertEquals(HttpStatus.BAD_REQUEST, blank.getStatusCode());

        ResponseEntity<Map<String, String>> blankOnReal = controller.register(
                Map.of("challengeId", cid, "credential", " "));
        assertEquals(HttpStatus.BAD_REQUEST, blankOnReal.getStatusCode());

        // blank attempts did not consume the valid challenge
        ResponseEntity<Map<String, String>> ok = controller.register(
                Map.of("challengeId", cid, "credential", "cred-1"));
        assertEquals(HttpStatus.OK, ok.getStatusCode());
    }

    @Test
    void registerUnknownChallenge404ErrorMap() {
        ResponseEntity<Map<String, String>> r = controller.register(
                Map.of("challengeId", "nope", "credential", "cred"));

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals(Map.of("error", "challenge expired"), r.getBody());
    }

    @Test
    void registerDefaultUserStorageRoundtripAndConsumed() {
        String cid = fallbackChallenge();

        ResponseEntity<Map<String, String>> r = controller.register(
                Map.of("challengeId", cid, "credential", "cred-1"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals("user", r.getBody().get("username"));
        String regId = r.getBody().get("registrationId");
        assertEquals(UUID.fromString(regId).toString(), regId);

        // storage format pinned through public roundtrip
        ResponseEntity<List<Map<String, String>>> regs = controller.registrations("user");
        assertEquals(1, regs.getBody().size());
        assertEquals(regId, regs.getBody().get(0).get("registrationId"));
        assertEquals("user", regs.getBody().get(0).get("username"));

        // consumed
        ResponseEntity<Map<String, String>> second = controller.register(
                Map.of("challengeId", cid, "credential", "cred-1"));
        assertEquals(HttpStatus.NOT_FOUND, second.getStatusCode());
    }

    @Test
    void registrationsColonGuardAliceVsAlice2() {
        String aliceReg = controller.register(Map.of(
                "challengeId", fallbackChallenge(), "credential", "c-alice", "username", "alice"))
                .getBody().get("registrationId");
        String alice2Reg = controller.register(Map.of(
                "challengeId", fallbackChallenge(), "credential", "c-alice2", "username", "alice2"))
                .getBody().get("registrationId");

        Set<String> aliceIds = controller.registrations("alice").getBody().stream()
                .map(m -> m.get("registrationId")).collect(Collectors.toSet());
        assertEquals(Set.of(aliceReg), aliceIds);

        Set<String> alice2Ids = controller.registrations("alice2").getBody().stream()
                .map(m -> m.get("registrationId")).collect(Collectors.toSet());
        assertEquals(Set.of(alice2Reg), alice2Ids);
    }

    @Test
    void registrationsUnknownUser200Empty() {
        ResponseEntity<List<Map<String, String>>> r = controller.registrations("nobody");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(0, r.getBody().size());
    }

    @Test
    void revokeRemovesThenEmptyAndAbsentStill204() {
        String regId = controller.register(Map.of(
                "challengeId", fallbackChallenge(), "credential", "cred-1", "username", "bob"))
                .getBody().get("registrationId");

        ResponseEntity<Void> revoked = controller.revoke(regId);
        assertEquals(HttpStatus.NO_CONTENT, revoked.getStatusCode());
        assertEquals(0, controller.registrations("bob").getBody().size());

        ResponseEntity<Void> absent = controller.revoke("never-existed");
        assertEquals(HttpStatus.NO_CONTENT, absent.getStatusCode());
    }

    // ---------- authenticate ----------

    @Test
    void authenticateNulls400Empty() {
        ResponseEntity<Map<String, Object>> r1 = controller.authenticate(Map.of("credential", "cred"));
        assertEquals(HttpStatus.BAD_REQUEST, r1.getStatusCode());
        assertNull(r1.getBody());

        ResponseEntity<Map<String, Object>> r2 = controller.authenticate(Map.of("challengeId", "x"));
        assertEquals(HttpStatus.BAD_REQUEST, r2.getStatusCode());
        assertNull(r2.getBody());
    }

    @Test
    void authenticateUnknownChallenge404ErrorMap() {
        ResponseEntity<Map<String, Object>> r = controller.authenticate(
                Map.of("challengeId", "nope", "credential", "cred"));

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals(Map.of("error", "challenge expired"), r.getBody());
    }

    @Test
    void authenticateBlankCredentialEmptyRegistrationsFalseAndConsumed() {
        String cid = fallbackChallenge();

        ResponseEntity<Map<String, Object>> r = controller.authenticate(
                Map.of("challengeId", cid, "credential", ""));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Boolean.FALSE, r.getBody().get("success"));

        // consumed even on the false cell (deleteChallenge runs before ok computation)
        ResponseEntity<Map<String, Object>> second = controller.authenticate(
                Map.of("challengeId", cid, "credential", "cred"));
        assertEquals(HttpStatus.NOT_FOUND, second.getStatusCode());
    }

    @Test
    void authenticateBlankCredentialWithRegistrationTrueOrSemantics() {
        controller.register(Map.of(
                "challengeId", fallbackChallenge(), "credential", "cred-1", "username", "carol"));
        String cid = fallbackChallenge();

        ResponseEntity<Map<String, Object>> r = controller.authenticate(
                Map.of("challengeId", cid, "credential", " "));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Boolean.TRUE, r.getBody().get("success"));
    }

    @Test
    void authenticateNonBlankCredentialTrueEmptyRegistrations() {
        String cid = fallbackChallenge();

        ResponseEntity<Map<String, Object>> r = controller.authenticate(
                Map.of("challengeId", cid, "credential", "cred-x"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Boolean.TRUE, r.getBody().get("success"));
    }
}
