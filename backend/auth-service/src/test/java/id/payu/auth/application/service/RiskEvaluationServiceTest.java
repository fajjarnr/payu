package id.payu.auth.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.auth.domain.port.out.RiskProfileRepositoryPort;
import id.payu.auth.domain.model.UserRiskProfile;
import id.payu.auth.domain.model.LoginContext;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Plain-instantiation characterization of the LIVE surface of
 * RiskEvaluationService (auth-service): recordSuccessfulLogin (called by
 * AuthController) and isAccountActive (called by SessionValidationService).
 *
 * <p>DELIBERATELY NOT PINNED: evaluateRisk / recordFailedAttempt /
 * clearFailedAttempts have ZERO production callers since LOGIN-003 moved
 * lockout authority to Keycloak bruteForceProtected. Ticket
 * AUTH-LOCKOUT-ORPHAN-001 records the decision "Jangan unit-test threshold 5
 * pada logika mati" pending delete-vs-IT proof, so those dead paths are
 * excluded here and must not be characterized until that ticket resolves.
 * isAccountActive cells below pin the live reader (threshold read from the
 * injected field) without endorsing the orphaned writer path.
 *
 * <p>All nine @Value fields are set explicitly in setUp (plain instantiation
 * leaves int/boolean at Java defaults, which would silently zero every
 * threshold); annotation defaults are 50/false/5/40/30/20/25/22/6, and the
 * container profile overrides mfa-threshold to 101 — not claimed here.
 * @Transactional is bypassed by direct calls.
 */
class RiskEvaluationServiceTest {

    private RiskEvaluationService service;
    private RiskProfileRepositoryPort repo;

    @BeforeEach
    void setUp() {
        repo = mock(RiskProfileRepositoryPort.class);
        when(repo.save(any(UserRiskProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        service = new RiskEvaluationService(repo);
        ReflectionTestUtils.setField(service, "mfaThreshold", 50);
        ReflectionTestUtils.setField(service, "mfaEnabled", false);
        ReflectionTestUtils.setField(service, "lockoutThreshold", 5);
        ReflectionTestUtils.setField(service, "newDeviceRisk", 40);
        ReflectionTestUtils.setField(service, "newIpRisk", 30);
        ReflectionTestUtils.setField(service, "failedAttemptsRisk", 20);
        ReflectionTestUtils.setField(service, "unusualTimeRisk", 25);
        ReflectionTestUtils.setField(service, "unusualHoursStart", 22);
        ReflectionTestUtils.setField(service, "unusualHoursEnd", 6);
    }

    private UserRiskProfile profileFixture(int failedAttempts) {
        UserRiskProfile profile = new UserRiskProfile();
        profile.setUsername("budi");
        profile.setFailedAttempts(failedAttempts);
        profile.setKnownDevices(new java.util.HashSet<>());
        profile.setKnownIps(new java.util.HashSet<>());
        return profile;
    }

    private LoginContext context(String deviceId, String ipAddress) {
        return new LoginContext("budi", ipAddress, deviceId, "UA", 0L);
    }

    // ---------- recordSuccessfulLogin ----------

    @Test
    void successfulLoginNewIpAddedFailsResetDeviceQuirkNotAdded() {
        UserRiskProfile profile = profileFixture(3);
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profile));

        service.recordSuccessfulLogin("budi", context("valid-device-1234567", "203.0.113.9"));

        ArgumentCaptor<UserRiskProfile> captor = ArgumentCaptor.forClass(UserRiskProfile.class);
        verify(repo).save(captor.capture());
        UserRiskProfile saved = captor.getValue();
        assertEquals(0, saved.getFailedAttempts());
        assertEquals(Set.of("203.0.113.9"), saved.getKnownIps());
        // device-add line is commented out in production: knownDevices stays empty
        assertEquals(Set.of(), saved.getKnownDevices());
    }

    @Test
    void successfulLoginKnownIpNotDuplicated() {
        UserRiskProfile profile = profileFixture(2);
        profile.setKnownIps(new java.util.HashSet<>(Set.of("203.0.113.9")));
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profile));

        service.recordSuccessfulLogin("budi", context(null, "203.0.113.9"));

        ArgumentCaptor<UserRiskProfile> captor = ArgumentCaptor.forClass(UserRiskProfile.class);
        verify(repo).save(captor.capture());
        assertEquals(Set.of("203.0.113.9"), captor.getValue().getKnownIps());
        assertEquals(0, captor.getValue().getFailedAttempts());
    }

    @Test
    void successfulLoginNullDeviceAndIpSkipsAddsStillResetsAndSaves() {
        UserRiskProfile profile = profileFixture(4);
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profile));

        service.recordSuccessfulLogin("budi", context(null, null));

        ArgumentCaptor<UserRiskProfile> captor = ArgumentCaptor.forClass(UserRiskProfile.class);
        verify(repo).save(captor.capture());
        assertEquals(0, captor.getValue().getFailedAttempts());
        assertEquals(Set.of(), captor.getValue().getKnownIps());
        assertEquals(Set.of(), captor.getValue().getKnownDevices());
    }

    @Test
    void successfulLoginAbsentProfileCreatesIdentitySavedTwice() {
        when(repo.findByUsername("budi")).thenReturn(Optional.empty());

        service.recordSuccessfulLogin("budi", context(null, "198.51.100.7"));

        ArgumentCaptor<UserRiskProfile> captor = ArgumentCaptor.forClass(UserRiskProfile.class);
        verify(repo, times(2)).save(captor.capture());
        List<UserRiskProfile> saves = captor.getAllValues();
        assertSame(saves.get(0), saves.get(1));
        assertEquals("budi", saves.get(1).getUsername());
        assertEquals(0, saves.get(1).getFailedAttempts());
        assertEquals(Set.of("198.51.100.7"), saves.get(1).getKnownIps());
    }

    // ---------- isAccountActive (live reader) ----------

    @Test
    void isAccountActiveAbsentProfileTrueNeverSaves() {
        when(repo.findByUsername("ghost")).thenReturn(Optional.empty());

        assertTrue(service.isAccountActive("ghost"));
        verify(repo, never()).save(any());
    }

    @Test
    void isAccountActiveBelowThresholdTrue() {
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profileFixture(4)));

        assertTrue(service.isAccountActive("budi"));
    }

    @Test
    void isAccountActiveAtThresholdFalseBoundary() {
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profileFixture(5)));

        assertFalse(service.isAccountActive("budi"));
    }

    @Test
    void isAccountActiveAboveThresholdFalse() {
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profileFixture(9)));

        assertFalse(service.isAccountActive("budi"));
    }

    @Test
    void isAccountActiveCustomThresholdFieldUsed() {
        ReflectionTestUtils.setField(service, "lockoutThreshold", 3);
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profileFixture(2)));
        assertTrue(service.isAccountActive("budi"));

        when(repo.findByUsername("budi")).thenReturn(Optional.of(profileFixture(3)));
        assertFalse(service.isAccountActive("budi"));
    }

    @Test
    void isAccountActiveNegativeFailsTrue() {
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profileFixture(-1)));

        assertTrue(service.isAccountActive("budi"));
    }
}
