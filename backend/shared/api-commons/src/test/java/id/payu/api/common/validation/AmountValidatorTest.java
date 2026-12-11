package id.payu.api.common.validation;

import jakarta.validation.ConstraintValidatorContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
/**
 * Unit tests for {@link AmountValidator} (loop 74). Amounts are expressed
 * in CENTS in the annotation (movePointLeft(2)); comparisons use
 * BigDecimal.compareTo (inclusive boundaries). Templates are formatted
 * with %,.2f (default-locale sensitive) — pinned under Locale.US set in
 * setup and restored in teardown. Real annotation instances via dummy
 * fields pin the annotation defaults (min 1000 / max 250000000 / IDR).
 * Dormant API: zero @ValidAmount call sites in backend/ today.
 */
@DisplayName("AmountValidator")
@ExtendWith(MockitoExtension.class)
class AmountValidatorTest {

    @ValidAmount
    private BigDecimal defaultAmountField;

    @ValidAmount(min = 500, currency = "USD")
    private BigDecimal customMinField;

    @ValidAmount(max = Long.MAX_VALUE)
    private BigDecimal unlimitedField;

    @Mock
    private ConstraintValidatorContext context;

    @Mock
    private ConstraintValidatorContext.ConstraintViolationBuilder violationBuilder;

    private Locale originalLocale;

    @BeforeEach
    void pinLocale() {
        originalLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    private AmountValidator validatorFor(String fieldName) throws Exception {
        AmountValidator validator = new AmountValidator();
        validator.initialize(AmountValidatorTest.class
                .getDeclaredField(fieldName).getAnnotation(ValidAmount.class));
        return validator;
    }

    private void stubViolationCapture() {
        lenient().when(context.buildConstraintViolationWithTemplate(anyString()))
                .thenReturn(violationBuilder);
        lenient().when(violationBuilder.addConstraintViolation()).thenReturn(context);
    }

    private String capturedTemplate() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(context).buildConstraintViolationWithTemplate(captor.capture());
        return captor.getValue();
    }

    @Nested
    @DisplayName("range validation with default annotation (min 10.00, max 2,500,000.00 IDR)")
    class DefaultRangeTests {

        @Test
        @DisplayName("below minimum fails with exact template and custom violation")
        void belowMinFailsWithTemplate() throws Exception {
            stubViolationCapture();
            AmountValidator validator = validatorFor("defaultAmountField");

            assertThat(validator.isValid(new BigDecimal("9.99"), context)).isFalse();
            assertThat(capturedTemplate()).isEqualTo("Amount must be at least 10.00 IDR");
            verify(context).disableDefaultConstraintViolation();
            verify(violationBuilder).addConstraintViolation();
        }

        @Test
        @DisplayName("fractional value below minimum fails (compareTo, no truncation)")
        void fractionalBelowMinFails() throws Exception {
            stubViolationCapture();
            AmountValidator validator = validatorFor("defaultAmountField");

            assertThat(validator.isValid(new BigDecimal("9.999"), context)).isFalse();
        }

        @Test
        @DisplayName("exactly at minimum and maximum boundaries are valid")
        void boundariesInclusive() throws Exception {
            AmountValidator validator = validatorFor("defaultAmountField");

            assertThat(validator.isValid(new BigDecimal("10.00"), context)).isTrue();
            assertThat(validator.isValid(new BigDecimal("2500000.00"), context)).isTrue();
            verify(context, never()).disableDefaultConstraintViolation();
        }

        @Test
        @DisplayName("above maximum fails with grouped-thousands template")
        void aboveMaxFailsWithGroupedTemplate() throws Exception {
            stubViolationCapture();
            AmountValidator validator = validatorFor("defaultAmountField");

            assertThat(validator.isValid(new BigDecimal("2500000.01"), context)).isFalse();
            assertThat(capturedTemplate()).isEqualTo("Amount must not exceed 2,500,000.00 IDR");
        }

        @Test
        @DisplayName("null amount is valid (base class defers to @NotNull)")
        void nullIsValid() throws Exception {
            AmountValidator validator = validatorFor("defaultAmountField");
            assertThat(validator.isValid(null, null)).isTrue();
        }
    }

    @Nested
    @DisplayName("custom annotation values")
    class CustomAnnotationTests {

        @Test
        @DisplayName("custom min and currency flow into comparison and template")
        void customMinAndCurrency() throws Exception {
            stubViolationCapture();
            AmountValidator validator = validatorFor("customMinField");

            assertThat(validator.isValid(new BigDecimal("4.99"), context)).isFalse();
            assertThat(capturedTemplate()).isEqualTo("Amount must be at least 5.00 USD");
            assertThat(validator.isValid(new BigDecimal("5.00"), context)).isTrue();
        }

        @Test
        @DisplayName("max=Long.MAX_VALUE sentinel disables upper-bound check")
        void maxSentinelSkipsUpperCheck() throws Exception {
            AmountValidator validator = validatorFor("unlimitedField");

            assertThat(validator.isValid(new BigDecimal("999999999999"), context)).isTrue();
        }
    }
}
