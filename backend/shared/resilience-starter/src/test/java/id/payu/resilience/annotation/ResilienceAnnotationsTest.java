package id.payu.resilience.annotation;

import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reflection contract pins for the resilience annotations (loop 79).
 * Annotation attributes are unreachable by direct calls, so typed
 * attribute/default reads are the contract surface.
 *
 * <p>RESILIENCE-FINOP-ALIAS-001 resolved (loop 189) by removal, not
 * {@code @AliasFor}: FinancialOperation declared no attributes at all —
 * its meta-annotations' literal {@code name="financial"} was always the
 * whole contract, and no code in the repo applied the annotation. The
 * decorative attributes were deleted; this pin now asserts the empty
 * surface so they cannot silently regrow.
 */
class ResilienceAnnotationsTest {

    @Test
    void resilientTargetsTypeWithRuntimeRetentionAndEmptyDefaults() throws Exception {
        assertThat(Resilient.class.getAnnotation(Target.class).value())
                .containsExactly(ElementType.TYPE);
        assertThat(Resilient.class.getAnnotation(Retention.class).value())
                .isEqualTo(RetentionPolicy.RUNTIME);
        assertThat(Resilient.class.isAnnotationPresent(Documented.class)).isTrue();

        assertThat(Resilient.class.getDeclaredMethod("circuitBreaker").getDefaultValue()).isEqualTo("");
        assertThat(Resilient.class.getDeclaredMethod("retry").getDefaultValue()).isEqualTo("");
        assertThat(Resilient.class.getDeclaredMethod("bulkhead").getDefaultValue()).isEqualTo("");
        assertThat(Resilient.class.getDeclaredMethod("timeLimiter").getDefaultValue()).isEqualTo("");
        assertThat(Resilient.class.getDeclaredMethod("fallbackMethod").getDefaultValue()).isEqualTo("");
    }

    @Test
    void financialOperationMetaAnnotationsAllNameFinancial() {
        CircuitBreaker cb = FinancialOperation.class.getAnnotation(CircuitBreaker.class);
        assertThat(cb.name()).isEqualTo("financial");
        assertThat(cb.fallbackMethod()).isEmpty();

        Bulkhead bulkhead = FinancialOperation.class.getAnnotation(Bulkhead.class);
        assertThat(bulkhead.name()).isEqualTo("financial");
        assertThat(bulkhead.fallbackMethod()).isEmpty();

        Retry retry = FinancialOperation.class.getAnnotation(Retry.class);
        assertThat(retry.name()).isEqualTo("financial");
        assertThat(retry.fallbackMethod()).isEmpty();

        TimeLimiter timeLimiter = FinancialOperation.class.getAnnotation(TimeLimiter.class);
        assertThat(timeLimiter.name()).isEqualTo("financial");
        assertThat(timeLimiter.fallbackMethod()).isEmpty();
    }

    @Test
    void financialOperationTargetsMethodRuntimeDocumentedInherited() {
        assertThat(FinancialOperation.class.getAnnotation(Target.class).value())
                .containsExactly(ElementType.METHOD);
        assertThat(FinancialOperation.class.getAnnotation(Retention.class).value())
                .isEqualTo(RetentionPolicy.RUNTIME);
        assertThat(FinancialOperation.class.isAnnotationPresent(Documented.class)).isTrue();
        assertThat(FinancialOperation.class.isAnnotationPresent(Inherited.class)).isTrue();
    }

    @Test
    void financialOperationDeclaresNoAttributes() {
        // RESILIENCE-FINOP-ALIAS-001 (loop 189): the eight former attributes
        // (name, circuitBreaker, bulkhead, retry, timeLimiter, fallbackMethod,
        // idempotent, critical) were decorative — no @AliasFor ever routed them
        // to the meta-annotations — and had zero callers. Removal is
        // behavior-identical; this pin keeps the surface empty.
        assertThat(FinancialOperation.class.getDeclaredMethods()).isEmpty();
    }
}
