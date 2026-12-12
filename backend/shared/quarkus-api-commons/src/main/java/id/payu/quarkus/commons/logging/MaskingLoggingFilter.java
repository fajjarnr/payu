package id.payu.quarkus.commons.logging;

import io.quarkus.logging.LoggingFilter;
import java.util.logging.Filter;
import java.util.logging.LogRecord;
import org.jboss.logmanager.ExtLogRecord;

/**
 * Quarkus console log filter masking PII before formatting (loop 169,
 * LOGGING-QUARKUS-ECS-MASK-001). Attached per handler via
 * {@code quarkus.log.console.filter=payu-pii-masking}; discovered from the
 * Jandex combined index — consumer services must declare
 * {@code quarkus.index-dependency} for {@code quarkus-api-commons} or this
 * filter is silently undiscovered (pinned per service).
 *
 * <p>Mutates the record in place and always returns {@code true} (filtering
 * is masking, never dropping): the formatted message is masked and then
 * frozen with {@code NO_FORMAT} (parameters cleared so downstream
 * formatters cannot resurrect raw values), MDC entries and NDC are masked,
 * and the throwable chain is sanitized — a throwable whose message changed
 * is rebuilt as a {@code RuntimeException} with masked messages and the
 * ORIGINAL stacktrace array, so the formatted stack trace keeps its frames
 * but its header line shows {@code java.lang.RuntimeException} (documented
 * delta; PII in exception messages — e.g. validation errors echoing
 * submitted values — is otherwise a live leak). Unchanged throwables keep
 * their original type.
 *
 * <p>Must be {@code final}: Quarkus discovery requires final filter classes.
 */
@LoggingFilter(name = "payu-pii-masking")
public final class MaskingLoggingFilter implements Filter {

    @Override
    public boolean isLoggable(LogRecord record) {
        try {
            mask(record);
        } catch (Exception ignored) {
            // Masking must never break logging itself.
        }
        return true;
    }

    private void mask(LogRecord record) {
        if (record instanceof ExtLogRecord ext) {
            String formatted = ext.getFormattedMessage();
            if (formatted != null) {
                ext.setMessage(PiiLogMasking.mask(formatted), ExtLogRecord.FormatStyle.NO_FORMAT);
                ext.setParameters(new Object[0]);
            }
            ext.getMdcCopy().forEach((key, value) -> ext.putMdc(key, PiiLogMasking.mask(value)));
            String ndc = ext.getNdc();
            if (ndc != null) {
                ext.setNdc(PiiLogMasking.mask(ndc));
            }
        } else {
            String message = record.getMessage();
            if (message != null) {
                record.setMessage(PiiLogMasking.mask(message));
            }
            Object[] parameters = record.getParameters();
            if (parameters != null) {
                for (int i = 0; i < parameters.length; i++) {
                    if (parameters[i] instanceof String s) {
                        parameters[i] = PiiLogMasking.mask(s);
                    }
                }
            }
        }
        Throwable thrown = record.getThrown();
        if (thrown != null) {
            record.setThrown(sanitize(thrown));
        }
    }

    private Throwable sanitize(Throwable throwable) {
        return sanitize(throwable, java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()), 0);
    }

    // Identity visited-set breaks cause CYCLES (A->B->A is constructible via
    // initCause; only direct self-causation is rejected) and the depth bound
    // stops pathological acyclic chains — masking must never break logging
    // (loop 169 audit). Beyond the bound/cycle the original throwable is
    // returned untouched.
    private Throwable sanitize(Throwable throwable, java.util.Set<Throwable> seen, int depth) {
        if (depth > 100 || !seen.add(throwable)) {
            return throwable;
        }
        Throwable cause = throwable.getCause();
        Throwable sanitizedCause = cause == null ? null : sanitize(cause, seen, depth + 1);
        String maskedMessage = PiiLogMasking.mask(throwable.getMessage());
        boolean messageChanged = !java.util.Objects.equals(maskedMessage, throwable.getMessage());
        if (!messageChanged && sanitizedCause == cause) {
            return throwable;
        }
        RuntimeException rebuilt = new RuntimeException(maskedMessage, sanitizedCause);
        rebuilt.setStackTrace(throwable.getStackTrace());
        return rebuilt;
    }
}
