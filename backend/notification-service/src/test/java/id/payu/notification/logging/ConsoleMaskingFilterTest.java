package id.payu.notification.logging;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import id.payu.quarkus.commons.logging.MaskingLoggingFilter;
import io.quarkus.test.junit.QuarkusTest;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogManager;
import org.jboss.logmanager.ExtLogRecord;
import org.jboss.logmanager.handlers.ConsoleHandler;
import org.junit.jupiter.api.Test;

/**
 * Loop 169 acceptance pin: the real console handler must carry the shared
 * masking filter (discovery via index-dependency + console.filter config)
 * and formatted ECS output must contain masked values, never raw PII.
 */
@QuarkusTest
class ConsoleMaskingFilterTest {

    @Test
    void consoleHandlerAppliesMaskingFilterAndFormatsMaskedEcs() throws Exception {
        ConsoleHandler console = findConsoleHandler();
        assertNotNull(console, "console handler present");
        assertTrue(hasMaskingFilter(console.getFilter()),
                "payu-pii-masking attached (loud fail if discovery broke), actual=" + console.getFilter());

        var record = new ExtLogRecord(Level.INFO,
                "pay 4111-1111-1111-1111 phone 0812345678", "id.payu.notification.test");
        assertTrue(console.getFilter().isLoggable(record));

        String out = console.getFormatter().format(record);
        assertTrue(out.contains("@timestamp"), out);
        assertTrue(out.contains("4111********1111"), out);
        assertTrue(out.contains("081****678"), out);
        assertTrue(!out.contains("4111-1111-1111-1111"), out);
    }


    private static boolean hasMaskingFilter(java.util.logging.Filter filter) {
        if (filter == null) {
            return false;
        }
        if (filter instanceof MaskingLoggingFilter) {
            return true;
        }
        // Quarkus composites configured filters (org.jboss.logmanager.filters.AllFilter
        // holds a Filter[]; other composites may nest similarly) — walk reflectively.
        for (Class<?> type = filter.getClass(); type != null; type = type.getSuperclass()) {
            for (var field : type.getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(filter);
                    if (value instanceof java.util.logging.Filter nested && hasMaskingFilter(nested)) {
                        return true;
                    }
                    if (value instanceof java.util.logging.Filter[] array) {
                        for (var nested : array) {
                            if (hasMaskingFilter(nested)) {
                                return true;
                            }
                        }
                    }
                } catch (IllegalAccessException | RuntimeException ignored) {
                    // keep searching
                }
            }
        }
        return false;
    }

    private static ConsoleHandler findConsoleHandler() {
        var seen = Collections.newSetFromMap(new IdentityHashMap<Handler, Boolean>());
        var queue = new ArrayDeque<Handler>();
        queue.addAll(java.util.Arrays.asList(LogManager.getLogManager().getLogger("").getHandlers()));
        // JBoss LogManager attaches Quarkus handlers per-logger in the
        // LogContext (not necessarily on the JUL root logger's array) —
        // sweep every known logger's handlers.
        var logContext = org.jboss.logmanager.LogContext.getLogContext();
        var loggerNames = logContext.getLoggerNames();
        while (loggerNames.hasMoreElements()) {
            queue.addAll(java.util.Arrays.asList(
                    logContext.getLogger(loggerNames.nextElement()).getHandlers()));
        }
        while (!queue.isEmpty()) {
            Handler handler = queue.poll();
            if (handler == null || !seen.add(handler)) {
                continue;
            }
            if (handler instanceof ConsoleHandler console) {
                return console;
            }
            // AsyncHandler/QuarkusDelayedHandler wrap the console handler
            // without a public delegate accessor — unwrap reflectively
            // (test-only), including Handler instances inside collections.
            for (Class<?> type = handler.getClass(); type != null; type = type.getSuperclass()) {
                for (var field : type.getDeclaredFields()) {
                    try {
                        field.setAccessible(true);
                        Object value = field.get(handler);
                        if (value instanceof Handler nested) {
                            queue.add(nested);
                        } else if (value instanceof java.util.Collection<?> collection) {
                            collection.forEach(item -> {
                                if (item instanceof Handler nested) {
                                    queue.add(nested);
                                }
                            });
                        } else if (value instanceof Handler[] array) {
                            queue.addAll(java.util.Arrays.asList(array));
                        }
                    } catch (IllegalAccessException | RuntimeException ignored) {
                        // keep searching
                    }
                }
            }
        }
        return null;
    }
}
