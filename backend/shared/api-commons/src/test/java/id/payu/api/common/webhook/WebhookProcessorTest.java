package id.payu.api.common.webhook;

import id.payu.cache.service.DistributedAtomicCache;
import id.payu.outbox.service.OutboxService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link WebhookProcessor} (loop 80) via direct
 * instantiation (@Async inert, @ConditionalOnBean bypassed) with a
 * TTL-recording in-memory {@link DistributedAtomicCache} fake and a
 * Mockito OutboxService. {@code destroy()} is deliberately NOT exercised:
 * it shuts down the static retry scheduler and would poison later tests
 * in the fork.
 *
 * <p>Ticketed, not pinned: the generic retry catch never consults
 * {@code WebhookProcessingException.isRetryable()} (WEBHOOK-RETRYABLE-IGNORED-001).
 */
class WebhookProcessorTest {

    /** In-memory fake recording values and TTLs; unused port methods fail loud. */
    static class FakeCache implements DistributedAtomicCache {
        final Map<String, String> values = new ConcurrentHashMap<>();
        final Map<String, Duration> ttls = new ConcurrentHashMap<>();

        @Override public String getString(String key) { return values.get(key); }
        @Override public void putString(String key, String value, Duration ttl) {
            values.put(key, value);
            ttls.put(key, ttl);
        }
        @Override public boolean putStringIfAbsent(String key, String value, Duration ttl) {
            throw new UnsupportedOperationException("unused by WebhookProcessor");
        }
        @Override public boolean replaceString(String key, String value, Duration ttl) {
            throw new UnsupportedOperationException("unused by WebhookProcessor");
        }
        @Override public long increment(String key, Duration ttl) {
            throw new UnsupportedOperationException("unused by WebhookProcessor");
        }
        @Override public long getRemainingTtlSeconds(String key) {
            throw new UnsupportedOperationException("unused by WebhookProcessor");
        }
        @Override public void evict(String key) { values.remove(key); ttls.remove(key); }
    }

    static class RecordingHandler implements WebhookHandler {
        final AtomicInteger attempts = new AtomicInteger();
        final AtomicInteger errorCalls = new AtomicInteger();
        final CountDownLatch errorLatch = new CountDownLatch(1);
        volatile boolean validateResult = true;
        volatile RuntimeException toThrow;
        volatile Throwable lastError;
        volatile boolean successCalled;
        volatile Object successResult;

        @Override public boolean validatePayload(String webhookId, String payload) {
            return validateResult;
        }
        @Override public void processWebhook(String webhookId, String payload) {
            attempts.incrementAndGet();
            if (toThrow != null) {
                throw toThrow;
            }
        }
        @Override public void onError(String webhookId, Throwable error) {
            errorCalls.incrementAndGet();
            lastError = error;
            errorLatch.countDown();
        }
        @Override public void onSuccess(String webhookId, Object result) {
            successCalled = true;
            successResult = result;
        }
    }

    private FakeCache cache;
    private OutboxService outbox;
    private WebhookConfig config;
    private WebhookProcessor processor;

    @BeforeEach
    void setUp() {
        cache = new FakeCache();
        outbox = mock(OutboxService.class);
        config = new WebhookConfig();
        processor = new WebhookProcessor(cache, outbox, config);
    }

