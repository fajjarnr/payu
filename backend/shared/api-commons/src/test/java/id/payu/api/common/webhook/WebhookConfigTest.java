package id.payu.api.common.webhook;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Defaults + delegation + {@code validateSecret} fail-closed pins for
 * {@link WebhookConfig} (loop 80). validateSecret reads the env var
 * SPRING_PROFILES_ACTIVE first and only falls back to the system property
 * when the env var is absent ({@code WebhookConfig:86-87}); env cannot be
 * set from a Java test, so sysprop-driven cases are gated on the env var
 * being absent (aborted, never failed, when present).
 *
 * <p>Pinned today but ticketed (WEBHOOK-PROFILE-CASE-001): the prod-like
 * profile test is case-sensitive substring matching, so {@code PROD} bypasses
 * the fail-closed gate. Characterization only.
 */
class WebhookConfigTest {

    private static final String DEV_SECRET =
            "payu-webhook-dev-secret-CHANGE-ME-IN-PRODUCTION-2026";

    @AfterEach
    void clearProfileProperty() {
        System.clearProperty("spring.profiles.active");
    }

    private boolean envAbsent() {
        return System.getenv("SPRING_PROFILES_ACTIVE") == null;
    }

    private boolean envProdLike() {
        String active = System.getenv("SPRING_PROFILES_ACTIVE");
        return active != null && java.util.Set.of("prod", "container", "staging", "production")
                .stream().anyMatch(active::contains);
    }

    @Test
    void nestedDefaultsExact() {
        WebhookConfig config = new WebhookConfig();

        assertThat(config.getSecret()).isEqualTo(DEV_SECRET);
        assertThat(config.getToleranceSeconds()).isEqualTo(300);
        assertThat(config.getIdempotencyTtlHours()).isEqualTo(24);
        assertThat(config.getRetryMaxAttempts()).isEqualTo(3);
        assertThat(config.getRetryInitialDelayMs()).isEqualTo(1000L);
        assertThat(config.getKafkaTopic()).isEqualTo("payu.webhook.events.v1");
    }

    @Test
    void delegatingGettersReflectNestedSetters() {
        WebhookConfig config = new WebhookConfig();

        config.getSecurity().setSecret("s3cret");
        config.getSecurity().setToleranceSeconds(120);
        config.getIdempotency().setTtlHours(48);
        config.getRetry().setMaxAttempts(5);
        config.getRetry().setInitialDelayMs(2500L);
        config.getKafka().setTopic("custom.topic.v1");

        assertThat(config.getSecret()).isEqualTo("s3cret");
        assertThat(config.getToleranceSeconds()).isEqualTo(120);
        assertThat(config.getIdempotencyTtlHours()).isEqualTo(48);
        assertThat(config.getRetryMaxAttempts()).isEqualTo(5);
        assertThat(config.getRetryInitialDelayMs()).isEqualTo(2500L);
        assertThat(config.getKafkaTopic()).isEqualTo("custom.topic.v1");
    }

    @Test
    void customSecretNeverThrowsEvenInProdLikeProfile() {
        WebhookConfig config = new WebhookConfig();
        config.getSecurity().setSecret("a-strong-unique-secret");
        System.setProperty("spring.profiles.active", "prod");

        assertThatCode(config::validateSecret).doesNotThrowAnyException();
    }

    @Test
    void defaultSecretWithoutProdProfileOnlyWarns() {
        assumeTrue(envAbsent());
        System.setProperty("spring.profiles.active", "dev");

        assertThatCode(new WebhookConfig()::validateSecret).doesNotThrowAnyException();
    }

    @Test
    void defaultSecretInProdLikeProfilesFailsClosed() {
        assumeTrue(envAbsent());
        for (String profile : new String[] {"prod", "container", "staging", "production", "preprod"}) {
            System.setProperty("spring.profiles.active", profile);
            assertThatThrownBy(new WebhookConfig()::validateSecret)
                    .as("profile %s must fail closed", profile)
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void profileMatchIsCaseInsensitiveUppercaseProdFailsClosed() {
        assumeTrue(envAbsent());
        // WEBHOOK-PROFILE-CASE-001 fixed: profile matching is case-insensitive,
        // so SPRING_PROFILES_ACTIVE=PROD no longer bypasses the fail-closed gate.
        for (String profile : new String[] {"PROD", "Prod", "STAGING", "Production"}) {
            System.setProperty("spring.profiles.active", profile);
            assertThatThrownBy(new WebhookConfig()::validateSecret)
                    .as("profile %s must fail closed", profile)
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void envVarPresentGovernsOutcome() {
        assumeTrue(!envAbsent());
        System.setProperty("spring.profiles.active", "dev");

        if (envProdLike()) {
            assertThatThrownBy(new WebhookConfig()::validateSecret)
                    .isInstanceOf(IllegalStateException.class);
        } else {
            assertThatCode(new WebhookConfig()::validateSecret).doesNotThrowAnyException();
        }
    }
}
