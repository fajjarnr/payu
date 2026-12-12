package id.payu.auth.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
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

/**
 * Plain-instantiation characterization of the LIVE surface of
 * RiskEvaluationService (auth-service): recordSuccessfulLogin only
 * (called by AuthController).
 *
 * <p>Loop 173 (AUTH-LOCKOUT-ORPHAN-001 resolved, option b): the former
 * local lockout surface (evaluateRisk / recordFailedAttempt /
 * clearFailedAttempts / isAccountActive + threshold config + the
 * failedAttempts counter) is DELETED — zero production callers since
 * LOGIN-003 made Keycloak bruteForceProtected the sole lockout authority.
 * The loop-137 isAccountActive pins are removed with the reader; they
 * pinned threshold semantics on state only dead writers incremented.
 * @Transactional is bypassed by direct calls.
 */class RiskEvaluationServiceTest {

    private RiskEvaluationService service;
    private RiskProfileRepositoryPort repo;

    @BeforeEach
    void setUp() {
        repo = mock(RiskProfileRepositoryPort.class);
        when(repo.save(any(UserRiskProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        service = new RiskEvaluationService(repo);
    }

    private UserRiskProfile profileFixture() {
        UserRiskProfile profile = new UserRiskProfile();
        profile.setUsername("budi");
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
        UserRiskProfile profile = profileFixture();
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profile));

        service.recordSuccessfulLogin("budi", context("valid-device-1234567", "203.0.113.9"));

        ArgumentCaptor<UserRiskProfile> captor = ArgumentCaptor.forClass(UserRiskProfile.class);
        verify(repo).save(captor.capture());
        UserRiskProfile saved = captor.getValue();
        assertEquals(Set.of("203.0.113.9"), saved.getKnownIps());
        // device-add line is commented out in production: knownDevices stays empty
        assertEquals(Set.of(), saved.getKnownDevices());
    }

    @Test
    void successfulLoginKnownIpNotDuplicated() {
        UserRiskProfile profile = profileFixture();
        profile.setKnownIps(new java.util.HashSet<>(Set.of("203.0.113.9")));
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profile));

        service.recordSuccessfulLogin("budi", context(null, "203.0.113.9"));

        ArgumentCaptor<UserRiskProfile> captor = ArgumentCaptor.forClass(UserRiskProfile.class);
        verify(repo).save(captor.capture());
        assertEquals(Set.of("203.0.113.9"), captor.getValue().getKnownIps());
    }

    @Test
    void successfulLoginNullDeviceAndIpSkipsAddsStillResetsAndSaves() {
        UserRiskProfile profile = profileFixture();
        when(repo.findByUsername("budi")).thenReturn(Optional.of(profile));

        service.recordSuccessfulLogin("budi", context(null, null));

        ArgumentCaptor<UserRiskProfile> captor = ArgumentCaptor.forClass(UserRiskProfile.class);
        verify(repo).save(captor.capture());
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
        assertEquals(Set.of("198.51.100.7"), saves.get(1).getKnownIps());
    }

}
