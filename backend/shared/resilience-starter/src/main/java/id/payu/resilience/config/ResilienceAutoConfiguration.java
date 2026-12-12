package id.payu.resilience.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Auto-configuration for Resilience4j patterns
 */
@AutoConfiguration
@EnableConfigurationProperties(ResilienceProperties.class)
@ConditionalOnClass(name = "io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry")
// BUG-BE-097: Changed matchIfMissing to true so resilience is enabled by default
@ConditionalOnProperty(prefix = "payu.resilience", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ResilienceAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ResilienceAutoConfiguration.class);

    private final ResilienceProperties properties;

    public ResilienceAutoConfiguration(ResilienceProperties properties) {
        this.properties = properties;
    }

    @Bean
    @ConditionalOnMissingBean
    public CircuitBreakerRegistry circuitBreakerRegistry(@Autowired(required = false) MeterRegistry meterRegistry,
            org.springframework.beans.factory.ObjectProvider<
                    io.github.resilience4j.spring6.circuitbreaker.configure.CircuitBreakerConfigurationProperties> cbAspectProps,
            Environment environment) {
        // Loop 161 (RESILIENCE-RETRY-CB-ORDER-001): swap upstream aspect-order
        // defaults so CB wraps OUTSIDE Retry on stacked methods (CB 2147483642
        // < Retry 2147483643); upstream defaults are the inverse, which lets
        // the inner CB fallback convert the first failure before the outer
        // Retry can retry it. Only when the service has not set the order
        // explicitly — explicit resilience4j.*-aspect-order always wins
        // (pinned by ResilienceAspectOrderMutationTest). Runs here because
        // this registry is a dependency of the aspect beans, hence created
        // before any advisor ordering is resolved; aspect getOrder() reads
        // the properties live. ObjectProvider keeps starter-only contexts
        // (no upstream auto-configurations) working.
        // Presence via Binder (relaxed forms count: camelCase keys bind too —
        // containsProperty with the exact kebab key would miss them and
        // silently overwrite an explicit service setting, loop 161 audit F1).
        if (!org.springframework.boot.context.properties.bind.Binder.get(environment)
                .bind("resilience4j.circuitbreaker.circuit-breaker-aspect-order",
                        org.springframework.boot.context.properties.bind.Bindable.of(Integer.class)).isBound()) {
            cbAspectProps.ifAvailable(props -> props.setCircuitBreakerAspectOrder(2147483642));
        }
        log.info("Initializing Circuit Breaker Registry with custom configuration");

        Map<String, CircuitBreakerConfig> configs = new HashMap<>();

        // Default circuit breaker config with PayU financial services standards
        CircuitBreakerConfig.Builder cbBuilder = CircuitBreakerConfig.custom()
                .failureRateThreshold(properties.getCircuitBreaker().getFailureRateThreshold())
                .waitDurationInOpenState(properties.getCircuitBreaker().getWaitDurationInOpenState())
                .permittedNumberOfCallsInHalfOpenState(
                        properties.getCircuitBreaker().getPermittedNumberOfCallsInHalfOpenState())
                .slidingWindowSize(properties.getCircuitBreaker().getSlidingWindowSize())
                .minimumNumberOfCalls(properties.getCircuitBreaker().getMinimumNumberOfCalls())
                .slidingWindowType(toCircuitBreakerWindowType(properties.getCircuitBreaker().getSlidingWindowType()))
                .automaticTransitionFromOpenToHalfOpenEnabled(
                        properties.getCircuitBreaker().isAutomaticTransitionFromOpenToHalfOpenEnabled())
                .slowCallRateThreshold(properties.getCircuitBreaker().getSlowCallRateThreshold())
                .slowCallDurationThreshold(properties.getCircuitBreaker().getSlowCallDurationThreshold());

        applyCircuitBreakerIgnores(cbBuilder, properties.getCircuitBreaker().getIgnoreExceptionClassNames());

        CircuitBreakerConfig defaultConfig = cbBuilder.build();

        configs.put("default", defaultConfig);

        if (properties.getServices() != null) {
            properties.getServices().forEach((serviceName, serviceConfig) -> {
                if (serviceConfig.getCircuitBreaker() != null) {
                    ResilienceProperties.CircuitBreaker cbConfig = serviceConfig.getCircuitBreaker();
                    CircuitBreakerConfig.Builder customBuilder = CircuitBreakerConfig.custom()
                            .failureRateThreshold(cbConfig.getFailureRateThreshold())
                            .waitDurationInOpenState(cbConfig.getWaitDurationInOpenState())
                            .permittedNumberOfCallsInHalfOpenState(cbConfig.getPermittedNumberOfCallsInHalfOpenState())
                            .slidingWindowSize(cbConfig.getSlidingWindowSize())
                            .minimumNumberOfCalls(cbConfig.getMinimumNumberOfCalls())
                            .slidingWindowType(toCircuitBreakerWindowType(cbConfig.getSlidingWindowType()))
                            .automaticTransitionFromOpenToHalfOpenEnabled(
                                    cbConfig.isAutomaticTransitionFromOpenToHalfOpenEnabled());
                    // Loop 160: honor the configured ignore list (previously dropped,
                    // so service circuit breakers recorded every exception).
                    applyCircuitBreakerIgnores(customBuilder, cbConfig.getIgnoreExceptionClassNames());
                    CircuitBreakerConfig customConfig = customBuilder.build();

                    configs.put(serviceName, customConfig);
                    log.info("Configured circuit breaker for service: {}", serviceName);
                }
            });
        }

        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(configs);

        // Metrics auto-registered by resilience4j-spring-boot3; manual binding skipped

        return registry;
    }

    @Bean
    @ConditionalOnMissingBean
    public RetryRegistry retryRegistry(@Autowired(required = false) MeterRegistry meterRegistry,
            org.springframework.beans.factory.ObjectProvider<
                    io.github.resilience4j.spring6.retry.configure.RetryConfigurationProperties> retryAspectProps,
            Environment environment) {
        // Loop 161: see circuitBreakerRegistry() — swapped default order.
        if (!org.springframework.boot.context.properties.bind.Binder.get(environment)
                .bind("resilience4j.retry.retry-aspect-order",
                        org.springframework.boot.context.properties.bind.Bindable.of(Integer.class)).isBound()) {
            retryAspectProps.ifAvailable(props -> props.setRetryAspectOrder(2147483643));
        }
        log.info("Initializing Retry Registry with custom configuration");

        Map<String, RetryConfig> configs = new HashMap<>();

        // Default retry config with PayU financial services standards
        IntervalFunction intervalFunction = properties.getRetry().isEnableExponentialBackoff()
                ? IntervalFunction.ofExponentialBackoff(
                        properties.getRetry().getWaitDuration().toMillis(),
                        properties.getRetry().getExponentialBackoffMultiplier())
                : IntervalFunction.of(properties.getRetry().getWaitDuration().toMillis());

        RetryConfig.Builder<?> builder = RetryConfig.custom()
                .maxAttempts(properties.getRetry().getMaxAttempts())
                .intervalFunction(intervalFunction);

        applyRetryExceptions(builder, properties.getRetry().getRetryExceptionClassNames());
        applyIgnoreExceptions(builder, properties.getRetry().getIgnoreExceptionClassNames());

        configs.put("default", builder.build());

        if (properties.getServices() != null) {
            properties.getServices().forEach((serviceName, serviceConfig) -> {
                if (serviceConfig.getRetry() != null) {
                    ResilienceProperties.Retry rConfig = serviceConfig.getRetry();

                    IntervalFunction serviceIntervalFunction = rConfig.isEnableExponentialBackoff()
                            ? IntervalFunction.ofExponentialBackoff(
                                    rConfig.getWaitDuration().toMillis(),
                                    rConfig.getExponentialBackoffMultiplier())
                            : IntervalFunction.of(rConfig.getWaitDuration().toMillis());

                    RetryConfig.Builder<?> serviceBuilder = RetryConfig.custom()
                            .maxAttempts(rConfig.getMaxAttempts())
                            .intervalFunction(serviceIntervalFunction);

                    // Loop 160: honor the configured exception lists. Without
                    // them the predicate defaults to retry-all (empty
                    // retryExceptions), so any payu.resilience.services.*
                    // stanza silently amplified retries for every exception
                    // type except the api-common ignores.
                    applyRetryExceptions(serviceBuilder, rConfig.getRetryExceptionClassNames());
                    applyIgnoreExceptions(serviceBuilder, rConfig.getIgnoreExceptionClassNames());

                    // Note: randomizeWait() is not available in Resilience4j 2.x

                    configs.put(serviceName, serviceBuilder.build());
                    log.info("Configured retry for service: {}", serviceName);
                }
            });
        }

        RetryRegistry registry = RetryRegistry.of(configs);

        // Metrics auto-registered by resilience4j-spring-boot3; manual binding skipped

        return registry;
    }

    // Loop 160: shared exception-list application for default + service
    // retry configs (and circuit-breaker ignores). BUG-BE-106 validation
    // (isAssignableFrom(Throwable) before the unchecked cast) preserved.
    private void applyRetryExceptions(RetryConfig.Builder<?> builder, String[] classNames) {
        var classes = loadThrowableClasses(classNames, "retry exception");
        if (!classes.isEmpty()) {
            // Single call: RetryConfig.Builder.retryExceptions REPLACES the
            // array per call (verified by bytecode, loop 160) — a per-class
            // loop would keep only the last class.
            builder.retryExceptions(classes.toArray(Class[]::new));
        }
    }

    private void applyIgnoreExceptions(RetryConfig.Builder<?> builder, String[] classNames) {
        var classes = loadThrowableClasses(classNames, "retry ignore exception");
        if (!classes.isEmpty()) {
            builder.ignoreExceptions(classes.toArray(Class[]::new));
        }
    }

    private java.util.List<Class<? extends Throwable>> loadThrowableClasses(String[] classNames, String kind) {
        var result = new java.util.ArrayList<Class<? extends Throwable>>();
        if (classNames == null) {
            return result;
        }
        for (String className : classNames) {
            try {
                Class<?> clazz = Class.forName(className);
                if (!Throwable.class.isAssignableFrom(clazz)) {
                    log.error("Configured {} class '{}' is not a Throwable subclass, skipping", kind, className);
                    continue;
                }
                @SuppressWarnings("unchecked")
                Class<? extends Throwable> exceptionClass = (Class<? extends Throwable>) clazz;
                result.add(exceptionClass);
            } catch (ClassNotFoundException e) {
                log.warn("Exception class not found for {}: {}", kind, className);
            }
        }
        return result;
    }

    private void applyCircuitBreakerIgnores(CircuitBreakerConfig.Builder builder, String[] classNames) {
        var classes = loadThrowableClasses(classNames, "circuit breaker ignore exception");
        if (!classes.isEmpty()) {
            // Single call: Builder.ignoreException(Predicate) REPLACES the
            // predicate per call (bytecode, resilience4j-circuitbreaker
            // 2.4.0) — a per-class loop kept only the last class (loop 160
            // audit F1). ignoreExceptions(Class...) composes all of them.
            builder.ignoreExceptions(classes.toArray(Class[]::new));
        }
    }

    @Bean
    @ConditionalOnMissingBean
    public BulkheadRegistry bulkheadRegistry(@Autowired(required = false) MeterRegistry meterRegistry) {
        log.info("Initializing Bulkhead Registry with custom configuration");

        Map<String, BulkheadConfig> configs = new HashMap<>();

        BulkheadConfig defaultConfig = BulkheadConfig.custom()
                .maxConcurrentCalls(properties.getBulkhead().getMaxConcurrentCalls())
                .maxWaitDuration(properties.getBulkhead().getMaxWaitDuration())
                .build();

        configs.put("default", defaultConfig);

        if (properties.getServices() != null) {
            properties.getServices().forEach((serviceName, serviceConfig) -> {
                if (serviceConfig.getBulkhead() != null) {
                    ResilienceProperties.Bulkhead bhConfig = serviceConfig.getBulkhead();
                    BulkheadConfig customConfig = BulkheadConfig.custom()
                            .maxConcurrentCalls(bhConfig.getMaxConcurrentCalls())
                            .maxWaitDuration(bhConfig.getMaxWaitDuration())
                            .build();

                    configs.put(serviceName, customConfig);
                    log.info("Configured bulkhead for service: {}", serviceName);
                }
            });
        }

        BulkheadRegistry registry = BulkheadRegistry.of(configs);

        // Metrics auto-registered by resilience4j-spring-boot3; manual binding skipped

        return registry;
    }

    @Bean
    @ConditionalOnMissingBean
    public TimeLimiterRegistry timeLimiterRegistry(@Autowired(required = false) MeterRegistry meterRegistry) {
        log.info("Initializing Time Limiter Registry with custom configuration");

        Map<String, TimeLimiterConfig> configs = new HashMap<>();

        TimeLimiterConfig defaultConfig = TimeLimiterConfig.custom()
                .timeoutDuration(properties.getTimeLimiter().getTimeoutDuration())
                .cancelRunningFuture(properties.getTimeLimiter().isCancelRunningFuture())
                .build();

        configs.put("default", defaultConfig);

        if (properties.getServices() != null) {
            properties.getServices().forEach((serviceName, serviceConfig) -> {
                if (serviceConfig.getTimeLimiter() != null) {
                    ResilienceProperties.TimeLimiter tlConfig = serviceConfig.getTimeLimiter();
                    TimeLimiterConfig customConfig = TimeLimiterConfig.custom()
                            .timeoutDuration(tlConfig.getTimeoutDuration())
                            .cancelRunningFuture(tlConfig.isCancelRunningFuture())
                            .build();

                    configs.put(serviceName, customConfig);
                    log.info("Configured time limiter for service: {}", serviceName);
                }
            });
        }

        TimeLimiterRegistry registry = TimeLimiterRegistry.of(configs);

        // TimeLimiter metrics may use TaggedTimeLimiterMetricsPublisher in Resilience4j 2.x

        return registry;
    }

    @Bean
    @ConditionalOnMissingBean
    public RateLimiterRegistry rateLimiterRegistry(@Autowired(required = false) MeterRegistry meterRegistry) {
        log.info("Initializing Rate Limiter Registry with PayU financial services configuration");

        Map<String, RateLimiterConfig> configs = new HashMap<>();

        RateLimiterConfig defaultConfig = RateLimiterConfig.custom()
                .limitForPeriod(properties.getRateLimiter().getLimitForPeriod())
                .limitRefreshPeriod(properties.getRateLimiter().getLimitRefreshPeriod())
                .timeoutDuration(properties.getRateLimiter().getTimeoutDuration())
                .build();

        configs.put("default", defaultConfig);

        if (properties.getServices() != null) {
            properties.getServices().forEach((serviceName, serviceConfig) -> {
                if (serviceConfig.getRateLimiter() != null) {
                    ResilienceProperties.RateLimiter rlConfig = serviceConfig.getRateLimiter();
                    RateLimiterConfig customConfig = RateLimiterConfig.custom()
                            .limitForPeriod(rlConfig.getLimitForPeriod())
                            .limitRefreshPeriod(rlConfig.getLimitRefreshPeriod())
                            .timeoutDuration(rlConfig.getTimeoutDuration())
                            .build();

                    configs.put(serviceName, customConfig);
                    log.info("Configured rate limiter for service: {}", serviceName);
                }
            });
        }

        RateLimiterRegistry registry = RateLimiterRegistry.of(configs);

        // Metrics auto-registered by resilience4j-spring-boot3; manual binding skipped

        return registry;
    }

    private io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType toCircuitBreakerWindowType(
            SlidingWindowType windowType) {
        // In Resilience4j 2.x, use the enum directly
        return windowType == SlidingWindowType.COUNT_BASED
                ? io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType.COUNT_BASED
                : io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType.TIME_BASED;
    }
}
