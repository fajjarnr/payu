package id.payu.logging;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-21: Verify that {@code logback-payu-base.xml} wraps both console appenders
 * with {@code id.payu.security.masking.LogbackMaskingFilter} so PII is masked
 * before reaching LokiStack.
 *
 * <p>This test asserts wiring at the XML-resource level only (no classpath dep
 * on security-starter, avoiding transitive install cascade in unit tests).
 * The masking behavior of {@code LogbackMaskingFilter} itself is verified
 * inside the {@code security-starter} test suite.</p>
 */
class LogbackPiiMaskingIntegrationTest {

    private static final String MASKING_LAYOUT_FQN = "id.payu.security.masking.LogbackMaskingFilter";
    private static final String LAYOUT_WRAPPING_ENCODER_FQN =
        "ch.qos.logback.core.encoder.LayoutWrappingEncoder";
    private static final String JSON_MASKING_DECORATOR_FQN =
        "net.logstash.logback.mask.MaskingJsonGeneratorDecorator";

    private String loadLogbackBaseXml() throws Exception {
        try (InputStream in = getClass().getClassLoader()
                .getResourceAsStream("logback-payu-base.xml")) {
            assertThat(in)
                .as("logback-payu-base.xml must be on the classpath")
                .isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void jsonConsoleAppenderShouldReferenceLogbackMaskingFilter() throws Exception {
        String xml = loadLogbackBaseXml();
        assertThat(extractAppenderBlock(xml, "JSON_CONSOLE"))
            .as("JSON_CONSOLE appender block must exist in logback-payu-base.xml")
            .contains(JSON_MASKING_DECORATOR_FQN)
            .contains("<jsonGeneratorDecorator")
            .doesNotContain("<decorator")
            .contains("<valueMask>");
    }

    @Test
    void textConsoleAppenderShouldReferenceLogbackMaskingFilter() throws Exception {
        String xml = loadLogbackBaseXml();
        assertThat(extractAppenderBlock(xml, "TEXT_CONSOLE"))
            .as("TEXT_CONSOLE appender block must exist in logback-payu-base.xml")
            .contains(LAYOUT_WRAPPING_ENCODER_FQN)
            .contains(MASKING_LAYOUT_FQN);
    }

    @Test
    void appendersShouldBeScopedToProfilesThatReferenceThem() throws Exception {
        String xml = loadLogbackBaseXml();

        assertThat(extractProfileBlock(xml, "!staging &amp; !prod &amp; !container"))
            .contains("<appender name=\"TEXT_CONSOLE\"")
            .contains("<appender-ref ref=\"TEXT_CONSOLE\"/>")
            .doesNotContain("JSON_CONSOLE");

        assertThat(extractProfileBlock(xml, "staging | prod | container"))
            .contains("<appender name=\"JSON_CONSOLE\"")
            .contains("<appender name=\"ASYNC_JSON\"")
            .contains("<appender-ref ref=\"ASYNC_JSON\"/>")
            .doesNotContain("TEXT_CONSOLE");
    }

    @Test
    void jsonMaskingSpecMatchesTextConsoleOrderAndPaths() throws Exception {
        // Loop 167 source pins: paths incl. phone,ssn; the 8 valueMask regexes
        // present in TEXT_CONSOLE execution order (decorator executes masks
        // sequentially in declaration order); legacy NIK mask gone; lookbehind
        // '<' XML-escaped. Output behavior is pinned separately in
        // LogbackJsonMaskingOutputTest.
        String block = extractAppenderBlock(loadLogbackBaseXml(), "JSON_CONSOLE");

        assertThat(block).contains(
                "<paths>password,pin,nik,token,accessToken,refreshToken,apiKey,cardNumber,cvv,phone,ssn</paths>");
        assertThat(block).doesNotContain("(\\d{3})\\d{10}(\\d{3})");

        String[] expectedInOrder = {
                "(?:password|pin|token|api[_-]?key)",
                "([\\w.]+)",
                "\\d{7,8}",
                "\\d{4,}",
                "(\\d{3})-?(\\d{2})-?(\\d{4})",
                "(\\d{4})[ -]\\d{4}[ -]\\d{4}[ -](\\d{4})",
                "\\d{6}[ -]\\d(\\d{4})",
                "\\d{3})\\d[ -]\\d{4}[ -]\\d(\\d{3})"
        };
        int previous = -1;
        for (String regexFragment : expectedInOrder) {
            int idx = block.indexOf(regexFragment, previous + 1);
            assertThat(idx).as("valueMask fragment present in order: %s", regexFragment)
                    .isGreaterThan(previous);
            previous = idx;
        }
        assertThat(block.split("&lt;", -1)).hasSizeGreaterThanOrEqualTo(5);
    }

    /**
     * Pulls the substring between {@code <appender name="X" ...>} and its matching
     * {@code </appender>} close tag (logback appender blocks have no nested appenders).
     */
    private String extractAppenderBlock(String xml, String appenderName) {
        String openTag = "<appender name=\"" + appenderName + "\"";
        int start = xml.indexOf(openTag);
        assertThat(start)
            .as("Appender <%s> must exist in logback-payu-base.xml", appenderName)
            .isGreaterThan(-1);
        int end = xml.indexOf("</appender>", start);
        assertThat(end)
            .as("Appender <%s> must have closing tag", appenderName)
            .isGreaterThan(start);
        return xml.substring(start, end);
    }

    private String extractProfileBlock(String xml, String profileExpression) {
        String openTag = "<springProfile name=\"" + profileExpression + "\">";
        int start = xml.indexOf(openTag);
        assertThat(start)
            .as("Spring profile <%s> must exist", profileExpression)
            .isGreaterThan(-1);
        int end = xml.indexOf("</springProfile>", start);
        assertThat(end)
            .as("Spring profile <%s> must have closing tag", profileExpression)
            .isGreaterThan(start);
        return xml.substring(start, end);
    }
}
