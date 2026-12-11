package id.payu.archunit;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import id.payu.sensitivefixtures.AnnotatedAccount;
import id.payu.sensitivefixtures.UnannotatedAccount;
import id.payu.sensitivefixtures.StaticAccountNumber;
import id.payu.sensitivefixtures.UnannotatedPinCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Behavioral tests for {@link SensitiveFieldRules} (loop 56).
 * Fixtures live in id.payu.sensitivefixtures because the rule itself
 * scopes to id.payu.. minus id.payu.archunit.. — fixtures under the
 * starter's own package would be silently excluded (vacuous tests).
 * The importer is deliberately plain (test classes included).
 */
class SensitiveFieldRulesTest {

    private final ClassFileImporter importer = new ClassFileImporter();

    @Test
    void multiWordSensitiveFieldsWithoutAnnotationViolate() {
        JavaClasses classes = importer.importClasses(UnannotatedAccount.class);
        assertThat(classes).isNotEmpty();

        assertThatThrownBy(() -> SensitiveFieldRules.fieldsMatchingMustBeAnnotated().check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("accountNumber")
                .hasMessageContaining("fullName");
    }

    @Test
    void annotatedSensitiveFieldPasses() {
        JavaClasses classes = importer.importClasses(AnnotatedAccount.class);
        assertThat(classes).isNotEmpty();

        assertThatCode(() -> SensitiveFieldRules.fieldsMatchingMustBeAnnotated().check(classes))
                .doesNotThrowAnyException();
    }

    @Test
    void pinCodeWithoutAnnotationViolates() {
        JavaClasses classes = importer.importClasses(UnannotatedPinCode.class);
        assertThat(classes).isNotEmpty();

        assertThatThrownBy(() -> SensitiveFieldRules.fieldsMatchingMustBeAnnotated().check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("pinCode");
    }


    @Test
    void staticSensitiveNamedFieldIsSkipped() {
        JavaClasses classes = importer.importClasses(StaticAccountNumber.class);
        assertThat(classes).isNotEmpty();

        assertThatCode(() -> SensitiveFieldRules.fieldsMatchingMustBeAnnotated().check(classes))
                .doesNotThrowAnyException();
    }
}
