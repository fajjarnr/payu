package id.payu.cache.service;

import id.payu.cache.model.CacheInvalidationEvent;
import id.payu.cache.properties.CacheProperties;
import id.payu.outbox.service.OutboxService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Characterization of {@link CacheInvalidationPublisher} (loop 59):
 * payload map shape (nulls preserved), outbox routing key, and the
 * default topic literal. OutboxService is mocked — no Kafka/DB.
 */
class CacheInvalidationPublisherTest {

    @SuppressWarnings("unchecked")
    private Map<String, Object> capturePayload(OutboxService outbox) {
        ArgumentCaptor<Map<String, Object>> payloadCaptor = ArgumentCaptor.forClass(Map.class);
        verify(outbox).createEvent(eq("CacheInvalidation"), any(), eq("CacheInvalidated"),
                payloadCaptor.capture(), eq(null), eq("payu.cache.invalidation.v1"));
        return payloadCaptor.getValue();
    }

    @Test
    void invalidateKeyPublishesFullPayloadViaOutbox() {
        OutboxService outbox = mock(OutboxService.class);
        CacheInvalidationPublisher publisher = new CacheInvalidationPublisher(outbox, new CacheProperties());

        publisher.invalidateKey("accounts", "a1", "account-service");

        Map<String, Object> payload = capturePayload(outbox);
        verify(outbox).createEvent(eq("CacheInvalidation"), eq("accounts:a1"), eq("CacheInvalidated"),
                any(), eq(null), eq("payu.cache.invalidation.v1"));
        assertThat(payload)
                .containsEntry("key", "a1")
                .containsEntry("cacheName", "accounts")
                .containsEntry("service", "account-service")
                .containsEntry("type", "KEY")
                .containsKey("tenantId")
                .containsKey("correlationId")
                .containsKey("timestamp");
        assertThat(payload.get("tenantId")).isNull();
        assertThat(payload.get("timestamp").toString()).isNotBlank();
    }

    @Test
    void invalidateAllUsesAllRoutingKey() {
        OutboxService outbox = mock(OutboxService.class);
        CacheInvalidationPublisher publisher = new CacheInvalidationPublisher(outbox, new CacheProperties());

        publisher.invalidateAll("accounts", "account-service");

        verify(outbox).createEvent(eq("CacheInvalidation"), eq("accounts:all"), eq("CacheInvalidated"),
                any(), eq(null), eq("payu.cache.invalidation.v1"));
    }

    @Test
    void invalidatePatternDelegatesWithPatternAsKey() {
        OutboxService outbox = mock(OutboxService.class);
        CacheInvalidationPublisher publisher = new CacheInvalidationPublisher(outbox, new CacheProperties());

        publisher.invalidatePattern("accounts", "person:*", "account-service");

        Map<String, Object> payload = capturePayload(outbox);
        verify(outbox).createEvent(eq("CacheInvalidation"), eq("accounts:person:*"), eq("CacheInvalidated"),
                any(), eq(null), eq("payu.cache.invalidation.v1"));
        assertThat(payload).containsEntry("type", "PATTERN").containsEntry("key", "person:*");
    }

    @Test
    void invalidateEventDirectlyNullKeyFallsBackToAllRouting() {
        OutboxService outbox = mock(OutboxService.class);
        CacheInvalidationPublisher publisher = new CacheInvalidationPublisher(outbox, new CacheProperties());
        CacheInvalidationEvent event = CacheInvalidationEvent.forAll("accounts", "account-service");

        publisher.invalidate(event);

        verify(outbox).createEvent(eq("CacheInvalidation"), eq("accounts:all"), eq("CacheInvalidated"),
                any(), eq(null), eq("payu.cache.invalidation.v1"));
    }
}
