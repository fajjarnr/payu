package id.payu.api.common.validation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the Spring api-commons regex validators (loop 74),
 * mirroring the Quarkus twin suite (loop 53). Activation honesty:
 * DORMANT — zero call sites for these annotations anywhere in backend/;
 * pure library API pinned for first real use. Base-class semantics
 * (null/blank -> valid, delegating to @NotNull/@NotBlank) proven through
 * the concretes since the bases are abstract. Locale pinned to US
 * (EmailValidator lowercases domain with the default locale).
 */
@DisplayName("Regex validators (api-commons)")
class RegexValidatorsTest {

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

    @ValidEmail
    private String defaultEmailField;

    @ValidEmail(indonesianDomainsOnly = true)
    private String indonesianEmailField;

    @ValidIndonesianPhoneNumber
    private String defaultPhoneField;

    @ValidIndonesianPhoneNumber(allowMobileFormat = false)
    private String intlOnlyPhoneField;

    private static <A extends java.lang.annotation.Annotation> A annotationOn(String fieldName, Class<A> type)
            throws Exception {
        return RegexValidatorsTest.class.getDeclaredField(fieldName).getAnnotation(type);
    }

    private EmailValidator emailValidator(boolean indonesianOnly) throws Exception {
        EmailValidator validator = new EmailValidator();
        validator.initialize(annotationOn(indonesianOnly ? "indonesianEmailField" : "defaultEmailField",
                ValidEmail.class));
        return validator;
    }

    private IndonesianPhoneNumberValidator phoneValidator(boolean allowMobile) throws Exception {
        IndonesianPhoneNumberValidator validator = new IndonesianPhoneNumberValidator();
        validator.initialize(annotationOn(allowMobile ? "defaultPhoneField" : "intlOnlyPhoneField",
                ValidIndonesianPhoneNumber.class));
        return validator;
    }

    @Nested
    @DisplayName("AbstractRegexValidator base semantics (via NIKValidator)")
    class BaseSemanticsTests {

        private final NIKValidator validator = new NIKValidator();

        @Test
        @DisplayName("null, empty and whitespace-only are valid (defer to @NotNull/@NotBlank)")
        void nullAndBlankAreValid() {
            assertThat(validator.isValid(null, null)).isTrue();
            assertThat(validator.isValid("", null)).isTrue();
            assertThat(validator.isValid("   ", null)).isTrue();
        }

        @Test
        @DisplayName("padded valid NIK fails (trim applies only to the emptiness check)")
        void paddedValueFailsPattern() {
            assertThat(validator.isValid(" 3171000000000001 ", null)).isFalse();
        }
    }

    @Nested
    @DisplayName("NIKValidator")
    class NikTests {

        private final NIKValidator validator = new NIKValidator();

        @Test
        @DisplayName("exactly 16 digits pass; 15/17/letters fail")
        void nikLengthAndCharset() {
            assertThat(validator.isValid("3171000000000001", null)).isTrue();
            assertThat(validator.isValid("317100000000001", null)).isFalse();
            assertThat(validator.isValid("31710000000000012", null)).isFalse();
            assertThat(validator.isValid("31710000000000AB", null)).isFalse();
        }
    }

    @Nested
    @DisplayName("AccountNumberValidator")
    class AccountNumberTests {

        private final AccountNumberValidator validator = new AccountNumberValidator();

        @Test
        @DisplayName("exactly 10 digits pass; 9/11 fail")
        void accountLength() {
            assertThat(validator.isValid("1234567890", null)).isTrue();
            assertThat(validator.isValid("123456789", null)).isFalse();
            assertThat(validator.isValid("12345678901", null)).isFalse();
            assertThat(validator.isValid("12345ABC90", null)).isFalse();
        }
    }

    @Nested
    @DisplayName("EmailValidator")
    class EmailTests {

        @Test
        @DisplayName("generic mode accepts loose-pattern addresses, rejects missing parts")
        void genericMode() throws Exception {
            EmailValidator validator = emailValidator(false);
            assertThat(validator.isValid("user@example.com", null)).isTrue();
            assertThat(validator.isValid("a@b", null)).isTrue();
            assertThat(validator.isValid("plainaddress", null)).isFalse();
            assertThat(validator.isValid("user@", null)).isFalse();
        }

        @Test
        @DisplayName("indonesian-only mode: .id and known providers pass, others fail")
        void indonesianOnlyMode() throws Exception {
            EmailValidator validator = emailValidator(true);
            assertThat(validator.isValid("user@gmail.com", null)).isTrue();
            assertThat(validator.isValid("user@domain.co.id", null)).isTrue();
            assertThat(validator.isValid("USER@GMAIL.COM", null)).isTrue();
            assertThat(validator.isValid("user@example.com", null)).isFalse();
            assertThat(validator.isValid("user@sub.gmail.com", null)).isFalse();
            assertThat(validator.isValid("user@notgmail.com", null)).isFalse();
        }

        @Test
        @DisplayName("uninitialized validator behaves as generic mode (field default false)")
        void uninitializedIsGenericMode() {
            assertThat(new EmailValidator().isValid("user@example.com", null)).isTrue();
        }
    }

    @Nested
    @DisplayName("IndonesianPhoneNumberValidator")
    class PhoneTests {

        @Test
        @DisplayName("default annotation (allowMobileFormat=true) accepts intl and mobile formats")
        void defaultAnnotationAcceptsMobile() throws Exception {
            IndonesianPhoneNumberValidator validator = phoneValidator(true);
            assertThat(validator.isValid("+62812345678", null)).isTrue();
            assertThat(validator.isValid("62812345678", null)).isTrue();
            assertThat(validator.isValid("0812345678", null)).isTrue();
            assertThat(validator.isValid("021123456", null)).isFalse();
        }

        @Test
        @DisplayName("allowMobileFormat=false rejects 08 format but accepts international")
        void intlOnlyRejectsMobile() throws Exception {
            IndonesianPhoneNumberValidator validator = phoneValidator(false);
            assertThat(validator.isValid("0812345678", null)).isFalse();
            assertThat(validator.isValid("+62812345678", null)).isTrue();
        }

        @Test
        @DisplayName("uninitialized validator rejects mobile (field default false diverges from annotation default true)")
        void uninitializedRejectsMobile() {
            IndonesianPhoneNumberValidator validator = new IndonesianPhoneNumberValidator();
            assertThat(validator.isValid("0812345678", null)).isFalse();
            assertThat(validator.isValid("+62812345678", null)).isTrue();
        }

        @Test
        @DisplayName("shortest international form passes, one digit shorter fails")
        void lengthBoundaries() throws Exception {
            IndonesianPhoneNumberValidator validator = phoneValidator(true);
            assertThat(validator.isValid("+6281234567", null)).isTrue();
            assertThat(validator.isValid("+628123456", null)).isFalse();
        }
    }
}
