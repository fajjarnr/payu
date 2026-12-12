package id.payu.quarkus.commons.logging;

import java.util.regex.Pattern;

/**
 * Pure-Java copy of the loop-151/167 masking specification — patterns and
 * execution order verbatim from security-starter's
 * {@code LogbackMaskingFilter.maskSensitiveData} (the TEXT_CONSOLE spec).
 * It cannot be shared by dependency: security-starter pulls Spring
 * Boot/logback into Quarkus services. Drift risk is mitigated by mirrored
 * pins in both stacks (LogbackMaskingFilterTest there,
 * PiiLogMaskingTest here); a shared masking-core module is a legitimate
 * future consolidation, explicitly not this loop.
 *
 * <p>Order matters: secrets first; bounded card before contiguous phone
 * (exact-16 runs classify as cards — accepted loop-151 tradeoff, NIK
 * pattern deliberately absent); SSN before grouped patterns;
 * grouped patterns carry {@code (?<![*])} guards so they cannot stitch
 * onto already-masked tails.
 */
public final class PiiLogMasking {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("(\\w{1})[\\w.]+@([\\w.]+)");
    private static final Pattern CARD_GROUPED_PATTERN = Pattern.compile("(?<![*])(\\d{4})[ -]\\d{4}[ -]\\d{4}[ -](\\d{4})");
    private static final Pattern CARD_AMEX_GROUPED_PATTERN = Pattern.compile("(?<![*])(\\d{4})[ -]\\d{6}[ -]\\d(\\d{4})");
    private static final Pattern CARD_PATTERN = Pattern.compile("(?<!\\d)(\\d{4})\\d{7,8}(\\d{4})(?!\\d)");
    private static final Pattern PHONE_GROUPED_PATTERN = Pattern.compile("(?<![*])(\\d{3})\\d[ -]\\d{4}[ -]\\d(\\d{3})");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(\\d{3})\\d{4,}(\\d{3})");
    private static final Pattern SSN_PATTERN = Pattern.compile("(\\d{3})-?(\\d{2})-?(\\d{4})");
    private static final Pattern PASSWORD_PATTERN = Pattern.compile("(\"password\"\\s*:\\s*\")([^\"]+)(\")", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOKEN_PATTERN = Pattern.compile("(\"token\"\\s*:\\s*\")([^\"]{20,})(\")", Pattern.CASE_INSENSITIVE);
    private static final Pattern API_KEY_PATTERN = Pattern.compile("(\"api[_-]?key\"\\s*:\\s*\")([^\"]{20,})(\")", Pattern.CASE_INSENSITIVE);

    private PiiLogMasking() {
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String result = input;
        result = PASSWORD_PATTERN.matcher(result).replaceAll("$1****$3");
        result = TOKEN_PATTERN.matcher(result).replaceAll("$1****$3");
        result = API_KEY_PATTERN.matcher(result).replaceAll("$1****$3");
        result = EMAIL_PATTERN.matcher(result).replaceAll("$1***@$2");
        result = CARD_PATTERN.matcher(result).replaceAll("$1********$2");
        result = PHONE_PATTERN.matcher(result).replaceAll("$1****$2");
        result = SSN_PATTERN.matcher(result).replaceAll("$1-**-****");
        result = CARD_GROUPED_PATTERN.matcher(result).replaceAll("$1********$2");
        result = CARD_AMEX_GROUPED_PATTERN.matcher(result).replaceAll("$1********$2");
        result = PHONE_GROUPED_PATTERN.matcher(result).replaceAll("$1********$2");
        return result;
    }
}
