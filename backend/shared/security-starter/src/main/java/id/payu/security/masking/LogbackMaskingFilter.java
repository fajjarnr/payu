package id.payu.security.masking;

import ch.qos.logback.classic.PatternLayout;
import ch.qos.logback.classic.spi.ILoggingEvent;

import java.util.regex.Pattern;

/**
 * Logback PatternLayout that masks sensitive data (PII) in log output.
 * <p>
 * BUG-SHARED-001 FIX: Previously this was a {@code Filter<ILoggingEvent>} which cannot modify
 * log messages — the masking result was computed but discarded (complete no-op).
 * Converted to {@link PatternLayout} which owns the formatted output and can apply
 * regex replacements before the appender writes to its destination.
 * <p>
 * Usage in logback.xml:
 * <pre>{@code
 * <appender name="STDOUT" class="ch.qos.logback.core.ConsoleAppender">
 *   <encoder class="ch.qos.logback.core.encoder.LayoutWrappingEncoder">
 *     <layout class="id.payu.security.masking.LogbackMaskingFilter">
 *       <pattern>%d{ISO8601} %-5level [%thread] %logger{36} - %msg%n</pattern>
 *     </layout>
 *   </encoder>
 * </appender>
 * }</pre>
 *
 * @author PayU Digital Banking Platform
 * @since 1.0.0
 */
public class LogbackMaskingFilter extends PatternLayout {

    public LogbackMaskingFilter() {
        setPattern("%msg%n");
    }

    // Patterns for sensitive data. Order matters (LOGGING-MASK-ORDER-001,
    // loop 151): card patterns run BEFORE phone so contiguous 15/16-digit
    // runs classify as cards; NIK_PATTERN deleted (unreachable behind the
    // bounded card pattern, and unbounded it would re-slice overlong runs).
    // Grouped patterns require a mandatory separator so unrelated digit
    // groups in prose cannot stitch into a composite card match.
    private static final Pattern EMAIL_PATTERN = Pattern.compile("(\\w{1})[\\w.]+@([\\w.]+)");
    // Grouped patterns carry a (?<![*]) start guard: after contiguous masking
    // runs, the kept tail group of an already-masked value directly follows
    // the '*' run — without the guard a grouped pattern re-stitches onto it
    // (auditor regression, loop 151). SSN masking runs BEFORE grouped
    // patterns for the same reason (see maskSensitiveData order).
    private static final Pattern CARD_GROUPED_PATTERN = Pattern.compile("(?<![*])(\\d{4})[ -]\\d{4}[ -]\\d{4}[ -](\\d{4})");
    private static final Pattern CARD_AMEX_GROUPED_PATTERN = Pattern.compile("(?<![*])(\\d{4})[ -]\\d{6}[ -]\\d(\\d{4})");
    // Bounded: exactly 15-16 digits not part of a longer run. Overlong runs
    // fall through to whole-run PHONE masking instead of slice-and-leak.
    private static final Pattern CARD_PATTERN = Pattern.compile("(?<!\\d)(\\d{4})\\d{7,8}(\\d{4})(?!\\d)");
    private static final Pattern PHONE_GROUPED_PATTERN = Pattern.compile("(?<![*])(\\d{3})\\d[ -]\\d{4}[ -]\\d(\\d{3})");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(\\d{3})\\d{4,}(\\d{3})");
    private static final Pattern SSN_PATTERN = Pattern.compile("(\\d{3})-?(\\d{2})-?(\\d{4})");
    private static final Pattern PASSWORD_PATTERN = Pattern.compile("(\"password\"\\s*:\\s*\")([^\"]+)(\")", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOKEN_PATTERN = Pattern.compile("(\"token\"\\s*:\\s*\")([^\"]{20,})(\")", Pattern.CASE_INSENSITIVE);
    private static final Pattern API_KEY_PATTERN = Pattern.compile("(\"api[_-]?key\"\\s*:\\s*\")([^\"]{20,})(\")", Pattern.CASE_INSENSITIVE);

    /**
     * Formats the logging event using the parent PatternLayout, then applies PII masking
     * to the resulting string before it reaches the appender.
     */
    @Override
    public String doLayout(ILoggingEvent event) {
        String formatted = super.doLayout(event);
        return maskSensitiveData(formatted);
    }

    /**
     * Mask sensitive data in a string.
     * <p>
     * Replaces PII patterns (NIK, emails, phone numbers, card numbers, SSN,
     * passwords, tokens, API keys) with partially masked equivalents.
     *
     * @param input the raw string potentially containing PII
     * @return the masked string with sensitive data redacted
     */
    public String maskSensitiveData(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }

        String result = input;

        // Mask passwords (full redaction)
        result = PASSWORD_PATTERN.matcher(result).replaceAll("$1****$3");

        // Mask tokens (full redaction)
        result = TOKEN_PATTERN.matcher(result).replaceAll("$1****$3");

        // Mask API keys (full redaction)
        result = API_KEY_PATTERN.matcher(result).replaceAll("$1****$3");

        // Mask emails (keep first char + domain)
        result = EMAIL_PATTERN.matcher(result).replaceAll("$1***@$2");

        // Contiguous card first (keep first 4 + last 4).
        // NOTE: exact 16-digit runs classify as cards even when they are NIKs
        // (accepted tradeoff, reviewer-decided: birthdate block stays masked;
        // BIN-gating rejected as fragile complexity without a leak it closes).
        result = CARD_PATTERN.matcher(result).replaceAll("$1********$2");

        // Mask contiguous phone numbers (keep first 3 + last 3)
        result = PHONE_PATTERN.matcher(result).replaceAll("$1****$2");

        // Mask SSN BEFORE grouped patterns: a grouped pattern starting at an
        // SSN tail group would destroy the contiguity SSN matching needs
        // (loop-151 auditor regression: "123-45-6789 0812-3456").
        result = SSN_PATTERN.matcher(result).replaceAll("$1-**-****");

        // Grouped card/phone last (mandatory separators + (?<![*]) guard so
        // they cannot stitch onto already-masked tails).
        result = CARD_GROUPED_PATTERN.matcher(result).replaceAll("$1********$2");
        result = CARD_AMEX_GROUPED_PATTERN.matcher(result).replaceAll("$1********$2");
        result = PHONE_GROUPED_PATTERN.matcher(result).replaceAll("$1********$2");

        return result;
    }
}
