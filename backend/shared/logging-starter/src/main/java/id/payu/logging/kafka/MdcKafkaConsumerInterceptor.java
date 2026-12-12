package id.payu.logging.kafka;

import org.apache.kafka.clients.consumer.ConsumerInterceptor;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.slf4j.MDC;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Kafka ConsumerInterceptor that extracts correlation_id from Kafka headers
 * and sets it in MDC for log correlation.
 *
 * <p>This sets MDC from the <b>first record</b> in the polled batch.
 * For per-record MDC in listener methods, wrap processing with
 * {@link MdcKafkaListenerHelper#withMdc(org.apache.kafka.clients.consumer.ConsumerRecord, Runnable)}.</p>
 *
 * <p>Preset preservation (loop 179, MDC-KAFKA-RESTORE-001; same contract as
 * the loop-150 servlet filters): the value present before this interceptor
 * first applies its batch value is snapshotted and restored on commit,
 * close, or the next poll — a preset set by the application is never
 * deleted, and a headerless batch never inherits a previous batch's
 * correlation id. Callbacks run on the poll thread, so the snapshot is
 * plain instance state; {@code onConsume} entry-restore is the
 * load-bearing path because auto-commit fires inside poll (before
 * {@code onConsume}) and {@code onCommit} is not paired 1:1 with polls.</p>
 *
 * <p>Configuration keys (passed via Kafka consumer properties map):</p>
 * <ul>
 *   <li>{@code payu.mdc.header-name} — Kafka header to read (default: {@code X-Correlation-Id})</li>
 *   <li>{@code payu.mdc.mdc-key} — MDC key to set (default: {@code correlation_id})</li>
 * </ul>
 *
 * <p>Register via:</p>
 * <pre>
 * spring.kafka.consumer.properties.interceptor.classes=id.payu.logging.kafka.MdcKafkaConsumerInterceptor
 * </pre>
 */
public class MdcKafkaConsumerInterceptor implements ConsumerInterceptor<Object, Object> {

    static final String CONFIG_HEADER_NAME = "payu.mdc.header-name";
    static final String CONFIG_MDC_KEY = "payu.mdc.mdc-key";
    static final String DEFAULT_HEADER_NAME = "X-Correlation-Id";
    static final String DEFAULT_MDC_KEY = "correlation_id";

    private String headerName = DEFAULT_HEADER_NAME;
    private String mdcKey = DEFAULT_MDC_KEY;

    // Single pending snapshot (poll-thread confined by the Kafka contract):
    // previousMdcValue is the preset captured when this instance's batch
    // value was applied; snapshotPending is true only while that applied
    // value is live in MDC.
    private String previousMdcValue;
    private boolean snapshotPending;

    @Override
    public ConsumerRecords<Object, Object> onConsume(ConsumerRecords<Object, Object> records) {
        // Restore first: bounds any leak to one poll generation, clears a
        // stale correlation from a previous batch, and re-snapshots the
        // ORIGINAL preset on the next apply (never our own batch value).
        restorePrevious();
        if (records.isEmpty()) {
            return records;
        }
        // Extract correlation_id from the first record only (batch-level MDC)
        var firstRecord = records.iterator().next();
        Header header = firstRecord.headers().lastHeader(headerName);
        if (header != null && header.value() != null) {
            String correlationId = new String(header.value(), StandardCharsets.UTF_8);
            previousMdcValue = MDC.get(mdcKey);
            snapshotPending = true;
            MDC.put(mdcKey, correlationId);
        }
        return records;
    }

    @Override
    public void onCommit(Map<TopicPartition, OffsetAndMetadata> offsets) {
        // Timely cleanup on the manual-commit path; a no-op when nothing is
        // pending (e.g. auto-commit already fired inside poll, or a commit
        // precedes any consume) so presets are never deleted by commits
        // this interceptor did not cause.
        restorePrevious();
    }

    @Override
    public void close() {
        // Best-effort hygiene (close may run on a shutdown thread; MDC is
        // per-thread and the poll thread is dying anyway). Idempotent.
        restorePrevious();
    }

    private void restorePrevious() {
        if (!snapshotPending) {
            return;
        }
        if (previousMdcValue != null) {
            MDC.put(mdcKey, previousMdcValue);
        } else {
            MDC.remove(mdcKey);
        }
        previousMdcValue = null;
        snapshotPending = false;
    }

    @Override
    public void configure(Map<String, ?> configs) {
        Object headerCfg = configs.get(CONFIG_HEADER_NAME);
        if (headerCfg instanceof String s && !s.isBlank()) {
            this.headerName = s;
        }
        Object mdcCfg = configs.get(CONFIG_MDC_KEY);
        if (mdcCfg instanceof String s && !s.isBlank()) {
            this.mdcKey = s;
        }
        snapshotPending = false;
        previousMdcValue = null;
    }
}
