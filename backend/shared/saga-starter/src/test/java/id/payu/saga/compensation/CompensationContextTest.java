package id.payu.saga.compensation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link CompensationContext} (loop 68).
 * Behavioral pins incl. Lombok builder-default freshness per instance.
 * Scope honesty: no main code dispatches through CompensationContext
 * today — this pins the library contract for first real use.
 */
@DisplayName("CompensationContext")
class CompensationContextTest {

    @Nested
    @DisplayName("forStep factory")
    class ForStepTests {

        @Test
        @DisplayName("should populate fields with timestamp bounded by surrounding instants")
        void shouldPopulateFieldsWithBoundedTimestamp() {
            Object data = new Object();
            Instant before = Instant.now();
            CompensationContext<Object> ctx = CompensationContext.forStep("saga-1", "transfer", "debit", data);
            Instant after = Instant.now();

            assertThat(ctx.getSagaId()).isEqualTo("saga-1");
            assertThat(ctx.getSagaType()).isEqualTo("transfer");
            assertThat(ctx.getStepName()).isEqualTo("debit");
            assertThat(ctx.getSagaData()).isSameAs(data);
            assertThat(ctx.getOriginalStepTimestamp()).satisfies(t -> {
                assertThat(t.isBefore(before)).isFalse();
                assertThat(t.isAfter(after)).isFalse();
            });
            assertThat(ctx.getOriginalResult()).isNull();
            assertThat(ctx.getError()).isNull();
            assertThat(ctx.getMetadata()).isEmpty();
            assertThat(ctx.getCompensatedSteps()).isEmpty();
            assertThat(ctx.isPartialCompensation()).isFalse();
        }
    }

    @Nested
    @DisplayName("builder defaults isolation")
    class BuilderIsolationTests {

        @Test
        @DisplayName("should not leak metadata or compensated steps between instances")
        void shouldIsolateBuilderDefaultsPerInstance() {
            CompensationContext<String> a = CompensationContext.forStep("s1", "t", "step-a", "data");
            CompensationContext<String> b = CompensationContext.forStep("s2", "t", "step-b", "data");

            a.withMetadata("k", "v");
            a.markStepCompensated("step-a");

            assertThat(b.getMetadata()).isEmpty();
            assertThat(b.getCompensatedSteps()).isEmpty();
            assertThat(b.isPartialCompensation()).isFalse();
        }
    }

    @Nested
    @DisplayName("withMetadata")
    class WithMetadataTests {

        @Test
        @DisplayName("should put value and return same instance for chaining")
        void shouldPutAndReturnSameInstance() {
            CompensationContext<String> ctx = CompensationContext.forStep("s1", "t", "step", "data");
            CompensationContext<String> returned = ctx.withMetadata("region", "id");

            assertThat(returned).isSameAs(ctx);
            assertThat(ctx.getMetadata()).containsEntry("region", "id");
        }

        @Test
        @DisplayName("should recreate metadata map when null")
        void shouldRecoverFromNullMetadata() {
            CompensationContext<String> ctx = CompensationContext.forStep("s1", "t", "step", "data");
            ctx.setMetadata(null);

            ctx.withMetadata("k", "v");

            assertThat(ctx.getMetadata()).containsEntry("k", "v");
        }
    }

    @Nested
    @DisplayName("markStepCompensated / isStepCompensated")
    class MarkCompensatedTests {

        @Test
        @DisplayName("should record step, set partial flag, and report containment")
        void shouldRecordStepAndPartialFlag() {
            CompensationContext<String> ctx = CompensationContext.forStep("s1", "t", "step", "data");

            ctx.markStepCompensated("debit");

            assertThat(ctx.getCompensatedSteps()).containsExactly("debit");
            assertThat(ctx.isPartialCompensation()).isTrue();
            assertThat(ctx.isStepCompensated("debit")).isTrue();
            assertThat(ctx.isStepCompensated("credit")).isFalse();
        }

        @Test
        @DisplayName("should recover from null compensatedSteps list")
        void shouldRecoverFromNullList() {
            CompensationContext<String> ctx = CompensationContext.forStep("s1", "t", "step", "data");
            ctx.setCompensatedSteps(null);

            assertThat(ctx.isStepCompensated("debit")).isFalse();

            ctx.markStepCompensated("debit");

            assertThat(ctx.getCompensatedSteps()).containsExactly("debit");
            assertThat(ctx.isStepCompensated("debit")).isTrue();
        }

        @Test
        @DisplayName("builder defaults are mutable-per-instance (smoke via Map/List types)")
        void builderDefaultsAreEmptyCollections() {
            CompensationContext<String> ctx = CompensationContext.<String>builder().build();
            assertThat(ctx.getMetadata()).isEqualTo(Map.of());
            assertThat(ctx.getCompensatedSteps()).isEqualTo(List.of());
        }
    }
}
