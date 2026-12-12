package id.payu.resilience.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.TestPropertySource;

/**
 * Loop 160 audit pins (F1/F2):
 *
 * <p>F2 — a {@code payu.resilience.services.*} stanza that sets ONLY
 * {@code max-attempts} (the live account-service shape) still inherits the
 * field-initializer exception lists from {@code ResilienceProperties.Retry},
 * and the repaired builder now honors them: the service predicate accepts
 * IOException-family failures and rejects everything else. (Before the
 * repair these instances were retry-all.)
 *
 * <p>F1 — circuit-breaker ignores compose: with two configured ignore
 * classes BOTH must be ignored (the builder's per-call replace semantics
 * previously kept only the last). JDK classes are used because api-common
 * exception types are not on this starter's test classpath.
 */
@SpringBootTest(classes = ResilienceServiceConfigBindingTest.TestConfiguration.class)
@ImportAutoConfiguration(ResilienceAutoConfiguration.class)
@TestPropertySource(properties = {
        "payu.resilience.enabled=true",
        "payu.resilience.services.authService.retry.max-attempts=2",
        "payu.resilience.circuit-breaker.ignore-exception-class-names=java.io.IOException,java.net.ConnectException"
})
class ResilienceServiceConfigBindingTest {

    @Autowired
    private RetryRegistry retryRegistry;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Configuration
    static class TestConfiguration {
    }

    @Test
    void partialServiceStanzaInheritsDefaultExceptionLists() {
        // Loop 160 note: assert via getConfiguration(name) — the path the
        // RetryAspect actually uses. Direct retry(name) in resilience4j
        // 2.4.0 IGNORES the named configuration and always builds from the
        // default config (bytecode-verified: retry(name) delegates to
        // retry(name, getDefaultConfig())), so it must not be used here.
        var config = retryRegistry.getConfiguration("authService").orElseThrow();
        assertThat(config.getMaxAttempts()).isEqualTo(2);
        var predicate = config.getExceptionPredicate();
        assertThat(predicate.test(new java.io.IOException())).isTrue();
        assertThat(predicate.test(new java.net.ConnectException())).isTrue();
        assertThat(predicate.test(new IllegalStateException())).isFalse();
        assertThat(predicate.test(new RuntimeException())).isFalse();
    }

    @Test
    void circuitBreakerIgnoresEveryConfiguredClass() {
        var config = circuitBreakerRegistry.circuitBreaker("default").getCircuitBreakerConfig();
        var ignorePredicate = config.getIgnoreExceptionPredicate();
        assertThat(ignorePredicate.test(new java.io.IOException())).isTrue();
        assertThat(ignorePredicate.test(new java.net.ConnectException())).isTrue();
        assertThat(ignorePredicate.test(new IllegalStateException())).isFalse();
    }
}
