package id.payu.quarkus.commons.validation;

import jakarta.validation.Constraint;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Annotation-structure pins for the five Quarkus Valid* annotations
 * (loop 83) via reflection (validators themselves are covered by
 * RegexValidatorsTest; no Hibernate Validator on this test classpath).
 *
 * <p>Pinned today but ticketed (QUARKUS-VALIDAMOUNT-PARITY-001):
 * ValidAmount's empty validatedBy is correct ONLY as constraint
 * composition — @DecimalMin/@Digits metas carry enforcement, and the
 * outer message() default never surfaces. The pin therefore asserts
 * all three together. Spring parity gaps (configurable min/max/
 * currency + AmountValidator) are ticketed, not fixed here.
 */
class ValidAnnotationsTest {

    private record Spec(Class<?> annotation, String message, Class<?>[] validatedBy) {
    }

    private static final Map<Class<?>, Spec> SPECS = Map.of(
            ValidNIK.class, new Spec(ValidNIK.class,
                    "NIK must be exactly 16 digits", new Class<?>[] {NIKValidator.class}),
            ValidAccountNumber.class, new Spec(ValidAccountNumber.class,
                    "Account number must be exactly 10 digits",
                    new Class<?>[] {AccountNumberValidator.class}),
            ValidEmail.class, new Spec(ValidEmail.class,
                    "Invalid email format", new Class<?>[] {EmailValidator.class}),
            ValidIndonesianPhoneNumber.class, new Spec(ValidIndonesianPhoneNumber.class,
                    "Invalid Indonesian phone number format",
                    new Class<?>[] {IndonesianPhoneNumberValidator.class}),
            ValidAmount.class, new Spec(ValidAmount.class,
                    "Invalid amount", new Class<?>[] {}));

    @Test
    void allFiveAnnotationsShareStructureAndExactMessageDefaults() throws Exception {
        assertThat(SPECS).hasSize(5);
        for (Spec spec : SPECS.values()) {
            Class<?> ann = spec.annotation();
            assertThat(ann.getAnnotation(Target.class).value())
                    .as(ann.getSimpleName())
                    .containsExactlyInAnyOrder(ElementType.FIELD, ElementType.PARAMETER);
            assertThat(ann.getAnnotation(Retention.class).value())
                    .isEqualTo(RetentionPolicy.RUNTIME);
            assertThat(ann.isAnnotationPresent(Documented.class)).isTrue();
            assertThat(ann.getAnnotation(Constraint.class).validatedBy())
                    .as(ann.getSimpleName())
                    .isEqualTo(spec.validatedBy());
            assertThat(ann.getMethod("message").getDefaultValue())
                    .as(ann.getSimpleName())
                    .isEqualTo(spec.message());
            assertThat(((Class[]) ann.getMethod("groups").getDefaultValue()))
                    .as(ann.getSimpleName()).isEmpty();
            assertThat(((Class[]) ann.getMethod("payload").getDefaultValue()))
                    .as(ann.getSimpleName()).isEmpty();
        }
    }

    @Test
    void validAmountComposesDecimalMinAndDigitsBehindEmptyValidatedBy() {
        // The empty validatedBy is only meaningful with these metas present.
        DecimalMin min = ValidAmount.class.getAnnotation(DecimalMin.class);
        assertThat(min).isNotNull();
        assertThat(min.value()).isEqualTo("0.01");
        assertThat(min.message()).isEqualTo("Amount must be greater than zero");

        Digits digits = ValidAmount.class.getAnnotation(Digits.class);
        assertThat(digits).isNotNull();
        assertThat(digits.integer()).isEqualTo(15);
        assertThat(digits.fraction()).isEqualTo(4);
        assertThat(digits.message())
                .isEqualTo("Amount must have at most 15 integer digits and 4 decimal places");

        assertThat(ValidAmount.class.getAnnotation(Constraint.class).validatedBy()).isEmpty();
    }
}
