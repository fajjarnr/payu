package id.payu.quarkus.commons.validation;

import jakarta.validation.Constraint;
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
 * <p>QUARKUS-VALIDAMOUNT-PARITY-001 resolved (loop 191) by porting the
 * Spring contract: ValidAmount now delegates to AmountValidator with
 * min/max/currency attributes (defaults 1000 / 250000000 / IDR, amounts
 * in cents) instead of the former @DecimalMin/@Digits composition.
 * Consequence: the generic digits/scale enforcement of the composition
 * is gone and the floor rises 0.01 → 10.00, exactly as on the Spring
 * twin. Zero @ValidAmount call sites exist in backend/ today.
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
                    "Invalid amount", new Class<?>[] {AmountValidator.class}));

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
    void validAmountPortsSpringContract() throws Exception {
        // Enforcement now lives in AmountValidator (validatedBy), not meta
        // composition — parity with the Spring twin (loop 191).
        assertThat(ValidAmount.class.getAnnotation(Constraint.class).validatedBy())
                .containsExactly(AmountValidator.class);
        assertThat(ValidAmount.class.getAnnotation(jakarta.validation.constraints.DecimalMin.class)).isNull();
        assertThat(ValidAmount.class.getAnnotation(jakarta.validation.constraints.Digits.class)).isNull();

        assertThat(ValidAmount.class.getMethod("min").getDefaultValue()).isEqualTo(1000L);
        assertThat(ValidAmount.class.getMethod("max").getDefaultValue()).isEqualTo(250000000L);
        assertThat(ValidAmount.class.getMethod("currency").getDefaultValue()).isEqualTo("IDR");
    }
}
