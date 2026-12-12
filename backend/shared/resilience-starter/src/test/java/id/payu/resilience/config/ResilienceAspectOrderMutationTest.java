package id.payu.resilience.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.spring6.circuitbreaker.configure.CircuitBreakerConfigurationProperties;
import io.github.resilience4j.spring6.retry.configure.RetryConfigurationProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;

/**
 * Loop 161 mutation pins (direct bean-method invocation — deterministic,
 * unlike minimal-context advisor races): the starter registry bean methods
 * swap the upstream aspect-order defaults (CB 2147483642 outside, Retry
 * 2147483643 inside) ONLY when the service has not set the orders
 * explicitly. End-to-end behavior (attempt counts) is pinned in
 * integration-service's IntegrationServiceRetryTest, whose context loads
 * auto-configurations the production way.
 */
class ResilienceAspectOrderMutationTest {

    private static <T> ObjectProvider<T> providerOf(T value) {
        return new ObjectProvider<>() {
            @Override
            public T getObject() throws BeansException {
                return value;
            }
        };
    }

    @Test
    void swapsOrdersWhenNotSetExplicitly() {
        var config = new ResilienceAutoConfiguration(new ResilienceProperties());
        var env = new MockEnvironment();
        var cbProps = new CircuitBreakerConfigurationProperties();
        var retryProps = new RetryConfigurationProperties();

        config.circuitBreakerRegistry(null, providerOf(cbProps), env);
        config.retryRegistry(null, providerOf(retryProps), env);

        assertThat(cbProps.getCircuitBreakerAspectOrder()).isEqualTo(2147483642);
        assertThat(retryProps.getRetryAspectOrder()).isEqualTo(2147483643);
    }

    @Test
    void explicitOrdersWinOverStarterDefaults() {
        var config = new ResilienceAutoConfiguration(new ResilienceProperties());
        var env = new MockEnvironment()
                .withProperty("resilience4j.circuitbreaker.circuit-breaker-aspect-order", "111")
                .withProperty("resilience4j.retry.retry-aspect-order", "222");
        var cbProps = new CircuitBreakerConfigurationProperties();
        var retryProps = new RetryConfigurationProperties();
        int cbBefore = cbProps.getCircuitBreakerAspectOrder();
        int retryBefore = retryProps.getRetryAspectOrder();

        config.circuitBreakerRegistry(null, providerOf(cbProps), env);
        config.retryRegistry(null, providerOf(retryProps), env);

        assertThat(cbProps.getCircuitBreakerAspectOrder()).isEqualTo(cbBefore);
        assertThat(retryProps.getRetryAspectOrder()).isEqualTo(retryBefore);
    }

    @Test
    void explicitCamelCaseOrderAlsoWins() {
        // Audit F1 (loop 161): Binder binds relaxed camelCase forms, so the
        // guard must see them as explicit too — containsProperty with the
        // exact kebab key would miss and overwrite the service setting.
        var config = new ResilienceAutoConfiguration(new ResilienceProperties());
        var env = new MockEnvironment()
                .withProperty("resilience4j.circuitbreaker.circuitBreakerAspectOrder", "111")
                .withProperty("resilience4j.retry.retryAspectOrder", "222");
        var cbProps = new CircuitBreakerConfigurationProperties();
        var retryProps = new RetryConfigurationProperties();
        int cbBefore = cbProps.getCircuitBreakerAspectOrder();
        int retryBefore = retryProps.getRetryAspectOrder();

        config.circuitBreakerRegistry(null, providerOf(cbProps), env);
        config.retryRegistry(null, providerOf(retryProps), env);

        assertThat(cbProps.getCircuitBreakerAspectOrder()).isEqualTo(cbBefore);
        assertThat(retryProps.getRetryAspectOrder()).isEqualTo(retryBefore);
    }

    @Test
    void absentAspectPropsBeansAreNoOp() {
        var config = new ResilienceAutoConfiguration(new ResilienceProperties());
        var env = new MockEnvironment();
        ObjectProvider<CircuitBreakerConfigurationProperties> emptyCb = providerOf(null);
        ObjectProvider<RetryConfigurationProperties> emptyRetry = providerOf(null);

        config.circuitBreakerRegistry(null, emptyCb, env);
        config.retryRegistry(null, emptyRetry, env);
        // reaching here without exception is the pin: starter-only contexts
        // (no upstream props beans) must not break registry creation.
    }
}
