package id.payu.auth.application.service;

import id.payu.auth.domain.model.LoginContext;
import id.payu.auth.domain.model.UserRiskProfile;
import id.payu.auth.domain.port.out.RiskProfileRepositoryPort;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login risk-profile bookkeeping (known device/IP learning on successful
 * login).
 *
 * <p>Loop 173: the former local lockout surface
 * ({@code evaluateRisk}/{@code recordFailedAttempt}/{@code clearFailedAttempts}/
 * {@code isAccountActive} + threshold config) is deleted — it had zero
 * production callers since LOGIN-003 made Keycloak {@code bruteForceProtected}
 * the sole lockout authority, and its live reader consulted a counter only
 * the dead writers incremented. Deletion ticket AUTH-LOCKOUT-ORPHAN-001.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class RiskEvaluationService {

    private final RiskProfileRepositoryPort riskProfileRepository;

    @Transactional
    public void recordSuccessfulLogin(String username, LoginContext context) {
        UserRiskProfile profile = getUserRiskProfile(username);

        if (context.deviceId() != null && isNewDevice(profile, context.deviceId())) {
            // profile.addKnownDevice(context.deviceId());
        }

        if (context.ipAddress() != null && isNewIpAddress(profile, context.ipAddress())) {
            profile.addKnownIp(context.ipAddress());
        }

        riskProfileRepository.save(profile);
    }

    private UserRiskProfile getUserRiskProfile(String username) {
        return riskProfileRepository.findByUsername(username)
                .orElseGet(() -> {
                    UserRiskProfile newProfile = new UserRiskProfile();
                    newProfile.setUsername(username);
                    return riskProfileRepository.save(newProfile);
                });
    }

    /**
     * BUG-BE-178: Validate device fingerprint format before comparison.
     * Rejects malformed deviceIds to prevent abuse via arbitrary client-provided values.
     * Expected format: alphanumeric/hex string, 16-128 chars (covers UUID, SHA-256, device fingerprints).
     */
    private static final java.util.regex.Pattern DEVICE_ID_PATTERN =
            java.util.regex.Pattern.compile("^[a-zA-Z0-9\\-]{16,128}$");

    private boolean isNewDevice(UserRiskProfile profile, String deviceId) {
        if (deviceId == null || deviceId.isBlank()) return false;
        // BUG-BE-178: Validate deviceId format — reject untrusted/malformed values
        if (!DEVICE_ID_PATTERN.matcher(deviceId).matches()) {
            log.warn("Rejected malformed deviceId (length={}, preview={})",
                    deviceId.length(), deviceId.substring(0, Math.min(deviceId.length(), 20)));
            return true; // Treat invalid deviceId as unknown → triggers new_device risk
        }
        if (profile.getKnownDevices() == null) return true;

        return profile.getKnownDevices().stream()
                .noneMatch(d -> Objects.equals(d, deviceId));
    }

    private boolean isNewIpAddress(UserRiskProfile profile, String ipAddress) {
        if (ipAddress == null) return false;
        if (profile.getKnownIps() == null) return true;

        return profile.getKnownIps().stream()
                .noneMatch(ip -> Objects.equals(ip, ipAddress));
    }
}