    @Test
    void acknowledgeMarksBothKeysWithExactTtls() {
        processor.acknowledge("w1");

        assertThat(processor.isProcessed("w1")).isTrue();
        assertThat(processor.isProcessing("w1")).isTrue();
        assertThat(cache.values.get("webhook:w1")).isEqualTo("acknowledged");
        assertThat(cache.ttls.get("webhook:w1")).isEqualTo(Duration.ofHours(24));
        assertThat(cache.values.get("webhook:w1:processing")).isEqualTo("true");
        assertThat(cache.ttls.get("webhook:w1:processing")).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void markProcessedEvictsProcessingKey() {
        processor.acknowledge("w2");
        processor.markProcessed("w2");

        assertThat(cache.values.get("webhook:w2")).isEqualTo("processed");
        assertThat(cache.ttls.get("webhook:w2")).isEqualTo(Duration.ofHours(24));
        assertThat(processor.isProcessing("w2")).isFalse();
    }

    @Test
    void markFailedStoresErrorKeyWithSevenDayTtl() {
        processor.acknowledge("w3");
        processor.markFailed("w3", "boom");

        assertThat(cache.values.get("webhook:w3")).isEqualTo("failed:boom");
        assertThat(cache.values.get("webhook:w3:error")).isEqualTo("boom");
        assertThat(cache.ttls.get("webhook:w3:error")).isEqualTo(Duration.ofDays(7));
        assertThat(processor.isProcessing("w3")).isFalse();
        assertThat(processor.getErrorMessage("w3")).isEqualTo("boom");
        assertThat(processor.getErrorMessage("unknown")).isNull();
    }

    @Test
    void clearIdempotencyEvictsAllThreeKeys() {
        processor.acknowledge("w4");
        processor.markFailed("w4", "boom");
        processor.clearIdempotency("w4");

        assertThat(cache.values).isEmpty();
        assertThat(processor.isProcessed("w4")).isFalse();
    }

    @Test
    void processAsyncPublishesOutboxEventWithBracketedTimestamp() {
        long before = System.currentTimeMillis();
        processor.processAsync("w5", "raw-payload");
        long after = System.currentTimeMillis();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(outbox).createEvent(eq("Webhook"), eq("w5"), eq("WebhookReceived"),
                captor.capture(), isNull(), eq("payu.webhook.events.v1"));
        Map<String, Object> payload = captor.getValue();
        assertThat(payload.get("webhookId")).isEqualTo("w5");
        assertThat(payload.get("payload")).isEqualTo("raw-payload");
        assertThat(payload.get("timestamp")).isInstanceOf(Long.class)
                .satisfies(ts -> assertThat((Long) ts).isBetween(before, after));
    }

    @Test
    void processAsyncOutboxFailureMarksFailedAndRethrowsRetryable() {
        when(outbox.createEvent(eq("Webhook"), eq("w6"), eq("WebhookReceived"),
                org.mockito.ArgumentMatchers.any(), isNull(), eq("payu.webhook.events.v1")))
                .thenThrow(new RuntimeException("db down"));

        assertThatThrownBy(() -> processor.processAsync("w6", "p"))
                .isInstanceOfSatisfying(WebhookProcessingException.class, ex -> {
                    assertThat(ex.getWebhookId()).isEqualTo("w6");
                    assertThat(ex.isRetryable()).isTrue();
                    assertThat(ex.getCause().getMessage()).isEqualTo("db down");
                });
        assertThat(cache.values.get("webhook:w6")).isEqualTo("failed:Outbox queue failed: db down");
        assertThat(processor.getErrorMessage("w6")).isEqualTo("Outbox queue failed: db down");
    }

    @Test
    void handlerSuccessSynchronousMarksProcessedAndOnSuccessNull() {
        RecordingHandler handler = new RecordingHandler();

        processor.processAsync("w7", "p", handler);

        assertThat(handler.attempts.get()).isEqualTo(1);
        assertThat(handler.successCalled).isTrue();
        assertThat(handler.successResult).isNull();
        assertThat(cache.values.get("webhook:w7")).isEqualTo("processed");
    }

    @Test
    void validatePayloadFalseSkipsProcessingAndFailsWithValidationException() {
        RecordingHandler handler = new RecordingHandler();
        handler.validateResult = false;

        processor.processAsync("w8", "p", handler);

        assertThat(handler.attempts.get()).isEqualTo(0);
        assertThat(handler.errorCalls.get()).isEqualTo(1);
        assertThat(handler.lastError)
                .isInstanceOf(WebhookValidationException.class)
                .hasMessage("Payload validation failed");
        assertThat(cache.values.get("webhook:w8")).isEqualTo("failed:Payload validation failed");
    }

    @Test
    void handlerValidationExceptionIsNonRetryableSingleAttempt() {
        RecordingHandler handler = new RecordingHandler();
        handler.toThrow = new WebhookValidationException("bad shape");

        processor.processAsync("w9", "p", handler);

        assertThat(handler.attempts.get()).isEqualTo(1);
        assertThat(handler.lastError).isSameAs(handler.toThrow);
        assertThat(cache.values.get("webhook:w9")).isEqualTo("failed:Validation failed: bad shape");
    }

    @Test
    void genericFailureRetriesToExhaustionThenMarksFailed() throws Exception {
        config.getRetry().setInitialDelayMs(10L);
        RecordingHandler handler = new RecordingHandler();
        handler.toThrow = new IllegalStateException("boom-x");

        processor.processAsync("w10", "p", handler);
        assertThat(handler.errorLatch.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(handler.attempts.get()).isEqualTo(3);
        assertThat(handler.errorCalls.get()).isEqualTo(1);
        assertThat(handler.lastError).isInstanceOf(IllegalStateException.class);
        assertThat(cache.values.get("webhook:w10"))
                .isEqualTo("failed:Max retries exceeded: boom-x");
        assertThat(processor.getErrorMessage("w10")).isEqualTo("Max retries exceeded: boom-x");
    }

    @Test
    void nonRetryableProcessingExceptionStopsAfterSingleAttempt() {
        // WEBHOOK-RETRYABLE-IGNORED-001 fixed: isRetryable()==false is honored.
        RecordingHandler handler = new RecordingHandler();
        handler.toThrow = new WebhookProcessingException("w11", "fatal-shape", null, false);

        processor.processAsync("w11", "p", handler);

        assertThat(handler.attempts.get()).isEqualTo(1);
        assertThat(handler.errorCalls.get()).isEqualTo(1);
        assertThat(handler.lastError).isSameAs(handler.toThrow);
        assertThat(cache.values.get("webhook:w11"))
                .isEqualTo("failed:Non-retryable failure: fatal-shape");
    }

    @Test
    void retryableProcessingExceptionStillRetriesToExhaustion() throws Exception {
        config.getRetry().setInitialDelayMs(10L);
        RecordingHandler handler = new RecordingHandler();
        handler.toThrow = new WebhookProcessingException("w12", "transient-down", null, true);

        processor.processAsync("w12", "p", handler);
        assertThat(handler.errorLatch.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(handler.attempts.get()).isEqualTo(3);
        assertThat(handler.errorCalls.get()).isEqualTo(1);
        assertThat(cache.values.get("webhook:w12"))
                .isEqualTo("failed:Max retries exceeded: transient-down");
    }

    @Test
    void handlerInterfaceDefaults() {
        WebhookHandler handler = new WebhookHandler() {
            @Override public void processWebhook(String webhookId, String payload) {
            }
        };

        assertThat(handler.validatePayload("x", "y")).isTrue();
        assertThat(handler.supportedEventTypes()).isEmpty();
        handler.onSuccess("x", null);
        handler.onError("x", new RuntimeException("ignored"));
    }

    @Test
    void exceptionConstructorContracts() {
        WebhookProcessingException twoArg = new WebhookProcessingException("w", "msg");
        assertThat(twoArg.getWebhookId()).isEqualTo("w");
        assertThat(twoArg.isRetryable()).isTrue();

        WebhookProcessingException cause = new WebhookProcessingException(
                "w", "msg", new RuntimeException("c"), false);
        assertThat(cause.isRetryable()).isFalse();
        assertThat(cause.getCause().getMessage()).isEqualTo("c");

        assertThat(new WebhookValidationException("only msg").getWebhookId()).isNull();
        assertThat(new WebhookValidationException("w2", "msg").getWebhookId()).isEqualTo("w2");
    }
}
