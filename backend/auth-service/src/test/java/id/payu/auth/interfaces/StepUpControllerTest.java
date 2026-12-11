package id.payu.auth.interfaces;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.auth.adapter.persistence.entity.UserPinEntity;
import id.payu.auth.adapter.persistence.repository.UserPinRepository;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

/**
 * Plain-instantiation characterization of StepUpController (auth-service).
 *
 * <p>Manual mocks only (no MockitoExtension): opsForValue() is stubbed
 * per-test only where Redis is actually reached, avoiding strict-stubbing
 * failures on guard cells. Consumption pins use the throwing-Redis fallback
 * roundtrip (the in-memory fallback always executes its remove; a mock
 * redis.delete is a no-op and could never prove consumption).
 *
 * <p>The no-'|' stored-value 404 branch is unreachable through the public
 * API (challenge always writes "user|digest"); it is seeded via reflection
 * into the private fallback map (unique key, removed in-test) and
 * characterizes a defensive/corruption branch only. Null-request verify and
 * empty-string fields: guards are == null only, so "" proceeds (pinned).
 * BYPASSED: Spring binding (@RequestBody records have no validation
 * annotations in effect on direct calls), filters/AOP.
 */
class StepUpControllerTest {

    private StepUpController controller;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;
    private UserPinRepository pinRepo;
    private Argon2PasswordEncoder encoder;

    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        pinRepo = mock(UserPinRepository.class);
        encoder = mock(Argon2PasswordEncoder.class);
        controller = new StepUpController(redis, pinRepo, encoder);
    }

    private UserPinEntity pinFixture(int failedAttempts, LocalDateTime lockedUntil) {
        UserPinEntity pin = new UserPinEntity();
        pin.setPinHash("argon-hash");
        pin.setFailedAttempts(failedAttempts);
        pin.setLockedUntil(lockedUntil);
        return pin;
    }

    private void stubRedisStored(String challengeId, String stored) {
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get("stepup:challenge:" + challengeId)).thenReturn(stored);
    }

    // ---------- challenge ----------

    @Test
    void challengeNullUserId400EmptyBody() {
        ResponseEntity<StepUpController.ChallengeResponse> r =
                controller.challenge(new StepUpController.ChallengeRequest(null, "d1"));

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertNull(r.getBody());
        verifyNoInteractions(redis, pinRepo, encoder);
    }

    @Test
    void challengeNullDigest400EmptyBody() {
        ResponseEntity<StepUpController.ChallengeResponse> r =
                controller.challenge(new StepUpController.ChallengeRequest("user-1", null));

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertNull(r.getBody());
        verifyNoInteractions(redis);
    }

    @Test
    void challengeHappyCaptorKeyTiedToResponseValueAndTtl() {
        when(redis.opsForValue()).thenReturn(ops);
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);

        ResponseEntity<StepUpController.ChallengeResponse> r =
                controller.challenge(new StepUpController.ChallengeRequest("user-1", "digest-1"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(180L, r.getBody().ttlSeconds());
        verify(ops).set(key.capture(), value.capture(), ttl.capture());
        assertEquals("stepup:challenge:" + r.getBody().challengeId(), key.getValue());
        assertEquals("user-1|digest-1", value.getValue());
        assertEquals(Duration.ofSeconds(180), ttl.getValue());
    }

    @Test
    void challengeEmptyStringsProceedNullOnlyGuard() {
        when(redis.opsForValue()).thenReturn(ops);
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);

        ResponseEntity<StepUpController.ChallengeResponse> r =
                controller.challenge(new StepUpController.ChallengeRequest("", ""));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(ops).set(any(String.class), value.capture(), any(Duration.class));
        assertEquals("|", value.getValue());
    }

    @Test
    void challengeRedisThrowFallsBackStillOk() {
        when(redis.opsForValue()).thenReturn(ops);
        doThrow(new RuntimeException("redis down")).when(ops).set(any(), any(), any(Duration.class));

        ResponseEntity<StepUpController.ChallengeResponse> r =
                controller.challenge(new StepUpController.ChallengeRequest("user-1", "digest-1"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(180L, r.getBody().ttlSeconds());
    }

    // ---------- verify guards / lookup ----------

    @Test
    void verifyAnyNull400FalseBody() {
        ResponseEntity<StepUpController.VerifyResponse> r1 =
                controller.verify(new StepUpController.VerifyRequest(null, "123456", "d1"));
        assertEquals(HttpStatus.BAD_REQUEST, r1.getStatusCode());
        assertEquals(false, r1.getBody().verified());

        ResponseEntity<StepUpController.VerifyResponse> r2 =
                controller.verify(new StepUpController.VerifyRequest("cid-1", null, "d1"));
        assertEquals(HttpStatus.BAD_REQUEST, r2.getStatusCode());
        assertEquals(false, r2.getBody().verified());

        ResponseEntity<StepUpController.VerifyResponse> r3 =
                controller.verify(new StepUpController.VerifyRequest("cid-1", "123456", null));
        assertEquals(HttpStatus.BAD_REQUEST, r3.getStatusCode());
        assertEquals(false, r3.getBody().verified());

        verifyNoInteractions(redis, pinRepo, encoder);
    }

    @Test
    void verifyUnknownChallenge404False() {
        stubRedisStored("cid-unknown", null);

        ResponseEntity<StepUpController.VerifyResponse> r =
                controller.verify(new StepUpController.VerifyRequest("cid-unknown", "123456", "digest-1"));

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals(false, r.getBody().verified());
        verifyNoInteractions(pinRepo, encoder);
    }

    @Test
    void verifyStoredWithoutSeparator404ViaReflectionSeed() throws Exception {
        String key = "seeded-no-sep-" + java.util.UUID.randomUUID();
        Field mapField = null;
        Object fallback = null;
        for (Class<?> inner : StepUpController.class.getDeclaredClasses()) {
            if (inner.getSimpleName().equals("InMemoryFallback")) {
                fallback = inner;
            }
        }
        assertTrue(fallback != null, "InMemoryFallback nested class present");
        mapField = ((Class<?>) fallback).getDeclaredField("MAP");
        mapField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, String> map = (Map<String, String>) mapField.get(null);
        map.put(key, "noseparatorhere");
        try {
            stubRedisStored(key, null);
            ResponseEntity<StepUpController.VerifyResponse> r =
                    controller.verify(new StepUpController.VerifyRequest(key, "123456", "digest-1"));

            assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
            assertEquals(false, r.getBody().verified());
            verifyNoInteractions(pinRepo, encoder);
        } finally {
            map.remove(key);
        }
    }

    @Test
    void verifyDigestMismatch200FalseBeforePinLookup() {
        stubRedisStored("cid-1", "user-1|digest-1");

        ResponseEntity<StepUpController.VerifyResponse> r =
                controller.verify(new StepUpController.VerifyRequest("cid-1", "123456", "tampered"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(false, r.getBody().verified());
        verifyNoInteractions(pinRepo, encoder);
    }

    @Test
    void verifyNoPinRow200False() {
        stubRedisStored("cid-1", "user-1|digest-1");
        when(pinRepo.findById("user-1")).thenReturn(Optional.empty());

        ResponseEntity<StepUpController.VerifyResponse> r =
                controller.verify(new StepUpController.VerifyRequest("cid-1", "123456", "digest-1"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(false, r.getBody().verified());
        verify(pinRepo).findById("user-1");
        verifyNoInteractions(encoder);
    }

    // ---------- lockout ----------

    @Test
    void verifyLockedFuture423FailsUnchangedSaveNever() {
        stubRedisStored("cid-1", "user-1|digest-1");
        UserPinEntity pin = pinFixture(1, LocalDateTime.now().plusMinutes(10));
        when(pinRepo.findById("user-1")).thenReturn(Optional.of(pin));

        ResponseEntity<StepUpController.VerifyResponse> r =
                controller.verify(new StepUpController.VerifyRequest("cid-1", "123456", "digest-1"));

        assertEquals(HttpStatus.LOCKED, r.getStatusCode());
        assertEquals(false, r.getBody().verified());
        assertEquals(1, pin.getFailedAttempts());
        verify(pinRepo, never()).save(any());
        verifyNoInteractions(encoder);
    }

    @Test
    void verifyWrongPin0to1NoLock() {
        stubRedisStored("cid-1", "user-1|digest-1");
        UserPinEntity pin = pinFixture(0, null);
        when(pinRepo.findById("user-1")).thenReturn(Optional.of(pin));
        when(encoder.matches("000000", "argon-hash")).thenReturn(false);

        ResponseEntity<StepUpController.VerifyResponse> r =
                controller.verify(new StepUpController.VerifyRequest("cid-1", "000000", "digest-1"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(false, r.getBody().verified());
        ArgumentCaptor<UserPinEntity> captor = ArgumentCaptor.forClass(UserPinEntity.class);
        verify(pinRepo).save(captor.capture());
        assertSame(pin, captor.getValue());
        assertEquals(1, captor.getValue().getFailedAttempts());
        assertNull(captor.getValue().getLockedUntil());
    }

    @Test
    void verifyWrongPin1to2NoLockThresholdExact() {
        stubRedisStored("cid-1", "user-1|digest-1");
        UserPinEntity pin = pinFixture(1, null);
        when(pinRepo.findById("user-1")).thenReturn(Optional.of(pin));
        when(encoder.matches("000000", "argon-hash")).thenReturn(false);

        controller.verify(new StepUpController.VerifyRequest("cid-1", "000000", "digest-1"));

        ArgumentCaptor<UserPinEntity> captor = ArgumentCaptor.forClass(UserPinEntity.class);
        verify(pinRepo).save(captor.capture());
        assertEquals(2, captor.getValue().getFailedAttempts());
        assertNull(captor.getValue().getLockedUntil());
    }

    @Test
    void verifyWrongPin2to3Locks15MinutesWindow() {
        stubRedisStored("cid-1", "user-1|digest-1");
        UserPinEntity pin = pinFixture(2, null);
        when(pinRepo.findById("user-1")).thenReturn(Optional.of(pin));
        when(encoder.matches("000000", "argon-hash")).thenReturn(false);

        LocalDateTime before = LocalDateTime.now().plusMinutes(15);
        controller.verify(new StepUpController.VerifyRequest("cid-1", "000000", "digest-1"));
        LocalDateTime after = LocalDateTime.now().plusMinutes(15);

        ArgumentCaptor<UserPinEntity> captor = ArgumentCaptor.forClass(UserPinEntity.class);
        verify(pinRepo).save(captor.capture());
        assertEquals(3, captor.getValue().getFailedAttempts());
        LocalDateTime lockedUntil = captor.getValue().getLockedUntil();
        assertTrue(lockedUntil != null && !lockedUntil.isBefore(before) && !lockedUntil.isAfter(after));
    }

    // ---------- success + consumption (fallback roundtrip) ----------

    @Test
    void verifySuccessResetsPresetFails2AndPastLockThenConsumed() {
        // throwing-redis roundtrip: challenge lands in fallback, verify reads fallback
        when(redis.opsForValue()).thenReturn(ops);
        doThrow(new RuntimeException("redis down")).when(ops).set(any(), any(), any(Duration.class));
        doThrow(new RuntimeException("redis down")).when(ops).get(any(String.class));

        ResponseEntity<StepUpController.ChallengeResponse> challenge =
                controller.challenge(new StepUpController.ChallengeRequest("user-1", "digest-1"));
        String cid = challenge.getBody().challengeId();

        UserPinEntity pin = pinFixture(2, LocalDateTime.now().minusMinutes(5));
        when(pinRepo.findById("user-1")).thenReturn(Optional.of(pin));
        when(encoder.matches("123456", "argon-hash")).thenReturn(true);

        ResponseEntity<StepUpController.VerifyResponse> r =
                controller.verify(new StepUpController.VerifyRequest(cid, "123456", "digest-1"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(true, r.getBody().verified());
        ArgumentCaptor<UserPinEntity> captor = ArgumentCaptor.forClass(UserPinEntity.class);
        verify(pinRepo).save(captor.capture());
        assertEquals(0, captor.getValue().getFailedAttempts());
        assertNull(captor.getValue().getLockedUntil());

        // consumed: fallback removed by success path
        ResponseEntity<StepUpController.VerifyResponse> second =
                controller.verify(new StepUpController.VerifyRequest(cid, "123456", "digest-1"));
        assertEquals(HttpStatus.NOT_FOUND, second.getStatusCode());
        assertEquals(false, second.getBody().verified());
    }

    @Test
    void verifyFailureDoesNotConsumeThenCorrectPinSucceeds() {
        when(redis.opsForValue()).thenReturn(ops);
        doThrow(new RuntimeException("redis down")).when(ops).set(any(), any(), any(Duration.class));
        doThrow(new RuntimeException("redis down")).when(ops).get(any(String.class));

        String cid = controller.challenge(new StepUpController.ChallengeRequest("user-1", "digest-1"))
                .getBody().challengeId();

        UserPinEntity pin = pinFixture(0, null);
        when(pinRepo.findById("user-1")).thenReturn(Optional.of(pin));
        when(encoder.matches("000000", "argon-hash")).thenReturn(false);
        when(encoder.matches("123456", "argon-hash")).thenReturn(true);

        ResponseEntity<StepUpController.VerifyResponse> wrong =
                controller.verify(new StepUpController.VerifyRequest(cid, "000000", "digest-1"));
        assertEquals(false, wrong.getBody().verified());

        ResponseEntity<StepUpController.VerifyResponse> right =
                controller.verify(new StepUpController.VerifyRequest(cid, "123456", "digest-1"));
        assertEquals(HttpStatus.OK, right.getStatusCode());
        assertEquals(true, right.getBody().verified());
    }

    @Test
    void verifySuccessDeletesRedisKeyCaptor() {
        stubRedisStored("cid-9", "user-1|digest-1");
        UserPinEntity pin = pinFixture(0, null);
        when(pinRepo.findById("user-1")).thenReturn(Optional.of(pin));
        when(encoder.matches(eq("123456"), eq("argon-hash"))).thenReturn(true);

        ResponseEntity<StepUpController.VerifyResponse> r =
                controller.verify(new StepUpController.VerifyRequest("cid-9", "123456", "digest-1"));

        assertEquals(true, r.getBody().verified());
        verify(redis).delete("stepup:challenge:cid-9");
    }
}
