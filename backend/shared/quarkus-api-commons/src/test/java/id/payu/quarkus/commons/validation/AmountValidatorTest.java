package id.payu.quarkus.commons.validation;

import jakarta.validation.ConstraintValidatorContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the Quarkus {@link AmountValidator} (loop 191,
 * QUARKUS-VALIDAMOUNT-PARITY-001) — mirror of the Spring twin's
 * AmountValidatorTest semantics, with a Proxy fake
 * ConstraintValidatorContext (no Mockito on this module's test
 * classpath, matching GlobalExceptionMapperTest style). Amounts are
 * expressed in CENTS in the annotation (movePointLeft(2)); templates
 * use %,.2f so Locale.US is pinned in setup like the Spring twin.
 * Dormant API: zero @ValidAmount call sites in backend/ today — this
 * port adopts the Spring contract so the first Quarkus caller does not
 * silently get different money bounds (floor 10.00 vs former 0.01).
 */
@DisplayName("AmountValidator (Quarkus)")
class AmountValidatorTest {

    @ValidAmount
    private BigDecimal defaultAmountField;

    @ValidAmount(min = 500, currency = "USD")
    private BigDecimal customMinField;

    @ValidAmount(max = Long.MAX_VALUE)
    private BigDecimal unlimitedField;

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

    /** Capturing Proxy fake: records template + disable/add calls. */
    private static final class CapturingContext {
        String template;
        boolean defaultDisabled;
        boolean violationAdded;
        // Non-final: the builder lambda reads this field at invocation time,
        // after the constructor assignment below (definite assignment forbids final).
        ConstraintValidatorContext context;

        CapturingContext() {
            ClassLoader cl = AmountValidatorTest.class.getClassLoader();
            ConstraintValidatorContext.ConstraintViolationBuilder builder =
                    (ConstraintValidatorContext.ConstraintViolationBuilder) Proxy.newProxyInstance(
                            cl,
                            new Class<?>[] {ConstraintValidatorContext.ConstraintViolationBuilder.class},
                            (proxy, method, args) -> {
                                if (method.getName().equals("addConstraintViolation")) {
                                    violationAdded = true;
                                    return context;
                                }
                                return defaultValue(method.getReturnType());
                            });
            this.context = (ConstraintValidatorContext) Proxy.newProxyInstance(
                    cl,
                    new Class<?>[] {ConstraintValidatorContext.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "disableDefaultConstraintViolation" -> defaultDisabled = true;
                            case "buildConstraintViolationWithTemplate" -> template = (String) args[0];
                            default -> {
                                return defaultValue(method.getReturnType());
                            }
                        }
                        return method.getName().equals("buildConstraintViolationWithTemplate")
                                ? builder : defaultValue(method.getReturnType());
                    });
        }

        private static Object defaultValue(Class<?> type) {
            if (!type.isPrimitive()) return null;
            if (type == boolean.class) return false;
            if (type == char.class) return '\0';
            return 0;
        }
    }

    @Nested
    @DisplayName("range validation with default annotation (min 10.00, max 2,500,000.00 IDR)")
    class DefaultRangeTests {

        @Test
        @DisplayName("below minimum fails with exact template and custom violation")
        void belowMinFailsWithTemplate() throws Exception {
            CapturingContext ctx = new CapturingContext();
            AmountValidator validator = validatorFor("defaultAmountField");

            assertThat(validator.isValid(new BigDecimal("9.99"), ctx.context)).isFalse();
            assertThat(ctx.template).isEqualTo("Amount must be at least 10.00 IDR");
            assertThat(ctx.defaultDisabled).isTrue();
            assertThat(ctx.violationAdded).isTrue();
        }

        @Test
        @DisplayName("fractional value below minimum fails (compareTo, no truncation)")
        void fractionalBelowMinFails() throws Exception {
            CapturingContext ctx = new CapturingContext();
            AmountValidator validator = validatorFor("defaultAmountField");

            assertThat(validator.isValid(new BigDecimal("9.999"), ctx.context)).isFalse();
        }

        @Test
        @DisplayName("exactly at minimum and maximum boundaries are valid")
        void boundariesInclusive() throws Exception {
            CapturingContext ctx = new CapturingContext();
            AmountValidator validator = validatorFor("defaultAmountField");

            assertThat(validator.isValid(new BigDecimal("10.00"), ctx.context)).isTrue();
            assertThat(validator.isValid(new BigDecimal("2500000.00"), ctx.context)).isTrue();
            assertThat(ctx.defaultDisabled).isFalse();
            assertThat(ctx.template).isNull();
        }

        @Test
        @DisplayName("above maximum fails with grouped-thousands template")
        void aboveMaxFailsWithGroupedTemplate() throws Exception {
            CapturingContext ctx = new CapturingContext();
            AmountValidator validator = validatorFor("defaultAmountField");

            assertThat(validator.isValid(new BigDecimal("2500000.01"), ctx.context)).isFalse();
            assertThat(ctx.template).isEqualTo("Amount must not exceed 2,500,000.00 IDR");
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
            CapturingContext ctx = new CapturingContext();
            AmountValidator validator = validatorFor("customMinField");

            assertThat(validator.isValid(new BigDecimal("4.99"), ctx.context)).isFalse();
            assertThat(ctx.template).isEqualTo("Amount must be at least 5.00 USD");
            assertThat(validator.isValid(new BigDecimal("5.00"), ctx.context)).isTrue();
        }

        @Test
        @DisplayName("max=Long.MAX_VALUE sentinel disables upper-bound check")
        void maxSentinelSkipsUpperCheck() throws Exception {
            AmountValidator validator = validatorFor("unlimitedField");

            assertThat(validator.isValid(new BigDecimal("999999999999"), null)).isTrue();
        }
    }
}
