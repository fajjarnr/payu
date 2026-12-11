package id.payu.resilience.fallback;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Characterization of {@link FallbackProvider} default factories and the
 * {@code orElse} chain (loop 62). Pure library API: never a bean, no live
 * callers in the fleet today — pinned so first real use is not the test.
 */
class FallbackProviderTest {

    private final RuntimeException boom = new RuntimeException("boom");

    @Test
    void ofReturnsStaticValueForAnyException() {
        assertThat(FallbackProvider.of("v").provide(boom)).isEqualTo("v");
        assertThat(FallbackProvider.of("v").provide(new IllegalStateException("x"))).isEqualTo("v");
    }

    @Test
    void fromSupplierInvokesSupplierPerCall() {
        AtomicInteger calls = new AtomicInteger();
        Supplier<String> supplier = () -> "s" + calls.incrementAndGet();
        FallbackProvider<String> provider = FallbackProvider.fromSupplier(supplier);
        assertThat(provider.provide(boom)).isEqualTo("s1");
        assertThat(provider.provide(boom)).isEqualTo("s2");
    }

    @Test
    void fromExceptionMapsTheTriggeringException() {
        FallbackProvider<String> provider = FallbackProvider.fromException(
                e -> "mapped:" + e.getMessage());
        assertThat(provider.provide(boom)).isEqualTo("mapped:boom");
    }

    @Test
    void orElseFallsThroughToNextWhenPrimaryThrows() {
        FallbackProvider<String> primary = e -> {
            throw new IllegalStateException("primary down");
        };
        seenExceptionIsPassedToNext(primary);
    }

    private void seenExceptionIsPassedToNext(FallbackProvider<String> primary) {
        FallbackProvider<String> chained = primary.orElse(e -> "next:" + e.getMessage());
        // Next receives the ORIGINAL exception, not the primary's failure.
        assertThat(chained.provide(boom)).isEqualTo("next:boom");
    }

    @Test
    void orElseValueOverloadReturnsPrimaryElseStatic() {
        FallbackProvider<String> ok = FallbackProvider.of("primary");
        assertThat(ok.orElse("static").provide(boom)).isEqualTo("primary");

        FallbackProvider<String> failing = e -> {
            throw new IllegalStateException("down");
        };
        assertThat(failing.orElse("static").provide(boom)).isEqualTo("static");
    }

    @Test
    void orElsePropagatesWhenBothThrow() {
        FallbackProvider<String> failing = e -> {
            throw new IllegalStateException("primary down");
        };
        FallbackProvider<String> chained = failing.orElse(e -> {
            throw new IllegalArgumentException("next down");
        });
        assertThatThrownBy(() -> chained.provide(boom))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("next down");
    }
}
