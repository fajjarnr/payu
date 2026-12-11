package id.payu.resilience.fallback;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Characterization of {@link CachedFallback} (loop 62). Pure library API
 * (never a bean, zero live callers) — the BUG-BE-104 stale-retention on
 * refresh failure is currently unexercised in production; pinning it now
 * is the point, since first real use would otherwise be the test.
 * Expiry is simulated deterministically with a negative TTL
 * ({@code isExpired} compares elapsed ≥ 0 against it) instead of sleeping.
 */
class CachedFallbackTest {

    private final RuntimeException boom = new RuntimeException("boom");

    @Test
    void builderRequiresSupplierOrDefault() {
        assertThatThrownBy(() -> CachedFallback.<String>builder().build())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Either supplier or defaultValue must be provided");
    }

    @Test
    void builderAcceptsDefaultOnly() {
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withDefault("dflt")
                .build();
        assertThat(fallback.provide(boom)).isEqualTo("dflt");
    }

    @Test
    void provideEmptyCacheWithoutDefaultThrowsWithTriggeringCause() {
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withSupplier(() -> "v")
                .build();
        assertThatThrownBy(() -> fallback.provide(boom))
                .isInstanceOf(IllegalStateException.class)
                .satisfies(t -> assertThat(t.getCause()).isSameAs(boom));
    }

    @Test
    void refreshCachesSupplierValueAndProvidePrefersCacheOverDefault() {
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withSupplier(() -> "fresh")
                .withTtl(Duration.ofMinutes(5))
                .withDefault("dflt")
                .build();
        assertThat(fallback.refresh()).isEqualTo("fresh");
        assertThat(fallback.isValid()).isTrue();
        assertThat(fallback.getCachedValue()).isEqualTo("fresh");
        assertThat(fallback.provide(boom)).isEqualTo("fresh");
    }

    @Test
    void refreshFailureRetainsStaleValue() {
        AtomicBoolean fail = new AtomicBoolean(false);
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withSupplier(() -> {
                    if (fail.get()) {
                        throw new IllegalStateException("supplier down");
                    }
                    return "stale";
                })
                .withTtl(Duration.ofMinutes(5))
                .build();
        assertThat(fallback.refresh()).isEqualTo("stale");

        fail.set(true);
        // BUG-BE-104: failed refresh returns the retained stale entry.
        assertThat(fallback.refresh()).isEqualTo("stale");
        assertThat(fallback.provide(boom)).isEqualTo("stale");
    }

    @Test
    void refreshFailureRetainsExpiredEntryButProvideIgnoresIt() {
        // Diff-audit loop 62: refresh() catch returns entry.value with no
        // expiry check, while provide() treats expired entries as misses —
        // pin the asymmetry so adding an expiry check there goes RED.
        AtomicBoolean fail = new AtomicBoolean(false);
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withSupplier(() -> {
                    if (fail.get()) {
                        throw new IllegalStateException("supplier down");
                    }
                    return "v";
                })
                .withTtl(Duration.ofMillis(-1))
                .withDefault("dflt")
                .build();
        fallback.refresh();
        fail.set(true);
        assertThat(fallback.refresh()).isEqualTo("v");
        assertThat(fallback.provide(boom)).isEqualTo("dflt");
    }

    @Test
    void refreshFailureWithoutEntryThrowsIllegalState() {
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withSupplier(() -> {
                    throw new IllegalStateException("supplier down");
                })
                .build();
        assertThatThrownBy(fallback::refresh)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cache refresh failed");
    }

    @Test
    void invalidateClearsEntryAndProvideFallsToDefault() {
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withSupplier(() -> "v")
                .withTtl(Duration.ofMinutes(5))
                .withDefault("dflt")
                .build();
        fallback.refresh();
        fallback.invalidate();
        assertThat(fallback.getCachedValue()).isNull();
        assertThat(fallback.isValid()).isFalse();
        assertThat(fallback.provide(boom)).isEqualTo("dflt");
    }

    @Test
    void expiredEntryIsInvisibleToProvideAndIsValidButStillReadable() {
        // Negative TTL: born-expired deterministically, no sleeping.
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withSupplier(() -> "v")
                .withTtl(Duration.ofMillis(-1))
                .withDefault("dflt")
                .build();
        fallback.refresh();
        assertThat(fallback.isValid()).isFalse();
        assertThat(fallback.getCachedValue()).isEqualTo("v");
        assertThat(fallback.provide(boom)).isEqualTo("dflt");
    }

    @Test
    void supplierIsNotCalledByProvideUntilRefresh() {
        AtomicReference<String> supplied = new AtomicReference<>();
        CachedFallback<String> fallback = CachedFallback.<String>builder()
                .withSupplier(() -> {
                    supplied.set("called");
                    return "v";
                })
                .withDefault("dflt")
                .build();
        assertThat(fallback.provide(boom)).isEqualTo("dflt");
        assertThat(supplied.get()).isNull();
    }
}
