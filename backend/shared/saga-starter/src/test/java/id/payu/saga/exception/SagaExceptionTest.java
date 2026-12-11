package id.payu.saga.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the saga exception hierarchy (loop 68): all 12
 * constructors, getMessage() suffix decoration, and subclass fields.
 * Scope honesty: no main code throws these types today — contract
 * characterization for first real use.
 */
@DisplayName("Saga exception hierarchy")
class SagaExceptionTest {

    private final RuntimeException cause = new RuntimeException("root");

    @Nested
    @DisplayName("SagaException constructors and message decoration")
    class SagaExceptionTests {

        @Test
        @DisplayName("should return plain message when all fields null (message-only ctor)")
        void shouldReturnPlainMessage() {
            SagaException ex = new SagaException("plain");
            assertThat(ex.getMessage()).isEqualTo("plain");
            assertThat(ex.getSagaId()).isNull();
            assertThat(ex.getSagaType()).isNull();
            assertThat(ex.getStepName()).isNull();
            assertThat(ex.getCause()).isNull();
        }

        @Test
        @DisplayName("should preserve cause with plain message (message+cause ctor)")
        void shouldPreserveCause() {
            SagaException ex = new SagaException("wrapped", cause);
            assertThat(ex.getMessage()).isEqualTo("wrapped");
            assertThat(ex.getCause()).isSameAs(cause);
            assertThat(ex.getSagaId()).isNull();
        }

        @Test
        @DisplayName("should append sagaId then sagaType suffixes (3-arg ctor)")
        void shouldAppendIdAndTypeSuffixes() {
            SagaException ex = new SagaException("boom", "saga-1", "transfer");
            assertThat(ex.getMessage()).isEqualTo("boom [sagaId=saga-1] [sagaType=transfer]");
            assertThat(ex.getStepName()).isNull();
        }

        @Test
        @DisplayName("should append step suffix last (4-arg ctor)")
        void shouldAppendStepSuffix() {
            SagaException ex = new SagaException("boom", "saga-1", "transfer", "debit");
            assertThat(ex.getMessage()).isEqualTo("boom [sagaId=saga-1] [sagaType=transfer] [step=debit]");
            assertThat(ex.getStepName()).isEqualTo("debit");
        }

        @Test
        @DisplayName("should preserve cause and all suffixes (5-arg ctor)")
        void shouldPreserveCauseAndAllSuffixes() {
            SagaException ex = new SagaException("boom", cause, "saga-1", "transfer", "debit");
            assertThat(ex.getMessage()).isEqualTo("boom [sagaId=saga-1] [sagaType=transfer] [step=debit]");
            assertThat(ex.getCause()).isSameAs(cause);
            assertThat(ex.getSagaId()).isEqualTo("saga-1");
            assertThat(ex.getSagaType()).isEqualTo("transfer");
            assertThat(ex.getStepName()).isEqualTo("debit");
        }
    }

    @Nested
    @DisplayName("SagaNotFoundException")
    class NotFoundTests {

        @Test
        @DisplayName("should carry sagaId with null sagaType (1-arg ctor)")
        void shouldCarryIdOnly() {
            SagaNotFoundException ex = new SagaNotFoundException("saga-9");
            assertThat(ex.getSagaId()).isEqualTo("saga-9");
            assertThat(ex.getSagaType()).isNull();
            assertThat(ex.getMessage()).isEqualTo("Saga instance not found: saga-9 [sagaId=saga-9]");
        }

        @Test
        @DisplayName("should carry sagaId and sagaType (2-arg ctor)")
        void shouldCarryIdAndType() {
            SagaNotFoundException ex = new SagaNotFoundException("saga-9", "transfer");
            assertThat(ex.getMessage()).isEqualTo(
                    "Saga instance not found: saga-9 [sagaId=saga-9] [sagaType=transfer]");
        }
    }

    @Nested
    @DisplayName("SagaStateException")
    class StateTests {

        @Test
        @DisplayName("should format transition message with null sagaType (3-arg ctor)")
        void shouldFormatWithNullType() {
            SagaStateException ex = new SagaStateException("saga-1", "RUNNING", "FAILED");
            assertThat(ex.getCurrentState()).isEqualTo("RUNNING");
            assertThat(ex.getAttemptedState()).isEqualTo("FAILED");
            assertThat(ex.getSagaType()).isNull();
            assertThat(ex.getMessage()).isEqualTo("Invalid state transition from RUNNING to FAILED [sagaId=saga-1]");
        }

        @Test
        @DisplayName("should include sagaType suffix (4-arg ctor)")
        void shouldIncludeSagaType() {
            SagaStateException ex = new SagaStateException("saga-1", "transfer", "RUNNING", "FAILED");
            assertThat(ex.getMessage()).isEqualTo(
                    "Invalid state transition from RUNNING to FAILED [sagaId=saga-1] [sagaType=transfer]");
        }
    }

    @Nested
    @DisplayName("CompensationException")
    class CompensationTests {

        @Test
        @DisplayName("should default lists to null and mark step COMPENSATION (3-arg ctor)")
        void shouldDefaultNullLists() {
            CompensationException ex = new CompensationException("saga-1", "transfer", "compensation failed");
            assertThat(ex.getCompensatedSteps()).isNull();
            assertThat(ex.getFailedSteps()).isNull();
            assertThat(ex.getStepName()).isEqualTo("COMPENSATION");
            assertThat(ex.getMessage()).isEqualTo(
                    "compensation failed [sagaId=saga-1] [sagaType=transfer] [step=COMPENSATION]");
        }

        @Test
        @DisplayName("should preserve compensated and failed step lists (5-arg ctor)")
        void shouldPreserveLists() {
            CompensationException ex = new CompensationException("saga-1", "transfer", "partial",
                    List.of("debit"), List.of("credit"));
            assertThat(ex.getCompensatedSteps()).containsExactly("debit");
            assertThat(ex.getFailedSteps()).containsExactly("credit");
        }

        @Test
        @DisplayName("should preserve cause with null lists (cause ctor)")
        void shouldPreserveCause() {
            CompensationException ex = new CompensationException("saga-1", "transfer", "compensation failed", cause);
            assertThat(ex.getCause()).isSameAs(cause);
            assertThat(ex.getCompensatedSteps()).isNull();
            assertThat(ex.getFailedSteps()).isNull();
            assertThat(ex.getMessage()).isEqualTo(
                    "compensation failed [sagaId=saga-1] [sagaType=transfer] [step=COMPENSATION]");
        }
    }
}
