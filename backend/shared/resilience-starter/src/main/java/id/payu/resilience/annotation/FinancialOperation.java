package id.payu.resilience.annotation;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;

import java.lang.annotation.*;

/**
 * Combined marker annotation for financial operations: applies CircuitBreaker,
 * Bulkhead, Retry, and Time Limiter in one declaration. All four patterns are
 * bound to the resilience instance named {@code "financial"} — configure that
 * instance in the consuming service's resilience4j configuration.
 *
 * <p>Usage:
 * <pre>
 * {@literal @}FinancialOperation
 * public TransferResponse transfer(TransferRequest request) {
 *     // implementation
 * }
 * </pre>
 *
 * <p>This annotation intentionally declares NO attributes (loop 189): until
 * RESILIENCE-FINOP-ALIAS-001 it carried {@code name}, {@code circuitBreaker},
 * {@code bulkhead}, {@code retry}, {@code timeLimiter}, {@code fallbackMethod},
 * {@code idempotent}, and {@code critical}, none of which were aliased into
 * the meta-annotations — the literal {@code name="financial"} always won, so
 * every documented per-operation knob was decorative. They were removed rather
 * than {@code @AliasFor}-wired: one {@code name} cannot alias four patterns
 * with different semantics, and {@code idempotent}/{@code critical} have no
 * meta-annotation target at all. For per-operation names, fallbacks, or tuning,
 * apply the individual resilience4j annotations ({@link CircuitBreaker},
 * {@link Bulkhead}, {@link Retry}, {@link TimeLimiter}) instead.
 *
 * @see CircuitBreaker
 * @see Bulkhead
 * @see Retry
 * @see TimeLimiter
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
// BUG-BE-093: Resilience4j annotations do NOT support Spring property placeholders,
// so the instance name is a hardcoded literal on all four meta-annotations. No
// "financial" instance is registered by the starter auto-configuration — the
// consuming service configures it (see Javadoc); stale pre-loop-189 wording
// claiming a match with ResilienceAutoConfiguration registrations was wrong.
@CircuitBreaker(name = "financial")
@Bulkhead(name = "financial")
@Retry(name = "financial")
@TimeLimiter(name = "financial")
public @interface FinancialOperation {
}
