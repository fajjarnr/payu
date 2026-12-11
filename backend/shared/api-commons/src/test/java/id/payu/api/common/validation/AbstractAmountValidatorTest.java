package id.payu.api.common.validation;

import jakarta.validation.ConstraintValidatorContext;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Delegation contract of {@link AbstractAmountValidator} (loop 86) via a
 * counting test subclass: null short-circuits to valid WITHOUT invoking
 * the delegate (the concrete AmountValidator redundantly guards null
 * itself, so the base contract is only provable here).
 */
class AbstractAmountValidatorTest {

    static class CountingValidator extends AbstractAmountValidator<ValidAmount> {
        final AtomicInteger calls = new AtomicInteger();
        volatile boolean result = true;
        volatile BigDecimal seenValue;
        volatile ConstraintValidatorContext seenContext;

        @Override
        protected boolean isValidAmount(BigDecimal value, ConstraintValidatorContext context) {
            calls.incrementAndGet();
            seenValue = value;
            seenContext = context;
            return result;
        }
    }

    @Test
    void nullIsValidWithoutDelegating() {
        CountingValidator validator = new CountingValidator();

        assertThat(validator.isValid(null, mock(ConstraintValidatorContext.class))).isTrue();
        assertThat(validator.calls.get()).isZero();
    }

    @Test
    void nonNullDelegatesExactlyOnceWithIdenticalArguments() {
        CountingValidator validator = new CountingValidator();
        ConstraintValidatorContext context = mock(ConstraintValidatorContext.class);
        BigDecimal value = new BigDecimal("1200.0000");
        validator.result = false;

        assertThat(validator.isValid(value, context)).isFalse();
        assertThat(validator.calls.get()).isEqualTo(1);
        assertThat(validator.seenValue).isSameAs(value);
        assertThat(validator.seenContext).isSameAs(context);
    }

    @Test
    void delegateTruePropagates() {
        CountingValidator validator = new CountingValidator();
        validator.result = true;

        assertThat(validator.isValid(new BigDecimal("1"), null)).isTrue();
        assertThat(validator.calls.get()).isEqualTo(1);
    }
}
