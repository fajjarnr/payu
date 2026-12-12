package id.payu.resilience.metrics;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Characterization of {@link ResilienceMetrics} (loop 78/79) with real
 * resilience4j registries and a SimpleMeterRegistry — no Spring context,
 * no Mockito. Scope honesty: ResilienceMetrics is a plain {@code @Component}
 * and ResilienceAutoConfiguration declares no bean for it, so in consumers
 * it activates only via component scan; this test pins the class contract
 * directly.
 *
 * <p>Pinned divergences (ticketed, not fixed here): circuit breakers added
 * AFTER initialize() get no gauges/listeners (no entry-added handler) while
 * the live getters still see them — RESILIENCE-METRICS-LATE-REGISTRATION-001.
 * The failure-rate gauge name is dual-use (plain + type=slow), and both
 * rate gauges read the resilience4j -1.0 sentinel before minimumNumberOfCalls
 * buffered calls exist.
 */
class ResilienceMetricsTest {

    private static final String CB = "payments";

    private record Fixture(SimpleMeterRegistry meterRegistry,
                           CircuitBreakerRegistry cbRegistry,
                           CircuitBreaker circuitBreaker,
                           ResilienceMetrics metrics) {
    }

    private Fixture fixture(CircuitBreakerConfig config) {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        CircuitBreaker cb = cbRegistry.circuitBreaker(CB, config);
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        retryRegistry.retry("payments-retry");
        ResilienceMetrics metrics = new ResilienceMetrics(meterRegistry, cbRegistry, retryRegistry);
        metrics.initialize();
        return new Fixture(meterRegistry, cbRegistry, cb, metrics);
    }

    private Fixture defaultFixture() {
        return fixture(CircuitBreakerConfig.custom()
                .minimumNumberOfCalls(1)
                .slidingWindowSize(10)
                .failureRateThreshold(50f)
                .build());
    }

    private Gauge gauge(Fixture f, String name, String... tags) {
        var search = f.meterRegistry().find(name);
        for (int i = 0; i < tags.length; i += 2) {
            search = search.tag(tags[i], tags[i + 1]);
        }
        return search.gauge();
    }

    private double counter(Fixture f, String name, String... tags) {
        var search = f.meterRegistry().find(name);
        for (int i = 0; i < tags.length; i += 2) {
            search = search.tag(tags[i], tags[i + 1]);
        }
        var counter = search.counter();
        return counter == null ? -1.0 : counter.count();
    }

    private List<Gauge> gauges(Fixture f, String name, String cbName) {
        return f.meterRegistry().find(name).tag("circuit_breaker", cbName).gauges().stream().toList();
    }

    private Gauge plainFailureRate(Fixture f) {
        return gauges(f, ResilienceMetrics.CIRCUIT_BREAKER_FAILURE_RATE, CB).stream()
                .filter(g -> g.getId().getTag("type") == null)
                .findFirst().orElseThrow();
    }

