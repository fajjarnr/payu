package id.payu.security.annotation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Default-linkage pins for the security enums (loop 84). Sensitive.value
 * default STANDARD is the fallthrough branch DataMaskingAspect dispatches
 * on; Audited.level default INFO is pinned as a linkage contract only —
 * AuditAspect currently reads operation()/entityType() and never level().
 * Enum constant order itself is deliberately not pinned — dispatch is
 * identity-based (==), ordinal is used nowhere.
 */
class SecurityAnnotationDefaultsTest {

    @Test
    void auditedLevelDefaultsToInfo() throws Exception {
        assertThat(Audited.class.getMethod("level").getDefaultValue())
                .isEqualTo(AuditLevel.INFO);
    }

    @Test
    void sensitiveValueDefaultsToStandard() throws Exception {
        assertThat(Sensitive.class.getMethod("value").getDefaultValue())
                .isEqualTo(SensitivityLevel.STANDARD);
    }
}
