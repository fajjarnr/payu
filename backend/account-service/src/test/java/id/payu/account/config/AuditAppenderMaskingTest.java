package id.payu.account.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Loop 168 source-composition pin (mirrors LogbackPiiMaskingIntegrationTest
 * style): the prod AUDIT RollingFileAppender must wrap its layout in
 * {@code LogbackMaskingFilter} exactly like TEXT_CONSOLE — a raw
 * PatternLayoutEncoder previously wrote security-logger messages containing
 * PII unmasked to /var/log/payu/audit.log. Masking BEHAVIOR itself is pinned
 * in security-starter's LogbackMaskingFilterTest.
 */
class AuditAppenderMaskingTest {

    @Test
    void auditAppenderUsesMaskingLayout() throws Exception {
        String xml;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("logback-spring.xml")) {
            assertThat(in).as("logback-spring.xml must be on the classpath").isNotNull();
            xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        String block = extractAppenderBlock(xml, "AUDIT");

        assertThat(block)
                .contains("ch.qos.logback.core.encoder.LayoutWrappingEncoder")
                .contains("id.payu.security.masking.LogbackMaskingFilter")
                .contains("%d{yyyy-MM-dd HH:mm:ss.SSS} | %-5level | %logger{36} | %msg%n")
                .doesNotContain("PatternLayoutEncoder");
    }

    private String extractAppenderBlock(String xml, String appenderName) {
        String openTag = "<appender name=\"" + appenderName + "\"";
        int start = xml.indexOf(openTag);
        assertThat(start)
                .as("Appender <%s> must exist in logback-spring.xml", appenderName)
                .isGreaterThan(-1);
        int end = xml.indexOf("</appender>", start);
        assertThat(end)
                .as("Appender <%s> must have closing tag", appenderName)
                .isGreaterThan(start);
        return xml.substring(start, end);
    }
}