    @Test
    void initializeRegistersGaugesWithSentinelRatesBeforeAnyCall() {
        Fixture f = defaultFixture();

        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_STATE, "circuit_breaker", CB).value())
                .isEqualTo(0.0);
        // Dual-use name: 2 gauges for one circuit breaker (plain + type=slow).
        assertThat(gauges(f, ResilienceMetrics.CIRCUIT_BREAKER_FAILURE_RATE, CB)).hasSize(2);
        // resilience4j sentinel: no buffered calls yet -> -1.0, not 0.0.
        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_FAILURE_RATE,
                "circuit_breaker", CB, "type", "slow").value()).isEqualTo(-1.0);
        Gauge plainRate = gauges(f, ResilienceMetrics.CIRCUIT_BREAKER_FAILURE_RATE, CB).stream()
                .filter(g -> g.getId().getTag("type") == null)
                .findFirst().orElseThrow();
        assertThat(plainRate.value()).isEqualTo(-1.0);
        // Four CALLS gauges discriminated by type tag.
        assertThat(gauges(f, ResilienceMetrics.CIRCUIT_BREAKER_CALLS, CB)).hasSize(4);
        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_CALLS,
                "circuit_breaker", CB, "type", "buffered").value()).isEqualTo(0.0);
        // Retry gauges registered for the pre-existing retry.
        assertThat(gauge(f, ResilienceMetrics.RETRY_SUCCESS,
                "retry", "payments-retry", "type", "without_retry").value()).isEqualTo(0.0);
        assertThat(gauge(f, ResilienceMetrics.RETRY_SUCCESS,
                "retry", "payments-retry", "type", "with_retry").value()).isEqualTo(0.0);
        assertThat(gauge(f, ResilienceMetrics.RETRY_ATTEMPTS,
                "retry", "payments-retry", "type", "failed").value()).isEqualTo(0.0);
    }

    @Test
    void successfulCallMovesRateGaugesFromSentinelToZero() {
        Fixture f = defaultFixture();

        f.circuitBreaker().executeRunnable(() -> {
        });

        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_FAILURE_RATE,
                "circuit_breaker", CB, "type", "slow").value()).isEqualTo(0.0);
        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_CALLS,
                "circuit_breaker", CB, "type", "buffered").value()).isEqualTo(1.0);
        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_CALLS,
                "circuit_breaker", CB, "type", "successful").value()).isEqualTo(1.0);
        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_CALLS,
                "circuit_breaker", CB, "type", "failed").value()).isEqualTo(0.0);
    }

    @Test
    void openTransitionRaisesGaugeCounterAlertAndBlocksCalls() {
        Fixture f = defaultFixture();

        f.circuitBreaker().executeRunnable(() -> {
        });
        assertThat(f.metrics().isHealthy()).isTrue();
        assertThat(f.metrics().getCircuitBreakerStates()).containsExactly(Map.entry(CB, "CLOSED"));

        f.circuitBreaker().transitionToOpenState();

        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_STATE, "circuit_breaker", CB).value())
                .isEqualTo(1.0);
        assertThat(counter(f, ResilienceMetrics.CIRCUIT_BREAKER_TRANSITIONS,
                "circuit_breaker", CB, "from_state", "CLOSED", "to_state", "OPEN")).isEqualTo(1.0);
        assertThat(counter(f, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "CIRCUIT_BREAKER_OPEN")).isEqualTo(1.0);
        assertThat(f.metrics().hasOpenCircuitBreakers()).isTrue();
        assertThat(f.metrics().isHealthy()).isFalse();
        assertThat(f.metrics().getCircuitBreakerStateCounts())
                .containsAllEntriesOf(Map.of("CLOSED", 0, "OPEN", 1, "HALF_OPEN", 0));

        assertThatThrownBy(() -> f.circuitBreaker().executeRunnable(() -> {
        })).isInstanceOf(CallNotPermittedException.class);
        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_CALLS,
                "circuit_breaker", CB, "type", "not_permitted").value()).isEqualTo(1.0);
    }

    @Test
    void halfOpenFromOpenAlertsButHalfOpenToClosedDoesNot() {
        Fixture f = defaultFixture();

        f.circuitBreaker().transitionToOpenState();
        f.circuitBreaker().transitionToHalfOpenState();

        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_STATE, "circuit_breaker", CB).value())
                .isEqualTo(2.0);
        assertThat(counter(f, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "CIRCUIT_BREAKER_HALF_OPEN")).isEqualTo(1.0);
        assertThat(f.metrics().isHealthy()).isTrue();

        f.circuitBreaker().transitionToClosedState();

        assertThat(counter(f, ResilienceMetrics.CIRCUIT_BREAKER_TRANSITIONS,
                "circuit_breaker", CB, "from_state", "HALF_OPEN", "to_state", "CLOSED")).isEqualTo(1.0);
        // No alert for HALF_OPEN->CLOSED: only the earlier OPEN and HALF_OPEN alerts exist.
        assertThat(counter(f, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "CIRCUIT_BREAKER_OPEN")).isEqualTo(1.0);
        assertThat(f.meterRegistry().find(ResilienceMetrics.METRIC_PREFIX + ".alerts").counters())
                .hasSize(2);
    }

    @Test
    void failureRateExceededAboveThresholdPublishesAlert() {
        Fixture f = defaultFixture();

        assertThatThrownBy(() -> f.circuitBreaker().executeRunnable(() -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(counter(f, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "HIGH_FAILURE_RATE")).isEqualTo(1.0);
        // Side effect of the same call: 100% failure rate also opens the breaker.
        assertThat(counter(f, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "CIRCUIT_BREAKER_OPEN")).isEqualTo(1.0);
        assertThat(plainFailureRate(f).value()).isEqualTo(100.0);
        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_FAILURE_RATE,
                "circuit_breaker", CB, "type", "slow").value()).isEqualTo(0.0);
    }

    @Test
    void failureRateEventBelowAlertThresholdIsSuppressed() {
        Fixture f = fixture(CircuitBreakerConfig.custom()
                .minimumNumberOfCalls(10)
                .slidingWindowSize(10)
                .failureRateThreshold(5f)
                .build());

        for (int i = 0; i < 9; i++) {
            f.circuitBreaker().executeRunnable(() -> {
            });
        }
        assertThatThrownBy(() -> f.circuitBreaker().executeRunnable(() -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        // Event fired (10% > 5% breaker threshold) but handler guard is >= 50.
        assertThat(counter(f, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "HIGH_FAILURE_RATE")).isEqualTo(-1.0);
    }

    @Test
    void slowCallRateExceededPublishesAlert() {
        Fixture f = fixture(CircuitBreakerConfig.custom()
                .minimumNumberOfCalls(1)
                .slidingWindowSize(10)
                .failureRateThreshold(50f)
                .slowCallRateThreshold(50f)
                .slowCallDurationThreshold(Duration.ofMillis(10))
                .build());

        f.circuitBreaker().executeRunnable(() -> {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        assertThat(counter(f, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "HIGH_SLOW_CALL_RATE")).isEqualTo(1.0);
        assertThat(counter(f, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "HIGH_FAILURE_RATE")).isEqualTo(-1.0);
        assertThat(plainFailureRate(f).value()).isEqualTo(0.0);
        assertThat(gauge(f, ResilienceMetrics.CIRCUIT_BREAKER_FAILURE_RATE,
                "circuit_breaker", CB, "type", "slow").value()).isEqualTo(100.0);
    }

    @Test
    void lateAddedCircuitBreakerGetsGaugesListenersAndAlert() {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        CircuitBreakerRegistry cbRegistry = CircuitBreakerRegistry.ofDefaults();
        ResilienceMetrics metrics = new ResilienceMetrics(
                meterRegistry, cbRegistry, RetryRegistry.ofDefaults());
        metrics.initialize();

        CircuitBreaker late = cbRegistry.circuitBreaker("late");
        late.transitionToOpenState();

        // RESILIENCE-METRICS-LATE-REGISTRATION-001 fixed: entry-added handler
        // registered gauges+listeners at creation time. Exactly-once alert
        // (== 1.0) also proves listeners were registered a single time.
        var probe = new Fixture(meterRegistry, cbRegistry, late, metrics);
        assertThat(gauge(probe, ResilienceMetrics.CIRCUIT_BREAKER_STATE, "circuit_breaker", "late").value())
                .isEqualTo(1.0);
        assertThat(gauges(probe, ResilienceMetrics.CIRCUIT_BREAKER_CALLS, "late")).hasSize(4);
        assertThat(gauges(probe, ResilienceMetrics.CIRCUIT_BREAKER_FAILURE_RATE, "late")).hasSize(2);
        assertThat(counter(probe, ResilienceMetrics.CIRCUIT_BREAKER_TRANSITIONS,
                "circuit_breaker", "late", "from_state", "CLOSED", "to_state", "OPEN")).isEqualTo(1.0);
        assertThat(counter(probe, ResilienceMetrics.METRIC_PREFIX + ".alerts",
                "type", "CIRCUIT_BREAKER_OPEN")).isEqualTo(1.0);
        // Live getters read the registry fresh.
        assertThat(metrics.getCircuitBreakerStates()).containsExactly(Map.entry("late", "OPEN"));
        assertThat(metrics.isHealthy()).isFalse();
    }

    @Test
    void lateAddedRetryGetsGauges() {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        RetryRegistry retryRegistry = RetryRegistry.ofDefaults();
        ResilienceMetrics metrics = new ResilienceMetrics(
                meterRegistry, CircuitBreakerRegistry.ofDefaults(), retryRegistry);
        metrics.initialize();

        retryRegistry.retry("late-retry");

        var probe = new Fixture(meterRegistry, CircuitBreakerRegistry.ofDefaults(), null, metrics);
        assertThat(gauge(probe, ResilienceMetrics.RETRY_SUCCESS,
                "retry", "late-retry", "type", "without_retry").value()).isEqualTo(0.0);
        assertThat(gauge(probe, ResilienceMetrics.RETRY_SUCCESS,
                "retry", "late-retry", "type", "with_retry").value()).isEqualTo(0.0);
        assertThat(gauge(probe, ResilienceMetrics.RETRY_ATTEMPTS,
                "retry", "late-retry", "type", "failed").value()).isEqualTo(0.0);
    }

    @Test
    void emptyRegistriesYieldZeroInitializedGetters() {
        ResilienceMetrics metrics = new ResilienceMetrics(
                new SimpleMeterRegistry(),
                CircuitBreakerRegistry.ofDefaults(),
                RetryRegistry.ofDefaults());

        assertThat(metrics.getCircuitBreakerStates()).isEmpty();
        assertThat(metrics.getCircuitBreakerStateCounts())
                .containsAllEntriesOf(Map.of("CLOSED", 0, "OPEN", 0, "HALF_OPEN", 0));
        assertThat(metrics.hasOpenCircuitBreakers()).isFalse();
        assertThat(metrics.isHealthy()).isTrue();
    }
}
