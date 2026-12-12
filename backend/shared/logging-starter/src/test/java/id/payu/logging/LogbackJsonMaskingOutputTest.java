package id.payu.logging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import net.logstash.logback.mask.MaskingJsonGeneratorDecorator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Loop 167 output-level pins: the REAL {@link MaskingJsonGeneratorDecorator}
 * is configured from the patterns parsed out of {@code logback-payu-base.xml}
 * (document order) and must mask rendered JSON identically to the
 * TEXT_CONSOLE spec (LogbackMaskingFilter, loop 151) — grouped/Amex/contiguous
 * cards, grouped/contiguous phone, SSN, plus structured phone/ssn fields
 * (string AND numeric values: paths are numeric values' only protection).
 */
class LogbackJsonMaskingOutputTest {

    private static final List<String[]> VALUE_MASKS = new ArrayList<>();
    private static final List<String> PATHS = new ArrayList<>();

    @BeforeAll
    static void parseBaseXml() throws Exception {
        Document doc;
        try (InputStream in = LogbackJsonMaskingOutputTest.class.getClassLoader()
                .getResourceAsStream("logback-payu-base.xml")) {
            assertThat(in).as("logback-payu-base.xml on classpath").isNotNull();
            doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
        }
        Element decorator = (Element) doc.getElementsByTagName("jsonGeneratorDecorator").item(0);
        assertThat(decorator).isNotNull();
        PATHS.addAll(List.of(decorator.getElementsByTagName("paths").item(0).getTextContent().split(",")));
        NodeList masks = decorator.getElementsByTagName("valueMask");
        for (int i = 0; i < masks.getLength(); i++) {
            Element vm = (Element) masks.item(i);
            VALUE_MASKS.add(new String[]{
                    vm.getElementsByTagName("value").item(0).getTextContent(),
                    vm.getElementsByTagName("mask").item(0).getTextContent()});
        }
        assertThat(VALUE_MASKS).hasSize(8);
    }

    private JsonNode render(Map<String, Object> fields) throws Exception {
        var decorator = new MaskingJsonGeneratorDecorator();
        decorator.setDefaultMask("****");
        PATHS.forEach(decorator::addPath);
        VALUE_MASKS.forEach(pair -> decorator.addValueMask(
                new MaskingJsonGeneratorDecorator.ValueMask(pair[0], pair[1])));
        decorator.start();

        var writer = new StringWriter();
        var gen = new ObjectMapper().getFactory().createGenerator(writer);
        var masked = decorator.decorate(gen);
        masked.writeStartObject();
        for (var e : fields.entrySet()) {
            masked.writeFieldName(e.getKey());
            if (e.getValue() instanceof Number n) {
                masked.writeNumber(n.toString());
            } else {
                masked.writeString(String.valueOf(e.getValue()));
            }
        }
        masked.writeEndObject();
        masked.flush();
        return new ObjectMapper().readTree(writer.toString());
    }

    private String maskedMessage(String input) throws Exception {
        return render(Map.of("message", input)).get("message").asText();
    }

    @Test
    void groupedAndSpacedCardsMasked() throws Exception {
        assertThat(maskedMessage("card 4111-1111-1111-1111 end")).contains("4111********1111");
        assertThat(maskedMessage("card 4111 1111 1111 1111 end")).contains("4111********1111");
        assertThat(maskedMessage("card 4111-1111-1111-1111")).doesNotContain("4111-1111");
    }

    @Test
    void groupedAmexMasked() throws Exception {
        assertThat(maskedMessage("amex 3782 822463 10005 end")).contains("3782********0005");
    }

    @Test
    void contiguousCardsMaskedIncludingAmex15AndExact16() throws Exception {
        assertThat(maskedMessage("n 378282246310005 n")).contains("3782********0005");
        // Exact-16 ambiguity resolves to CARD shape (loop-151 tradeoff),
        // NOT the old NIK keep-shape 320**********001.
        assertThat(maskedMessage("n 3201234567890001 n")).contains("3201********0001")
                .doesNotContain("320**********001");
    }

    @Test
    void groupedAndContiguousPhoneMasked() throws Exception {
        assertThat(maskedMessage("call 0812 3456 7890 now")).contains("081********890");
        assertThat(maskedMessage("call 0812345678 now")).contains("081****678");
    }

    @Test
    void ssnMaskedDashedAndPlain() throws Exception {
        assertThat(maskedMessage("ssn 123-45-6789 end")).contains("123-**-****");
        assertThat(maskedMessage("ssn 123456789 end")).contains("123-**-****");
    }

    @Test
    void overlongDigitRunFallsThroughToWholeRunPhoneMask() throws Exception {
        // 17 digits: bounded card cannot match inside a longer run, the
        // whole run masks via contiguous phone (no slice-and-leak).
        assertThat(maskedMessage("run 41111111111111111 end")).contains("411****111");
    }

    @Test
    void groupedPatternsDoNotStitchOntoMaskedTails() throws Exception {
        String out = maskedMessage("123-45-6789 0812-3456");
        assertThat(out).contains("123-**-****");
        assertThat(out).doesNotContain("123-45-6789");
    }

    @Test
    void structuredPhoneAndSsnFieldsMaskedStringAndNumeric() throws Exception {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("phone", "081234567890");
        fields.put("ssn", "123-45-6789");
        fields.put("message", "ok");
        JsonNode out = render(fields);
        assertThat(out.get("phone").asText()).isEqualTo("****");
        assertThat(out.get("ssn").asText()).isEqualTo("****");

        JsonNode numeric = render(Map.of("phone", 81234567890L));
        assertThat(numeric.get("phone").asText()).isEqualTo("****");
    }

    @Test
    void secretsAndEmailMaskedInFreeText() throws Exception {
        assertThat(maskedMessage("creds {\"password\":\"secret123\"} end"))
                .contains("\"password\":\"****\"");
        assertThat(maskedMessage("mail user@example.com end")).contains("u***@example.com");
    }
}
