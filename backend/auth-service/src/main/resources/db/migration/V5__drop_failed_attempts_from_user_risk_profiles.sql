-- Loop 173 (AUTH-LOCKOUT-ORPHAN-001): local failed-attempt counter removed.
-- Keycloak bruteForceProtected is the sole lockout authority since LOGIN-003;
-- the counter had no live writer (recordFailedAttempt deleted as orphan).
-- NOTE: user_pins.failed_attempts (PIN counter, V4) is a separate live
-- mechanism and is intentionally untouched.
ALTER TABLE user_risk_profiles DROP COLUMN IF EXISTS failed_attempts;
