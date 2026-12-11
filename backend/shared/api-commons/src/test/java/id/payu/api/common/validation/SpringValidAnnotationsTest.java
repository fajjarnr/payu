package id.payu.api.common.validation;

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
 * Annotation-structure pins for the Spring Valid* annotations in
 * api-commons (loop 86), mirroring the Quarkus loop-83 Spec-map test.
 * Validator behavior itself is covered by RegexValidatorsTest /
 * AmountValidatorTest; this pins declaration wiring only.
 */
class SpringValidAnnotationsTest {

    private record Spec(Class<?> annotation, String message, Class<?>[] validatedBy) {
    }

    @Test
    void allFiveAnnotationsShareStructureAndExactMessageDefaults() throws Exception {
        Map<Class<?>, Spec> specs = Map.of(
                ValidNIK.class, new Spec(ValidNIK.class,
                        "NIK must be exactly 16 digits", new Class<?>[] {NIKValidator.class}),
                ValidAccountNumber.class, new Spec(ValidAccountNumber.class,
                        "Account number must be exactly 10 digits",
                        new Class<?>[] {AccountNumberValidator.class}),
                ValidEmail.class, new Spec(ValidEmail.class,
                        "Invalid email format", new Class<?>[] {EmailValidator.class}),
                ValidIndonesianPhoneNumber.class, new Spec(ValidIndonesianPhoneNumber.class,
                        "Invalid Indonesian phone number format. Use +628xxxxxxxxx or 08xxxxxxxxx",
                        new Class<?>[] {IndonesianPhoneNumberValidator.class}),
                ValidAmount.class, new Spec(ValidAmount.class,
                        "Invalid amount", new Class<?>[] {AmountValidator.class}));

        assertThat(specs).hasSize(5);
        for (Spec spec : specs.values()) {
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
    void extraAttributeDefaultsPinned() throws Exception {
        assertThat(ValidEmail.class.getMethod("indonesianDomainsOnly").getDefaultValue())
                .isEqualTo(false);
        assertThat(ValidIndonesianPhoneNumber.class.getMethod("allowMobileFormat").getDefaultValue())
                .isEqualTo(true);
        assertThat(ValidAmount.class.getMethod("currency").getDefaultValue()).isEqualTo("IDR");
    }
}
