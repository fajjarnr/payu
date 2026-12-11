package id.payu.quarkus.commons.validation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization of the regex delegates (loop 53): requiredness is
 * delegated — null/blank are valid per AbstractRegexValidator contract.
 * Patterns live in ApiConstants; semantic checks (e.g. real NIK birth
 * dates) are intentionally NOT asserted (pattern is length/digits only).
 * The email pattern is lax by design; only unambiguous cases are pinned.
 */
class RegexValidatorsTest {

    @Test
    void nullAndBlankAreValidForAllValidators() {
        assertTrue(new NIKValidator().isValid(null, null));
        assertTrue(new NIKValidator().isValid("  ", null));
        assertTrue(new AccountNumberValidator().isValid(null, null));
        assertTrue(new EmailValidator().isValid("", null));
        assertTrue(new IndonesianPhoneNumberValidator().isValid(null, null));
    }

    @Test
    void nikRequiresExactly16Digits() {
        NIKValidator validator = new NIKValidator();
        assertTrue(validator.isValid("3171011234567890", null));
        assertFalse(validator.isValid("317101123456789", null));   // 15 digits
        assertFalse(validator.isValid("31710112345678901", null)); // 17 digits
        assertFalse(validator.isValid("317101123456789A", null));  // letter
    }

    @Test
    void accountNumberRequiresExactly10Digits() {
        AccountNumberValidator validator = new AccountNumberValidator();
        assertTrue(validator.isValid("1234567890", null));
        assertFalse(validator.isValid("123456789", null));   // 9 digits
        assertFalse(validator.isValid("12345678901", null)); // 11 digits
        assertFalse(validator.isValid("123456789A", null));  // letter
    }

    @Test
    void emailRequiresLocalPartAtAndDomainPart() {
        EmailValidator validator = new EmailValidator();
        assertTrue(validator.isValid("user@example.com", null));
        assertTrue(validator.isValid("user.name+tag@sub.example.co.id", null));
        assertFalse(validator.isValid("userexample.com", null)); // no @
        assertFalse(validator.isValid("user@", null));           // nothing after @
        assertFalse(validator.isValid("@example.com", null));    // no local part
    }

    @Test
    void indonesianPhoneAcceptsThreeBranches() {
        IndonesianPhoneNumberValidator validator = new IndonesianPhoneNumberValidator();
        assertTrue(validator.isValid("+628123456789", null)); // +628 branch
        assertTrue(validator.isValid("628123456789", null));  // 628 branch
        assertTrue(validator.isValid("081234567890", null));  // 08 branch
        assertFalse(validator.isValid("+628012345678", null)); // 0 after +628
        assertFalse(validator.isValid("071234567890", null));  // 07 prefix: no branch
        assertFalse(validator.isValid("0812abc67890", null));  // letters
    }
}
