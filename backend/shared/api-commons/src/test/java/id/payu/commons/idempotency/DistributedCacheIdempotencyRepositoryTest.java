package id.payu.commons.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.cache.service.DistributedAtomicCache;
import java.time.Duration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributedCacheIdempotencyRepositoryTest {

    @Test
    void shouldAtomicallySaveAnIdempotencyEntryWhenKeyIsAbsent() {
        DistributedAtomicCache cache = mock(DistributedAtomicCache.class);
        when(cache.putStringIfAbsent(anyString(), anyString(), eq(Duration.ofSeconds(60)))).thenReturn(true);
        IdempotencyProperties properties = new IdempotencyProperties();
        properties.getRedis().setKeyPrefix("idempotency");
        DistributedCacheIdempotencyRepository repository = new DistributedCacheIdempotencyRepository(
                cache, new ObjectMapper().findAndRegisterModules(), properties);

        String key = "550e8400-e29b-41d4-a716-446655440000";
        repository.saveIfAbsent(IdempotencyKey.of(key),
                IdempotencyEntry.inProgress(key, "fingerprint"), 60);

        verify(cache).putStringIfAbsent(
                eq("idempotency:" + key), anyString(), eq(Duration.ofSeconds(60)));
    }

    @Test
    void storedEntryJsonRoundTripsThroughRepository() throws Exception {
        // Loop 157: derived is* getters used to serialize as unknown
        // "completed"/"inProgress"/"failed" properties, so every stored
        // entry failed to read back (replay always 409'd in progress).
        // Capture the exact JSON the repository writes, feed it back as the
        // cache read, and assert the entry survives with status intact.
        DistributedAtomicCache cache = mock(DistributedAtomicCache.class);
        IdempotencyProperties properties = new IdempotencyProperties();
        properties.getRedis().setKeyPrefix("idempotency");
        DistributedCacheIdempotencyRepository repository = new DistributedCacheIdempotencyRepository(
                cache, new ObjectMapper().findAndRegisterModules(), properties);

        String key = "550e8400-e29b-41d4-a716-446655440001";
        IdempotencyEntry completed = IdempotencyEntry.completed(key, "fp-1", 201, "{\"ok\":true}");
        String storedJson = new ObjectMapper().findAndRegisterModules().writeValueAsString(completed);

        when(cache.getString(eq("idempotency:" + key))).thenReturn(storedJson);
        var found = repository.findByKey(IdempotencyKey.of(key));

        assertTrue(found.isPresent(), storedJson);
        assertEquals(EntryStatus.COMPLETED, found.get().getStatus());
        assertEquals("fp-1", found.get().getRequestFingerprint());
        assertEquals(201, found.get().getHttpStatus());
        assertEquals("{\"ok\":true}", found.get().getResponseBody());
        assertTrue(found.get().isCompleted());
    }
}
