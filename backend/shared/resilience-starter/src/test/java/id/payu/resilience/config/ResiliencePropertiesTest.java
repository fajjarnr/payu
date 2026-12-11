package id.payu.resilience.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Default-value characterization of {@link ResilienceProperties} and
 * {@link SlidingWindowType} (loop 79), mirroring the SagaProperties
 * defaults-pin precedent: nested objects are pre-instantiated, services
 * map starts null.
 */
class ResiliencePropertiesTest {

    @Test
    void prefixAndSlidingWindowValues() {
        assertThat(ResilienceProperties.class.getAnnotation(ConfigurationProperties.class).prefix())
                .isEqualTo("payu.resilience");
        assertThat(SlidingWindowType.values())
                .containsExactly(SlidingWindowType.COUNT_BASED, SlidingWindowType.TIME_BASED);
    }

    @Test
    void circuitBreakerDefaults() {
        var cb = new ResilienceProperties().getCircuitBreaker();

        assertThat(cb.getFailureRateThreshold()).isEqualTo(50f);
        assertThat(cb.getWaitDurationInOpenState()).isEqualTo(Duration.ofSeconds(10));
        assertThat(cb.getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(5);
        assertThat(cb.getSlidingWindowSize()).isEqualTo(100);
        assertThat(cb.getMinimumNumberOfCalls()).isEqualTo(10);
        assertThat(cb.getSlidingWindowType()).isEqualTo(SlidingWindowType.COUNT_BASED);
        assertThat(cb.isAutomaticTransitionFromOpenToHalfOpenEnabled()).isTrue();
        assertThat(cb.getSlowCallRateThreshold()).isEqualTo(80f);
        assertThat(cb.getSlowCallDurationThreshold()).isEqualTo(Duration.ofSeconds(2));
        assertThat(cb.getIgnoreExceptionClassNames()).containsExactly(
                "id.payu.api.common.exception.BusinessException",
                "id.payu.api.common.exception.ValidationException",
                "id.payu.api.common.exception.ResourceNotFoundException");
    }

    @Test
    void retryDefaults() {
        var retry = new ResilienceProperties().getRetry();

        assertThat(retry.getMaxAttempts()).isEqualTo(3);
        assertThat(retry.getWaitDuration()).isEqualTo(Duration.ofSeconds(1));
        assertThat(retry.isEnableExponentialBackoff()).isTrue();
        assertThat(retry.getExponentialBackoffMultiplier()).isEqualTo(2.0);
        assertThat(retry.isRandomizeWait()).isFalse();
        assertThat(retry.getRetryExceptionClassNames()).containsExactly(
                "java.io.IOException",
                "java.net.SocketTimeoutException",
                "java.net.ConnectException");
        assertThat(retry.getIgnoreExceptionClassNames()).containsExactly(
                "id.payu.api.common.exception.BusinessException",
                "id.payu.api.common.exception.ValidationException",
                "id.payu.api.common.exception.ResourceNotFoundException",
                "id.payu.api.common.exception.ConflictException");
    }

    @Test
    void bulkheadTimeLimiterRateLimiterDefaults() {
        ResilienceProperties props = new ResilienceProperties();

        assertThat(props.getBulkhead().getMaxConcurrentCalls()).isEqualTo(20);
        assertThat(props.getBulkhead().getMaxWaitDuration()).isEqualTo(Duration.ofMillis(500));
        assertThat(props.getBulkhead().getMaxThreadPoolSize()).isEqualTo(20);
        assertThat(props.getBulkhead().getCoreThreadPoolSize()).isEqualTo(10);
        assertThat(props.getBulkhead().getQueueCapacity()).isEqualTo(50);

        assertThat(props.getTimeLimiter().getTimeoutDuration()).isEqualTo(Duration.ofSeconds(5));
        assertThat(props.getTimeLimiter().isCancelRunningFuture()).isTrue();

        assertThat(props.getRateLimiter().getLimitForPeriod()).isEqualTo(100);
        assertThat(props.getRateLimiter().getLimitRefreshPeriod()).isEqualTo(Duration.ofSeconds(1));
        assertThat(props.getRateLimiter().getTimeoutDuration()).isEqualTo(Duration.ofMillis(500));
    }

    @Test
    void servicesStartsNullAndServiceConfigNestedStartNull() {
        ResilienceProperties props = new ResilienceProperties();

        assertThat(props.getServices()).isNull();
        var service = new ResilienceProperties.ServiceConfig();
        assertThat(service.getCircuitBreaker()).isNull();
        assertThat(service.getRetry()).isNull();
        assertThat(service.getBulkhead()).isNull();
        assertThat(service.getTimeLimiter()).isNull();
        assertThat(service.getRateLimiter()).isNull();
    }

    @Test
    void nestedInstancesAreIsolatedPerPropertyObject() {
        ResilienceProperties first = new ResilienceProperties();
        ResilienceProperties second = new ResilienceProperties();

        first.getCircuitBreaker().setFailureRateThreshold(99f);

        assertThat(second.getCircuitBreaker().getFailureRateThreshold()).isEqualTo(50f);
    }
}
