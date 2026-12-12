package id.payu.quarkus.commons.money;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.math.BigDecimal;

public class MoneyDeserializer extends JsonDeserializer<Money> {

    @Override
    public Money deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        JsonNode node = p.getCodec().readTree(p);

        if (node.isTextual()) {
            return Money.of(node.asText(), Money.DEFAULT_CURRENCY_CODE);
        }

        if (node.isNumber()) {
            return Money.of(node.decimalValue());
        }

        if (node.isObject()) {
            if (!node.has("amount")) {
                throw new IllegalArgumentException("Money object must contain 'amount' field");
            }
            // QUARKUS-MONEY-STRING-AMOUNT-001: TextNode.decimalValue() silently
            // yields ZERO — parse textual amounts explicitly (parity with the
            // Spring twin MoneyDeserializer). NumberFormatException is an IAE.
            JsonNode amountNode = node.get("amount");
            BigDecimal amount;
            if (amountNode.isNumber()) {
                amount = amountNode.decimalValue();
            } else if (amountNode.isTextual()) {
                amount = new BigDecimal(amountNode.asText());
            } else {
                throw new IllegalArgumentException(
                        "Money 'amount' must be a number or numeric string, got: " + amountNode.getNodeType());
            }
            String currency = node.has("currency")
                    ? node.get("currency").asText()
                    : Money.DEFAULT_CURRENCY_CODE;

            return Money.of(amount, currency);
        }

        throw new IllegalArgumentException("Cannot deserialize Money from: " + node.getNodeType());
    }
}
