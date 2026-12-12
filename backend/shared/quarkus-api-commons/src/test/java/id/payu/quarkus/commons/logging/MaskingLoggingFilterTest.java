package id.payu.quarkus.commons.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.Test;

/**
 * Filter-level pins (loop 169): formatted message, MDC, NDC and throwable
 * chains are masked in place; parameters are cleared after freezing the
 * message with NO_FORMAT; unchanged throwables keep their original type,
 * changed ones are rebuilt as RuntimeException with masked messages and
 * the original stacktrace array.
 */
class MaskingLoggingFilterTest {

    private final MaskingLoggingFilter filter = new MaskingLoggingFilter();

    @Test
    void masksFormattedMessageMdcAndNdcAndClearsParameters() {
        var record = new ExtLogRecord(Level.INFO, "pay card %s to user %s",
                ExtLogRecord.FormatStyle.PRINTF, "id.payu.test.Logger");
        record.setParameters(new Object[] {"4111-1111-1111-1111", "0812345678"});
        record.putMdc("phone", "0812 3456 7890");
        record.setNdc("ssn 123-45-6789");

        assertThat(filter.isLoggable(record)).isTrue();

        assertThat(record.getFormattedMessage())
                .contains("4111********1111")
                .contains("081****678")
                .doesNotContain("4111-1111-1111-1111");
        assertThat(record.getParameters()).isEmpty();
        assertThat(record.getMdc("phone")).isEqualTo("081********890");
        assertThat(record.getNdc()).contains("123-**-****");
    }

    @Test
    void sanitizesThrowableChainPreservingFrames() {
        var cause = new IllegalStateException("bad card 4111-1111-1111-1111");
        var thrown = new IOException("failed with ssn 123-45-6789", cause);
        var record = new ExtLogRecord(Level.WARNING, "transfer failed", "id.payu.test.Logger");
        record.setThrown(thrown);
        StackTraceElement[] originalFrames = thrown.getStackTrace();

        filter.isLoggable(record);

        Throwable sanitized = record.getThrown();
        assertThat(sanitized).isInstanceOf(RuntimeException.class);
        assertThat(sanitized.getMessage()).contains("123-**-****");
        assertThat(sanitized.getCause()).isInstanceOf(RuntimeException.class);
        assertThat(sanitized.getCause().getMessage()).contains("4111********1111");
        assertThat(sanitized.getStackTrace()).isEqualTo(originalFrames);
    }

    @Test
    void cyclicCauseChainTerminatesAndMasks() {
        // Audit pin (loop 169): A->B->A cause cycle must not overflow the
        // stack; the outer message is still masked.
        var a = new RuntimeException("card 4111-1111-1111-1111");
        var b = new IllegalStateException("ssn 123-45-6789");
        a.initCause(b);
        b.initCause(a);
        var record = new ExtLogRecord(Level.WARNING, "cycle", "id.payu.test.Logger");
        record.setThrown(a);

        assertThat(filter.isLoggable(record)).isTrue();
        assertThat(record.getThrown().getMessage()).contains("4111********1111");
    }

    @Test
    void unchangedThrowableKeepsOriginalType() {
        var thrown = new IllegalStateException("plain failure");
        var record = new ExtLogRecord(Level.WARNING, "boom", "id.payu.test.Logger");
        record.setThrown(thrown);

        filter.isLoggable(record);

        assertThat(record.getThrown()).isSameAs(thrown);
    }

    @Test
    void plainLogRecordMessageAndStringParametersMasked() {
        var record = new LogRecord(Level.INFO, "plain 4111-1111-1111-1111");
        record.setParameters(new Object[] {"0812345678", 42});

        filter.isLoggable(record);

        assertThat(record.getMessage()).contains("4111********1111");
        assertThat(record.getParameters()[0]).isEqualTo("081****678");
        assertThat(record.getParameters()[1]).isEqualTo(42);
    }
}
