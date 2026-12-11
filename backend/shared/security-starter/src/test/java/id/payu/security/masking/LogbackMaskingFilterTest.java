package id.payu.security.masking;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link LogbackMaskingFilter#maskSensitiveData} (loop 71).
 *
 * <p>Activation honesty: this PatternLayout is NOT a bean — Logback
 * instantiates it by reflection from logback-payu-base.xml in the dev/local
 * TEXT_CONSOLE profile only; staging/prod/container JSON masking uses
 * Logstash's MaskingJsonGeneratorDecorator instead. Pattern ORDER is part
 * of the pinned behavior: password -> token -> api-key -> email -> NIK ->
 * phone -> card -> SSN. CARD_PATTERN is unreachable for contiguous digit
 * runs (NIK/phone consume them first) and dashed/spaced card/phone formats
 * pass through unmasked — pinned as-is, ticket LOGGING-MASK-ORDER-001.
 * Expected outputs derived from the regex order and run-verified.
 */
@DisplayName("LogbackMaskingFilter")
class LogbackMaskingFilterTest {

    private final LogbackMaskingFilter filter = new LogbackMaskingFilter();

    @Nested
    @DisplayName("passthrough and JSON secrets")
    class JsonSecretsTests {

        @Test
        @DisplayName("null and empty pass through unchanged")
        void nullAndEmptyPassThrough() {
            assertThat(filter.maskSensitiveData(null)).isNull();
            assertThat(filter.maskSensitiveData("")).isEmpty();
        }

        @Test
        @DisplayName("password values are fully redacted at any length")
        void passwordRedacted() {
            assertThat(filter.maskSensitiveData("{\"password\":\"abc\"}"))
                    .isEqualTo("{\"password\":\"****\"}");
        }

        @Test
        @DisplayName("password key matching is case-insensitive")
        void passwordCaseInsensitive() {
            assertThat(filter.maskSensitiveData("{\"PASSWORD\":\"Abc123!\"}"))
                    .isEqualTo("{\"PASSWORD\":\"****\"}");
        }

        @Test
        @DisplayName("token values of 20+ chars are fully redacted")
        void token20Redacted() {
            assertThat(filter.maskSensitiveData("{\"token\":\"abcdefghij1234567890\"}"))
                    .isEqualTo("{\"token\":\"****\"}");
        }

        @Test
        @DisplayName("19-char letters-only token is untouched")
        void token19LettersUntouched() {
            assertThat(filter.maskSensitiveData("{\"token\":\"abcdefghijklmnopqrs\"}"))
                    .isEqualTo("{\"token\":\"abcdefghijklmnopqrs\"}");
        }

        @Test
        @DisplayName("19-digit token is shredded by downstream NIK masking (ordering pin)")
        void token19DigitsShreddedByNik() {
            assertThat(filter.maskSensitiveData("{\"token\":\"1234567890123456789\"}"))
                    .isEqualTo("{\"token\":\"123**********456789\"}");
        }

        @Test
        @DisplayName("api key variants redact at 20+ chars")
        void apiKeyVariantsRedacted() {
            assertThat(filter.maskSensitiveData("{\"api_key\":\"abcdefghij1234567890\"}"))
                    .isEqualTo("{\"api_key\":\"****\"}");
            assertThat(filter.maskSensitiveData("{\"api-key\":\"abcdefghij1234567890\"}"))
                    .isEqualTo("{\"api-key\":\"****\"}");
            assertThat(filter.maskSensitiveData("{\"apikey\":\"abcdefghij1234567890\"}"))
                    .isEqualTo("{\"apikey\":\"****\"}");
        }

        @Test
        @DisplayName("short api key without digits is untouched")
        void shortApiKeyUntouched() {
            assertThat(filter.maskSensitiveData("{\"API_KEY\":\"short\"}"))
                    .isEqualTo("{\"API_KEY\":\"short\"}");
        }
    }

    @Nested
    @DisplayName("emails and digit identifiers")
    class EmailAndDigitsTests {

        @Test
        @DisplayName("email keeps first char and domain")
        void emailMasked() {
            assertThat(filter.maskSensitiveData("user@example.com")).isEqualTo("u***@example.com");
            assertThat(filter.maskSensitiveData("john.doe@example.com")).isEqualTo("j***@example.com");
        }

        @Test
        @DisplayName("single-char local part email is untouched (pattern needs 2+ chars)")
        void singleCharEmailUntouched() {
            assertThat(filter.maskSensitiveData("a@example.com")).isEqualTo("a@example.com");
        }

        @Test
        @DisplayName("16-digit NIK keeps first 3 and last 3")
        void nikMasked() {
            assertThat(filter.maskSensitiveData("3201234567890001")).isEqualTo("320**********001");
        }

        @Test
        @DisplayName("phone keeps first 3 and last 3")
        void phoneMasked() {
            assertThat(filter.maskSensitiveData("0812345678")).isEqualTo("081****678");
        }

        @Test
        @DisplayName("card-shaped 16-digit input is NIK-masked (CARD pattern unreachable, ordering pin)")
        void cardShapedMaskedAsNik() {
            assertThat(filter.maskSensitiveData("4111111111111111")).isEqualTo("411**********111");
        }

        @Test
        @DisplayName("15-digit Amex-shaped input is phone-masked (ordering pin)")
        void amexShapedMaskedAsPhone() {
            assertThat(filter.maskSensitiveData("378282246310005")).isEqualTo("378****005");
        }

        @Test
        @DisplayName("dashed card passes through UNMASKED (leak pin, LOGGING-MASK-ORDER-001)")
        void dashedCardLeaks() {
            assertThat(filter.maskSensitiveData("4111-1111-1111-1111")).isEqualTo("4111-1111-1111-1111");
        }

        @Test
        @DisplayName("spaced card passes through UNMASKED (leak pin, LOGGING-MASK-ORDER-001)")
        void spacedCardLeaks() {
            assertThat(filter.maskSensitiveData("4111 1111 1111 1111")).isEqualTo("4111 1111 1111 1111");
        }

        @Test
        @DisplayName("SSN dashed and plain both collapse to masked form")
        void ssnMasked() {
            assertThat(filter.maskSensitiveData("123-45-6789")).isEqualTo("123-**-****");
            assertThat(filter.maskSensitiveData("123456789")).isEqualTo("123-**-****");
        }

        @Test
        @DisplayName("20-digit run exposes trailing digits after NIK mask (ordering pin)")
        void twentyDigitRunTrailingExposed() {
            assertThat(filter.maskSensitiveData("12345678901234567890")).isEqualTo("123**********4567890");
        }

        @Test
        @DisplayName("multiple PII values in one string are all masked")
        void combinedStringMasked() {
            assertThat(filter.maskSensitiveData("user@example.com 3201234567890001 0812345678"))
                    .isEqualTo("u***@example.com 320**********001 081****678");
        }
    }

    @Nested
    @DisplayName("doLayout integration")
    class DoLayoutTests {

        @Test
        @DisplayName("started layout formats then masks the event message")
        void doLayoutMasksFormattedMessage() {
            LoggerContext ctx = new LoggerContext();
            LogbackMaskingFilter layout = new LogbackMaskingFilter();
            layout.setContext(ctx);
            layout.start();
            LoggingEvent event = new LoggingEvent("test", ctx.getLogger("test"),
                    Level.INFO, "{\"password\":\"abc\"}", null, null);

            assertThat(layout.doLayout(event)).isEqualTo("{\"password\":\"****\"}\n");
        }
    }
}
