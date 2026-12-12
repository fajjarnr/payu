package id.payu.quarkus.commons.money;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Characterization of the Quarkus {@link MoneySerializer} /
 * {@link MoneyDeserializer} Jackson pair (loop 81) through a plain
 * ObjectMapper (Money carries the @JsonSerialize/@JsonDeserialize
 * annotations). Assertions are per-field fragments — JSON field order
 * is incidental — except the amount fragment, which must stay an
 * unquoted number (writeNumberField).
 *
 * <p>Pinned quirk: IDR formatted always appends the scale-4 fraction
 * (",0000") because the "00" shortcut is unreachable at scale 4.
 * <p>Fixed (loop 142): QUARKUS-MONEY-STRING-AMOUNT-001 — a quoted object
 * amount now parses to its real value instead of silently deserializing
 * to ZERO via TextNode.decimalValue(); QUARKUS-MONEY-IDR-NEGATIVE-001 —
 * negative IDR amounts whose digit count is a multiple of 3 no longer
 * format with a stray dot before the sign.
 */
class MoneyJacksonTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void serializesIdrWithGroupingAndScale4Fraction() throws Exception {
        String json = mapper.writeValueAsString(Money.of(new BigDecimal("1500000"), "IDR"));

        assertThat(json).contains("\"currency\":\"IDR\"");
        assertThat(json).contains("\"amount\":1500000.0000");
        assertThat(json).contains("\"formatted\":\"Rp 1.500.000,0000\"");
    }

    @Test
    void serializesNonIdrWithPlainFormatted() throws Exception {
        String json = mapper.writeValueAsString(Money.of(new BigDecimal("99.99"), "USD"));

        assertThat(json).contains("\"currency\":\"USD\"");
        assertThat(json).contains("\"amount\":99.9900");
        assertThat(json).contains("\"formatted\":\"USD 99.9900\"");
    }

    @Test
    void serializesNegativeIdrWithNonMultipleOfThreeDigits() throws Exception {
        String json = mapper.writeValueAsString(Money.of(new BigDecimal("-1500000"), "IDR"));

        assertThat(json).contains("\"formatted\":\"Rp -1.500.000,0000\"");
    }

    @Test
    void deserializesTextualWithDefaultCurrency() throws Exception {
        Money money = mapper.readValue("\"123.45\"", Money.class);

        assertThat(money.getAmount()).isEqualByComparingTo(new BigDecimal("123.4500"));
        assertThat(money.getCurrencyCode()).isEqualTo(Money.DEFAULT_CURRENCY_CODE);
    }

    @Test
    void deserializesNumberAndObjectShapes() throws Exception {
        assertThat(mapper.readValue("42.5", Money.class).getAmount())
                .isEqualByComparingTo(new BigDecimal("42.5000"));

        Money usd = mapper.readValue("{\"amount\":10,\"currency\":\"USD\"}", Money.class);
        assertThat(usd.getAmount()).isEqualByComparingTo(new BigDecimal("10.0000"));
        assertThat(usd.getCurrencyCode()).isEqualTo("USD");
        Money defaulted = mapper.readValue("{\"amount\":10}", Money.class);
        assertThat(defaulted.getCurrencyCode()).isEqualTo(Money.DEFAULT_CURRENCY_CODE);
    }

    @Test
    void stringAmountParsesToActualValue() throws Exception {
        // QUARKUS-MONEY-STRING-AMOUNT-001 fixed: quoted amount parses for real
        // (parity with Spring twin), never silently ZERO.
        Money money = mapper.readValue(
                "{\"amount\":\"7.5\",\"currency\":\"EUR\"}", Money.class);
        assertThat(money.getAmount()).isEqualByComparingTo(new BigDecimal("7.5000"));
        assertThat(money.getCurrencyCode()).isEqualTo("EUR");

        assertThatThrownBy(() -> mapper.readValue(
                "{\"amount\":\"not-a-number\",\"currency\":\"EUR\"}", Money.class))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void serializesNegativeIdrWithMultipleOfThreeDigits() throws Exception {
        // QUARKUS-MONEY-IDR-NEGATIVE-001 fixed: sign separated from digits
        // before grouping, so no stray dot precedes the minus.
        assertThat(mapper.writeValueAsString(Money.of(new BigDecimal("-100"), "IDR")))
                .contains("\"formatted\":\"Rp -100,0000\"");
        assertThat(mapper.writeValueAsString(Money.of(new BigDecimal("-500000"), "IDR")))
                .contains("\"formatted\":\"Rp -500.000,0000\"");
    }
    @Test
    void deserializesMissingAmountAndBooleanAsIllegalArgument() {
        assertThatThrownBy(() -> mapper.readValue("{\"currency\":\"USD\"}", Money.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> mapper.readValue("true", Money.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> mapper.readValue("\"not-a-number\"", Money.class))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void roundtripPreservesAmountAndCurrencyIgnoringFormatted() throws Exception {
        Money original = Money.of(new BigDecimal("1234.5"), "IDR");

        Money restored = mapper.readValue(mapper.writeValueAsString(original), Money.class);

        assertThat(restored.getAmount()).isEqualByComparingTo(original.getAmount());
        assertThat(restored.getCurrencyCode()).isEqualTo(original.getCurrencyCode());
    }
}
