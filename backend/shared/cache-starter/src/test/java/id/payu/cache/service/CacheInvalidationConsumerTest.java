package id.payu.cache.service;

import id.payu.cache.model.CacheInvalidationEvent;
import id.payu.cache.properties.CacheProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link CacheInvalidationConsumer} dispatch
 * (loop 59): KEY/PATTERN/ALL routing, and the swallow contract —
 * failures (including null type) are logged+counted, never rethrown,
 * so the Kafka offset commits despite failed invalidation.
 * Counters are JVM-global field-init meters: not asserted.
 */
class CacheInvalidationConsumerTest {

    @Test
    void keyEventInvalidatesViaCacheService() {
        CacheService cacheService = mock(CacheService.class);
        CacheInvalidationConsumer consumer = new CacheInvalidationConsumer(cacheService, new CacheProperties());

        consumer.handleInvalidation(CacheInvalidationEvent.forKey("accounts", "a1", "account-service"));

        verify(cacheService).invalidate("accounts::a1");
        verify(cacheService, never()).getDistributedCache();
    }

    @Test
    void patternEventEvictsMatchingOnDistributedTier() {
        CacheService cacheService = mock(CacheService.class);
        DistributedCacheService distributed = mock(DistributedCacheService.class);
        when(cacheService.getDistributedCache()).thenReturn(distributed);
        CacheInvalidationConsumer consumer = new CacheInvalidationConsumer(cacheService, new CacheProperties());

        consumer.handleInvalidation(CacheInvalidationEvent.forPattern("accounts", "person:*", "account-service"));

        verify(distributed).evictMatching("accounts::person:*");
        verify(cacheService, never()).invalidate(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void allEventEvictsWholeCacheNamespace() {
        CacheService cacheService = mock(CacheService.class);
        DistributedCacheService distributed = mock(DistributedCacheService.class);
        when(cacheService.getDistributedCache()).thenReturn(distributed);
        CacheInvalidationConsumer consumer = new CacheInvalidationConsumer(cacheService, new CacheProperties());

        consumer.handleInvalidation(CacheInvalidationEvent.forAll("accounts", "account-service"));

        verify(distributed).evictMatching("accounts::*");
    }

    @Test
    void nullTypeIsSwallowedWithNoInteractions() {
        CacheService cacheService = mock(CacheService.class);
        CacheInvalidationConsumer consumer = new CacheInvalidationConsumer(cacheService, new CacheProperties());
        CacheInvalidationEvent event = CacheInvalidationEvent.forKey("accounts", "a1", "account-service");
        event.setType(null);

        assertThatCode(() -> consumer.handleInvalidation(event)).doesNotThrowAnyException();
        verifyNoInteractions(cacheService);
    }

    @Test
    void downstreamFailureIsSwallowedNotRethrown() {
        CacheService cacheService = mock(CacheService.class);
        doThrow(new RuntimeException("invalidate boom")).when(cacheService).invalidate("accounts::a1");
        CacheInvalidationConsumer consumer = new CacheInvalidationConsumer(cacheService, new CacheProperties());

        assertThatCode(() -> consumer.handleInvalidation(
                CacheInvalidationEvent.forKey("accounts", "a1", "account-service")))
                .doesNotThrowAnyException();
    }

    @Test
    void listenerDefaultsMatchPropertyDefaults() throws Exception {
        // Loop 60 (CACHE-TOPIC-DEFAULT-001): placeholder fallbacks must mirror
        // CacheProperties defaults so an enabled-but-unconfigured consumer
        // subscribes to the same topic the publisher sends to.
        org.springframework.kafka.annotation.KafkaListener ann = CacheInvalidationConsumer.class
                .getMethod("handleInvalidation", CacheInvalidationEvent.class)
                .getAnnotation(org.springframework.kafka.annotation.KafkaListener.class);
        CacheProperties.Invalidation inv = new CacheProperties().getInvalidation();
        assertThat(ann.topics()[0]).isEqualTo(
                "${payu.cache.invalidation.topic:" + inv.getTopic() + "}");
        assertThat(ann.groupId()).isEqualTo(
                "${payu.cache.invalidation.consumer-group:" + inv.getConsumerGroup() + "}");
    }
}
