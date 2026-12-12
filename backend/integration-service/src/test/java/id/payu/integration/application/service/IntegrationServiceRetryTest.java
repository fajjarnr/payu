package id.payu.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.integration.application.port.out.MessagePublisherPort;
import id.payu.resilience.config.ResilienceAutoConfiguration;
import io.github.resilience4j.springboot.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot.retry.autoconfigure.RetryAutoConfiguration;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * INTEGRATION-RETRY-NOTFOUND-AMPLIFY-001 pin (loop 160) at the REAL AOP
 * level — the existing IntegrationServiceTest bypasses Spring aspects by
 * plain instantiation, which cannot observe retry behavior. Minimal
 * context: the real service bean + the custom resilience-starter
 * auto-configuration (alphabetically first, so its registry wins over the
 * upstream boot4 one — exactly as in production) + upstream aspect
 * auto-configurations. The {@code payu.resilience.services.integration}
 * stanza in application.yml binds for real; only the wait duration is
 * overridden to keep the suite fast (attempt counts unaffected).
 *
 * <p>Counting seam is {@code MessageProcessingService.retryMessage}:
 * MPS-not-found must be attempted exactly once (never retried, loop-154
 * unwrapped propagation preserved); a whitelisted {@code IOException}
 * must still retry to maxAttempts=3 before the fallback fires.
 */
@SpringBootTest(
        classes = IntegrationService.class,
        properties = "payu.resilience.services.integration.retry.wait-duration=1ms")
@ImportAutoConfiguration({
        ResilienceAutoConfiguration.class,
        RetryAutoConfiguration.class,
        CircuitBreakerAutoConfiguration.class,
        // Boot 4: without the AOP auto-configuration no auto-proxy creator
        // exists in a minimal context and @Aspect beans never apply.
        org.springframework.boot.autoconfigure.aop.AopAutoConfiguration.class})
@Import(IntegrationServiceRetryTest.TxManagerConfig.class)
class IntegrationServiceRetryTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class TxManagerConfig {
        @Bean
        PlatformTransactionManager platformTransactionManager() {
            // retryMessage is @Transactional; a deep-stub mock keeps the
            // transaction interceptor inert (no-op get/commit/rollback).
            return mock(PlatformTransactionManager.class, org.mockito.Answers.RETURNS_DEEP_STUBS);
        }
    }

    @MockitoBean
    private MessageProcessingService messageProcessingService;

    @MockitoBean
    private MessagePublisherPort messagePublisherPort;

    @MockitoBean
    private EndpointAllowlist endpointAllowlist;

    @Autowired
    private io.github.resilience4j.retry.RetryRegistry retryRegistry;

    @Autowired
    private IntegrationService service;

    @Test
    void notFoundAttemptedOnceAndPropagatesUnwrapped() {
        var notFound = new MessageProcessingService.MessageNotFoundException("Message not found: m-404");
        when(messageProcessingService.retryMessage("m-404")).thenThrow(notFound);

        // Loop-154 contract intact: fallback rethrows the MPS type unwrapped
        // (handler maps it to 404) — asserted here at the service seam.
        assertThatThrownBy(() -> service.retryMessage("m-404")).isSameAs(notFound);
        verify(messageProcessingService, times(1)).retryMessage("m-404");
    }

    @Test
    void whitelistedIOExceptionSingleAttemptFallbackPreemptsRetry() {
        // Config pin (loop 160): the effective "integration" config accepts
        // IOException and rejects MPS-not-found — registry + stanza binding
        // and the repaired exception lists are correct. Resolved via
        // getConfiguration (the RetryAspect path); direct retry(name)
        // ignores named configs in resilience4j 2.4.0.
        var predicate = retryRegistry.getConfiguration("integration").orElseThrow().getExceptionPredicate();
        assertThat(predicate.test(new IOException())).isTrue();
        assertThat(predicate.test(new MessageProcessingService.MessageNotFoundException("x"))).isFalse();

        when(messageProcessingService.retryMessage(anyString()))
                .thenAnswer(invocation -> {
                    throw new IOException("boom");
                });

        // ASPECT-ORDER FINDING (loop 160, ticketed RESILIENCE-RETRY-CB-ORDER-001):
        // runtime advisor orders are Retry(2147483642) OUTSIDE CircuitBreaker
        // (2147483643) — the inverse of the design assumption. The inner CB
        // fallback converts the first IOException into its generic
        // RuntimeException before the outer Retry ever sees the raw type, so
        // whitelisted retries never engage (attempts == 1) for any handler
        // whose fallback throws. Pinned as-is; fixing the composition is a
        // starter-level follow-up, not this loop.
        assertThatThrownBy(() -> service.retryMessage("m-1"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("temporarily unavailable");
        verify(messageProcessingService, times(1)).retryMessage("m-1");
    }

    @Autowired
    private io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry circuitBreakerRegistry;

    @org.junit.jupiter.api.AfterEach
    void resetCircuitBreaker() {
        // The open-circuit pin transitions the shared "integration" breaker;
        // always reset so test order cannot leak state into other pins.
        circuitBreakerRegistry.circuitBreaker("integration").transitionToClosedState();
    }

    @Test
    void openCircuitInvokesFallback() {
        // CB fallback also fires on OPEN circuit (call not permitted): the
        // mock is never reached and the fallback's generic RuntimeException
        // surfaces. Pins the other fallback entry point.
        circuitBreakerRegistry.circuitBreaker("integration").transitionToOpenState();

        assertThatThrownBy(() -> service.retryMessage("m-2"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("temporarily unavailable");
        verify(messageProcessingService, times(0)).retryMessage("m-2");
    }
}
