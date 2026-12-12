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
 * Logstash's MaskingJsonGeneratorDecorator instead. Fixed (loop 151,
 * LOGGING-MASK-ORDER-001): order is password -> token -> api-key -> email ->
 * card (grouped/contiguous, bounded) -> grouped phone -> phone -> SSN.
 * NIK_PATTERN deleted (unreachable behind bounded CARD; card mask wins for
 * exact 16-digit runs — accepted tradeoff, birthdate block stays masked).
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
        @DisplayName("19-digit token is whole-run phone masked (bounded card refuses overlong runs)")
        void token19DigitsShreddedByPhone() {
            assertThat(filter.maskSensitiveData("{\"token\":\"1234567890123456789\"}"))
                    .isEqualTo("{\"token\":\"123****789\"}");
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
        @DisplayName("16-digit run is card-masked keeping first 4 and last 4 (NIK pattern deleted)")
        void nikMasked() {
            assertThat(filter.maskSensitiveData("3201234567890001")).isEqualTo("3201********0001");
        }

        @Test
        @DisplayName("phone keeps first 3 and last 3")
        void phoneMasked() {
            assertThat(filter.maskSensitiveData("0812345678")).isEqualTo("081****678");
        }

        @Test
        @DisplayName("card-shaped 16-digit input is card-masked keeping first 4 and last 4")
        void cardShapedMaskedAsNik() {
            assertThat(filter.maskSensitiveData("4111111111111111")).isEqualTo("4111********1111");
        }

        @Test
        @DisplayName("15-digit Amex-shaped input is card-masked")
        void amexShapedMaskedAsPhone() {
            assertThat(filter.maskSensitiveData("378282246310005")).isEqualTo("3782********0005");
        }

        @Test
        @DisplayName("dashed card is masked (grouped pattern)")
        void dashedCardLeaks() {
            assertThat(filter.maskSensitiveData("4111-1111-1111-1111")).isEqualTo("4111********1111");
        }

        @Test
        @DisplayName("spaced card is masked (grouped pattern)")
        void spacedCardLeaks() {
            assertThat(filter.maskSensitiveData("4111 1111 1111 1111")).isEqualTo("4111********1111");
        }

        @Test
        @DisplayName("grouped Amex is masked")
        void groupedAmexMasked() {
            assertThat(filter.maskSensitiveData("3782 822463 10005")).isEqualTo("3782********0005");
        }

        @Test
        @DisplayName("dashed and spaced phone grouping is masked keeping first 3 and last 3")
        void groupedPhoneMasked() {
            assertThat(filter.maskSensitiveData("0812-3456-7890")).isEqualTo("081********890");
            assertThat(filter.maskSensitiveData("0812 3456 7890")).isEqualTo("081********890");
        }

        @Test
        @DisplayName("17-digit run gets whole-run phone mask (bounded card refuses)")
        void seventeenDigitRunWholeRunPhoneMasked() {
            assertThat(filter.maskSensitiveData("12345678901234567")).isEqualTo("123****567");
        }

        @Test
        @DisplayName("SSN survives adjacent grouped phone fragment (auditor stitch regression)")
        void ssnNotStitchedByFollowingGroupedFragment() {
            // Grouped patterns run after SSN: the SSN tail must not be
            // consumed as a grouped-card/phone prefix.
            assertThat(filter.maskSensitiveData("123-45-6789 0812-3456"))
                    .isEqualTo("123-**-**** 0812-3456");
        }

        @Test
        @DisplayName("spaced card followed by spaced phone both fully masked (no re-stitch)")
        void spacedCardThenSpacedPhoneBothMasked() {
            assertThat(filter.maskSensitiveData("4111 1111 1111 1111 0812 3456 7890"))
                    .isEqualTo("4111********1111 081********890");
        }

        @Test
        @DisplayName("SSN dashed and plain both collapse to masked form")
        void ssnMasked() {
            assertThat(filter.maskSensitiveData("123-45-6789")).isEqualTo("123-**-****");
            assertThat(filter.maskSensitiveData("123456789")).isEqualTo("123-**-****");
        }

        @Test
        @DisplayName("20-digit run gets whole-run phone mask (no trailing slice leak)")
        void twentyDigitRunTrailingExposed() {
            assertThat(filter.maskSensitiveData("12345678901234567890")).isEqualTo("123****890");
        }

        @Test
        @DisplayName("multiple PII values in one string are all masked")
        void combinedStringMasked() {
            assertThat(filter.maskSensitiveData("user@example.com 3201234567890001 0812345678"))
                    .isEqualTo("u***@example.com 3201********0001 081****678");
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
