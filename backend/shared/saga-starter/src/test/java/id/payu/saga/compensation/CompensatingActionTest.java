package id.payu.saga.compensation;

import id.payu.saga.model.StepResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link CompensatingAction} defaults/factories (loop 68).
 * Scope honesty: no main code dispatches through this interface today
 * (SagaOrchestrator uses SagaStep's Function compensation field) — this
 * pins the library contract for first real use.
 */
@DisplayName("CompensatingAction")
class CompensatingActionTest {

    static class NamedAction implements CompensatingAction<String> {
        @Override
        public StepResult<String> compensate(String ctx) {
            return StepResult.success(ctx);
        }
    }

    @Nested
    @DisplayName("default methods")
    class DefaultsTests {

        @Test
        @DisplayName("should default name to simple class name")
        void shouldDefaultNameToSimpleClassName() {
            assertThat(new NamedAction().getName()).isEqualTo("NamedAction");
        }

        @Test
        @DisplayName("should default isApplicable true and order 0")
        void shouldDefaultApplicableAndOrder() {
            NamedAction action = new NamedAction();
            assertThat(action.isApplicable("anything")).isTrue();
            assertThat(action.getOrder()).isZero();
        }
    }

    @Nested
    @DisplayName("of() factory")
    class OfFactoryTests {

        @Test
        @DisplayName("should delegate compensate to the supplied function")
        void shouldDelegateToFunction() {
            StepResult<String> sentinel = StepResult.success("done");
            CompensatingAction<String> action = CompensatingAction.of(ctx -> sentinel);

            assertThat(action.compensate("input")).isSameAs(sentinel);
            assertThat(action.isApplicable("input")).isTrue();
            assertThat(action.getOrder()).isZero();
        }
    }

    @Nested
    @DisplayName("named() factory")
    class NamedFactoryTests {

        @Test
        @DisplayName("should override name while inheriting other defaults and delegate")
        void shouldOverrideNameAndDelegate() {
            StepResult<String> sentinel = StepResult.success("done");
            CompensatingAction<String> action = CompensatingAction.named("refund", ctx -> sentinel);

            assertThat(action.getName()).isEqualTo("refund");
            assertThat(action.compensate("input")).isSameAs(sentinel);
            assertThat(action.isApplicable("input")).isTrue();
            assertThat(action.getOrder()).isZero();
        }
    }
}
