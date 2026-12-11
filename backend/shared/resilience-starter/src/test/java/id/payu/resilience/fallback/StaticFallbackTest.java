package id.payu.resilience.fallback;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Characterization of {@link StaticFallback} (loop 62): precedence is
 * exception-mapping (single-key {@code isInstance} scan over a HashMap —
 * overlapping keys are order-dependent and deliberately not pinned) →
 * exception-mapper → default → IllegalStateException. Pure library API,
 * no live callers today.
 */
class StaticFallbackTest {

    private final RuntimeException boom = new RuntimeException("boom");

    @Test
    void ofReturnsValueForAnyException() {
        assertThat(StaticFallback.of("v").provide(boom)).isEqualTo("v");
        assertThat(StaticFallback.of("v").provide(new IllegalStateException("x"))).isEqualTo("v");
    }

    @Test
    void singleMappingMatchesByIsInstanceIncludingSubclasses() {
        StaticFallback<String> fallback = StaticFallback.<String>builder()
                .withDefault("default")
                .mapException(RuntimeException.class, "mapped")
                .build();
        // IllegalStateException is a RuntimeException: isInstance match.
        assertThat(fallback.provide(new IllegalStateException("x"))).isEqualTo("mapped");
        assertThat(fallback.provide(boom)).isEqualTo("mapped");
    }

    @Test
    void unmappedExceptionFallsToDefault() {
        StaticFallback<String> fallback = StaticFallback.<String>builder()
                .withDefault("default")
                .mapException(java.io.IOException.class, "io")
                .build();
        assertThat(fallback.provide(boom)).isEqualTo("default");
    }

    @Test
    void mapperIsUsedWhenNoMappingMatches() {
        StaticFallback<String> fallback = StaticFallback.<String>builder()
                .withDefault("default")
                .withExceptionMapper(e -> "mapper:" + e.getMessage())
                .build();
        assertThat(fallback.provide(boom)).isEqualTo("mapper:boom");
    }

    @Test
    void matchingMappingWinsOverMapper() {
        // Diff-audit loop 62: production scans mappings before the mapper;
        // pin the joint precedence so reordering the chain goes RED.
        StaticFallback<String> fallback = StaticFallback.<String>builder()
                .withDefault("default")
                .mapException(RuntimeException.class, "mapped")
                .withExceptionMapper(e -> "mapper:" + e.getMessage())
                .build();
        assertThat(fallback.provide(boom)).isEqualTo("mapped");
    }

    @Test
    void mapperThrowingFallsBackToConfiguredDefault() {
        StaticFallback<String> fallback = StaticFallback.<String>builder()
                .withDefault("default")
                .withExceptionMapper(e -> {
                    throw new IllegalStateException("mapper down");
                })
                .build();
        assertThat(fallback.provide(boom)).isEqualTo("default");
    }

    @Test
    void mapperThrowingWithoutDefaultThrowsIllegalStateWithOriginalCause() {
        StaticFallback<String> fallback = StaticFallback.<String>builder()
                .withExceptionMapper(e -> {
                    throw new IllegalStateException("mapper down");
                })
                .build();
        assertThatThrownBy(() -> fallback.provide(boom))
                .isInstanceOf(IllegalStateException.class)
                .satisfies(t -> assertThat(t.getCause()).isSameAs(boom));
    }

    @Test
    void nothingConfiguredThrowsIllegalStateWithOriginalCause() {
        StaticFallback<String> fallback = StaticFallback.<String>builder().build();
        assertThatThrownBy(() -> fallback.provide(boom))
                .isInstanceOf(IllegalStateException.class)
                .satisfies(t -> assertThat(t.getCause()).isSameAs(boom))
                .hasMessageContaining("No fallback value configured");
    }

    @Test
    void financialServiceUnavailableShape() {
        Map<String, Object> response = StaticFallback.Financial.serviceUnavailable("payments");
        assertThat(response)
                .containsEntry("error", "SERVICE_UNAVAILABLE")
                .containsEntry("errorCode", "FALLBACK_001")
                .containsEntry("service", "payments")
                .containsEntry("retryAfter", "30s");
        assertThat((String) response.get("message")).contains("payments");
    }

    @Test
    void financialDegradedResponseShapeWithoutRetryAfter() {
        Map<String, Object> response = StaticFallback.Financial.degradedResponse("transfers");
        assertThat(response)
                .containsEntry("error", "DEGRADED_MODE")
                .containsEntry("errorCode", "FALLBACK_002")
                .containsEntry("operation", "transfers");
        assertThat(response).doesNotContainKey("retryAfter");
    }

    @Test
    void financialEmptyCollectionsAreEmpty() {
        assertThat(StaticFallback.Financial.<Object>emptyList()).isEmpty();
        assertThat(StaticFallback.Financial.<String, Object>emptyMap()).isEmpty();
    }
}
