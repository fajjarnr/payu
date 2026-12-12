package id.payu.quarkus.commons.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Mirror pins for the loop-151/167 masking specification (verbatim copy in
 * {@link PiiLogMasking}): grouped/spaced/contiguous cards, Amex, phone
 * (grouped + contiguous), SSN, overlong-run fallthrough, stitch guards,
 * secrets and email. Kept in step with security-starter's
 * LogbackMaskingFilterTest by construction — same cases, same expectations.
 */
class PiiLogMaskingTest {

    @Test
    void groupedAndSpacedCardsMasked() {
        assertThat(PiiLogMasking.mask("card 4111-1111-1111-1111 end")).contains("4111********1111");
        assertThat(PiiLogMasking.mask("card 4111 1111 1111 1111 end")).contains("4111********1111");
        assertThat(PiiLogMasking.mask("card 4111-1111-1111-1111")).doesNotContain("4111-1111");
    }

    @Test
    void groupedAmexMasked() {
        assertThat(PiiLogMasking.mask("amex 3782 822463 10005 end")).contains("3782********0005");
    }

    @Test
    void contiguousCardsIncludingAmex15AndExact16() {
        assertThat(PiiLogMasking.mask("n 378282246310005 n")).contains("3782********0005");
        // Exact-16 ambiguity -> card shape (loop-151 tradeoff), not NIK shape.
        assertThat(PiiLogMasking.mask("n 3201234567890001 n")).contains("3201********0001")
                .doesNotContain("320**********001");
    }

    @Test
    void groupedAndContiguousPhoneMasked() {
        assertThat(PiiLogMasking.mask("call 0812 3456 7890 now")).contains("081********890");
        assertThat(PiiLogMasking.mask("call 0812345678 now")).contains("081****678");
    }

    @Test
    void ssnMaskedDashedAndPlain() {
        assertThat(PiiLogMasking.mask("ssn 123-45-6789 end")).contains("123-**-****");
        assertThat(PiiLogMasking.mask("ssn 123456789 end")).contains("123-**-****");
    }

    @Test
    void overlongDigitRunFallsThroughToWholeRunPhoneMask() {
        assertThat(PiiLogMasking.mask("run 41111111111111111 end")).contains("411****111");
    }

    @Test
    void groupedPatternsDoNotStitchOntoMaskedTails() {
        String out = PiiLogMasking.mask("123-45-6789 0812-3456");
        assertThat(out).contains("123-**-****");
        assertThat(out).doesNotContain("123-45-6789");
    }

    @Test
    void secretsAndEmailMasked() {
        assertThat(PiiLogMasking.mask("creds {\"password\":\"secret123\"} end"))
                .contains("\"password\":\"****\"");
        assertThat(PiiLogMasking.mask("mail user@example.com end")).contains("u***@example.com");
    }

    @Test
    void nullAndEmptyPassthrough() {
        assertThat(PiiLogMasking.mask(null)).isNull();
        assertThat(PiiLogMasking.mask("")).isEmpty();
        assertThat(PiiLogMasking.mask("plain message")).isEqualTo("plain message");
    }
}
