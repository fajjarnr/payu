package id.payu.cache.service;

import id.payu.cache.properties.CacheProperties;
import java.time.Duration;
import java.util.Map;
import org.infinispan.client.hotrod.RemoteCache;
import org.infinispan.client.hotrod.MetadataValue;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import id.payu.cache.model.CacheEntry;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HotRodDistributedCacheServiceTest {

    @Test
    void shouldStoreJsonStringAndReadTypedValue() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());
        Map<String, String> value = Map.of("partnerId", "partner-1");

        cache.put("partner:1", value, Duration.ofMinutes(1));

        ArgumentCaptor<Object> stored = ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(remoteCache).put(
                org.mockito.ArgumentMatchers.eq("partner:1"),
                stored.capture(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any());
        assertThat(stored.getValue()).isInstanceOf(String.class);

        when(remoteCache.get(anyString())).thenReturn(stored.getValue());

        assertThat(cache.get("partner:1", Map.class)).isEqualTo(value);
    }

    @Test
    void shouldIncrementWithVersionedCompareAndSet() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        MetadataValue<Object> metadata = mock(MetadataValue.class);
        when(metadata.getValue()).thenReturn("4");
        when(metadata.getVersion()).thenReturn(7L);
        when(remoteCache.getWithMetadata("rate:1")).thenReturn(metadata);
        when(remoteCache.replaceWithVersion("rate:1", "5", 7L)).thenReturn(true);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.increment("rate:1", Duration.ofMinutes(1))).isEqualTo(5L);
    }

    private CacheEntry<String> entry(String value, long softOffsetSec, long hardOffsetSec) {
        java.time.Instant now = java.time.Instant.now();
        return new CacheEntry<>(value, now.minusSeconds(3600),
                now.plusSeconds(softOffsetSec), now.plusSeconds(hardOffsetSec), 0L);
    }

    @Test
    void swrExpiredThrowingFallbackInvokedOnce() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(entry("old", -300, -60));
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();

        assertThatThrownBy(() -> cache.getWithStaleWhileRevalidate("k", String.class, () -> {
            calls.incrementAndGet();
            throw new RuntimeException("fallback boom");
        }, 30, 60)).isInstanceOf(RuntimeException.class).hasMessageContaining("fallback boom");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void swrExpiredNullFallbackDoesNotPut() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(entry("old", -300, -60));
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        String result = cache.getWithStaleWhileRevalidate("k", String.class, () -> null, 30, 60);

        assertThat(result).isNull();
        org.mockito.Mockito.verify(remoteCache, org.mockito.Mockito.never())
                .put(anyString(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.any());
    }

    @Test
    void getMissThrowingFallbackInvokedOnce() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(null);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();

        assertThatThrownBy(() -> cache.get("k", String.class, () -> {
            calls.incrementAndGet();
            throw new RuntimeException("fallback boom");
        })).isInstanceOf(RuntimeException.class).hasMessageContaining("fallback boom");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void getExpiredNullFallbackDoesNotPut() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(entry("old", -300, -60));
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.get("k", String.class, () -> null)).isNull();
        org.mockito.Mockito.verify(remoteCache, org.mockito.Mockito.never())
                .put(anyString(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.any());
    }

    // ---- Loop 136 delta: branches not covered above (fresh/stale get, getEntry cases,
    // ---- convertToType paths, evict/exists/atomic ops, increment loop, remaining TTL).
    // ---- Fixture discipline: non-String raw objects bypass getRaw JSON parsing; bare
    // ---- words must be JSON-quoted ("\"plain\"") or they exercise the miss path instead.

    @Test
    void getFreshHitFallbackNotCalled() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(entry("v", 300, 600));
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();

        assertThat(cache.get("k", String.class, () -> { calls.incrementAndGet(); return "fb"; }))
                .isEqualTo("v");
        assertThat(calls.get()).isEqualTo(0);
    }

    @Test
    void getStaleHitReturnsStaleFallbackNotCalled() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(entry("old", -300, 600));
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();

        assertThat(cache.get("k", String.class, () -> { calls.incrementAndGet(); return "fb"; }))
                .isEqualTo("old");
        assertThat(calls.get()).isEqualTo(0);
    }

    @Test
    void getMissFallbackValueReturnedAndPutWithDefaultTtl() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(null);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.get("k", String.class, () -> "fb")).isEqualTo("fb");
        // CacheProperties default TTL is 5 minutes = 300_000 ms (literal pin, not echo)
        org.mockito.Mockito.verify(remoteCache).put(
                org.mockito.ArgumentMatchers.eq("k"), anyStringHolder(),
                org.mockito.ArgumentMatchers.eq(300000L), org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    private static String anyStringHolder() {
        return org.mockito.ArgumentMatchers.anyString();
    }

    @Test
    void getJsonQuotedPlainStringHit() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn("\"plain\"");
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.get("k", String.class)).isEqualTo("plain");
    }

    @Test
    void getMapTargetDirectInstanceMetadataRetainedQuirk() {
        java.util.LinkedHashMap<String, Object> raw = new java.util.LinkedHashMap<>();
        raw.put("@class", "com.Foo");
        raw.put("a", "1");
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(raw);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        // type.isInstance short-circuits sanitize: same instance, @class retained
        assertThat(cache.get("k", Map.class)).isSameAs(raw);
    }

    @Test
    void getWrapperUnwrapToStringStripsMetadata() {
        java.util.LinkedHashMap<String, Object> raw = new java.util.LinkedHashMap<>();
        raw.put("value", "wrapped");
        raw.put("@class", "com.Foo");
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(raw);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.get("k", String.class)).isEqualTo("wrapped");
    }

    @Test
    void getUnconvertibleMapToIntegerReturnsNull() {
        java.util.LinkedHashMap<String, Object> raw = new java.util.LinkedHashMap<>();
        raw.put("a", 1);
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(raw);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.get("k", Integer.class)).isNull();
    }

    @Test
    void getEntryCase1IdentityPreservesVersion() {
        java.time.Instant created = java.time.Instant.now().minusSeconds(10);
        CacheEntry<String> stored = new CacheEntry<>("v", created,
                created.plusSeconds(300), created.plusSeconds(600), 5L);
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(stored);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.getEntry("k", String.class)).isSameAs(stored);
    }

    @Test
    void getEntryCase1ConversionResetsVersionPreservesInstants() {
        java.time.Instant created = java.time.Instant.parse("2026-03-01T08:00:00Z");
        java.time.Instant soft = java.time.Instant.parse("2026-03-01T09:00:00Z");
        java.time.Instant hard = java.time.Instant.parse("2026-03-01T10:00:00Z");
        CacheEntry<Integer> stored = new CacheEntry<>(42, created, soft, hard, 9L);
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(stored);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        CacheEntry<String> converted = cache.getEntry("k", String.class);
        assertThat(converted.getValue()).isEqualTo("42");
        assertThat(converted.getVersion()).isEqualTo(0L);
        assertThat(converted.getCreatedAt()).isEqualTo(created);
        assertThat(converted.getSoftTtl()).isEqualTo(soft);
        assertThat(converted.getHardTtl()).isEqualTo(hard);
    }

    @Test
    void getEntryCase2MapConverted() {
        java.util.LinkedHashMap<String, Object> raw = new java.util.LinkedHashMap<>();
        raw.put("value", "v2");
        raw.put("createdAt", "2026-03-01T08:00:00Z");
        raw.put("softTtl", "2026-03-01T09:00:00Z");
        raw.put("hardTtl", "2026-03-01T10:00:00Z");
        raw.put("version", 3);
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn(raw);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        CacheEntry<String> converted = cache.getEntry("k", String.class);
        assertThat(converted.getValue()).isEqualTo("v2");
        assertThat(converted.getCreatedAt()).isEqualTo(java.time.Instant.parse("2026-03-01T08:00:00Z"));
        assertThat(converted.getSoftTtl()).isEqualTo(java.time.Instant.parse("2026-03-01T09:00:00Z"));
        assertThat(converted.getHardTtl()).isEqualTo(java.time.Instant.parse("2026-03-01T10:00:00Z"));
        assertThat(converted.getVersion()).isEqualTo(3L);
    }

    @Test
    void getEntryPlainValueReturnsNull() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenReturn("\"plain\"");
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.getEntry("k", String.class)).isNull();
    }

    @Test
    void getEntryRemoteThrowsReturnsNull() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.get(anyString())).thenThrow(new RuntimeException("hotrod down"));
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.getEntry("k", String.class)).isNull();
    }

    @Test
    void swrFreshAndStaleReturnWithoutFallback() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.Supplier<String> fallback = () -> { calls.incrementAndGet(); return "fb"; };

        when(remoteCache.get(anyString())).thenReturn(entry("fresh", 300, 600));
        assertThat(cache.getWithStaleWhileRevalidate("k", String.class, fallback, 30, 60)).isEqualTo("fresh");

        when(remoteCache.get(anyString())).thenReturn(entry("stale", -300, 600));
        assertThat(cache.getWithStaleWhileRevalidate("k", String.class, fallback, 30, 60)).isEqualTo("stale");
        assertThat(calls.get()).isEqualTo(0);
    }

    @Test
    void swrMissAndExpiredValueFallbackPutsHardTtl() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        when(remoteCache.get(anyString())).thenReturn(null);
        assertThat(cache.getWithStaleWhileRevalidate("k", String.class, () -> "fbv", 30, 60)).isEqualTo("fbv");
        org.mockito.Mockito.verify(remoteCache).put(
                org.mockito.ArgumentMatchers.eq("k"), anyStringHolder(),
                org.mockito.ArgumentMatchers.eq(60000L), org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS));

        when(remoteCache.get(anyString())).thenReturn(entry("old", -300, -60));
        assertThat(cache.getWithStaleWhileRevalidate("k", String.class, () -> "fbv2", 30, 60)).isEqualTo("fbv2");
        org.mockito.Mockito.verify(remoteCache, org.mockito.Mockito.times(2)).put(
                org.mockito.ArgumentMatchers.eq("k"), anyStringHolder(),
                org.mockito.ArgumentMatchers.eq(60000L), org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    @Test
    void putDefaultTtlCustomPropertiesLiteralMillis() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        CacheProperties props = new CacheProperties();
        props.setDefaultTtl(Duration.ofMinutes(9));
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, props);

        cache.put("k", "v");

        org.mockito.Mockito.verify(remoteCache).put(
                org.mockito.ArgumentMatchers.eq("k"), anyStringHolder(),
                org.mockito.ArgumentMatchers.eq(540000L), org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    @Test
    void putCustomDurationSoftEqualsHardInStoredJson() throws Exception {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());
        ArgumentCaptor<Object> stored = ArgumentCaptor.forClass(Object.class);

        cache.put("k", "v", Duration.ofMinutes(2));

        org.mockito.Mockito.verify(remoteCache).put(
                org.mockito.ArgumentMatchers.eq("k"), stored.capture(),
                org.mockito.ArgumentMatchers.eq(120000L), org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS));
        @SuppressWarnings("unchecked")
        Map<String, Object> json = new com.fasterxml.jackson.databind.ObjectMapper()
                .readValue((String) stored.getValue(), Map.class);
        assertThat(json.get("softTtl")).isEqualTo(json.get("hardTtl"));
        assertThat(json.get("value")).isEqualTo("v");
    }

    @Test
    void evictRemovesAndSwallowsException() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        cache.evict("k1");
        org.mockito.Mockito.verify(remoteCache).remove("k1");

        org.mockito.Mockito.doThrow(new RuntimeException("down")).when(remoteCache).remove("k2");
        cache.evict("k2");
    }

    @Test
    void existsTrueFalseAndThrowFalse() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        when(remoteCache.containsKey("yes")).thenReturn(true);
        when(remoteCache.containsKey("no")).thenReturn(false);
        assertThat(cache.exists("yes")).isTrue();
        assertThat(cache.exists("no")).isFalse();

        when(remoteCache.containsKey("boom")).thenThrow(new RuntimeException("down"));
        assertThat(cache.exists("boom")).isFalse();
    }

    @Test
    void evictMatchingGlobOnlyMatchesAndClosesIterator() throws Exception {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        @SuppressWarnings("unchecked")
        org.infinispan.commons.util.CloseableIteratorSet<String> keys =
                mock(org.infinispan.commons.util.CloseableIteratorSet.class);
        @SuppressWarnings("unchecked")
        org.infinispan.commons.util.CloseableIterator<String> it =
                mock(org.infinispan.commons.util.CloseableIterator.class);
        when(remoteCache.keySet()).thenReturn(keys);
        when(keys.iterator()).thenReturn(it);
        when(it.hasNext()).thenReturn(true, true, true, false);
        when(it.next()).thenReturn("user:1", "order:1", "user:2");
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        cache.evictMatching("user:*");

        org.mockito.Mockito.verify(remoteCache).remove("user:1");
        org.mockito.Mockito.verify(remoteCache).remove("user:2");
        org.mockito.Mockito.verify(remoteCache, org.mockito.Mockito.never()).remove("order:1");
        org.mockito.Mockito.verify(it).close();
    }

    @Test
    void evictMatchingQuotedDotLiteralOnly() throws Exception {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        @SuppressWarnings("unchecked")
        org.infinispan.commons.util.CloseableIteratorSet<String> keys =
                mock(org.infinispan.commons.util.CloseableIteratorSet.class);
        @SuppressWarnings("unchecked")
        org.infinispan.commons.util.CloseableIterator<String> it =
                mock(org.infinispan.commons.util.CloseableIterator.class);
        when(remoteCache.keySet()).thenReturn(keys);
        when(keys.iterator()).thenReturn(it);
        when(it.hasNext()).thenReturn(true, true, false);
        when(it.next()).thenReturn("a.c1", "abc1");
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        cache.evictMatching("a.c*");

        org.mockito.Mockito.verify(remoteCache).remove("a.c1");
        org.mockito.Mockito.verify(remoteCache, org.mockito.Mockito.never()).remove("abc1");
    }

    @Test
    void getStringNullAndToStringAndPutStringCaptor() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        when(remoteCache.get("missing")).thenReturn(null);
        assertThat(cache.getString("missing")).isNull();
        when(remoteCache.get("num")).thenReturn(123);
        assertThat(cache.getString("num")).isEqualTo("123");

        cache.putString("skey", "sval", Duration.ofSeconds(60));
        org.mockito.Mockito.verify(remoteCache).put(
                org.mockito.ArgumentMatchers.eq("skey"), org.mockito.ArgumentMatchers.eq("sval"),
                org.mockito.ArgumentMatchers.eq(60000L), org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    @Test
    void putStringIfAbsentBothOutcomes() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        when(remoteCache.putIfAbsent(org.mockito.ArgumentMatchers.eq("new"),
                org.mockito.ArgumentMatchers.eq("v"), org.mockito.ArgumentMatchers.eq(60000L),
                org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS))).thenReturn(null);
        assertThat(cache.putStringIfAbsent("new", "v", Duration.ofSeconds(60))).isTrue();

        when(remoteCache.putIfAbsent(org.mockito.ArgumentMatchers.eq("old"),
                org.mockito.ArgumentMatchers.eq("v"), org.mockito.ArgumentMatchers.eq(60000L),
                org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS))).thenReturn("existing");
        assertThat(cache.putStringIfAbsent("old", "v", Duration.ofSeconds(60))).isFalse();
    }

    @Test
    void replaceStringAbsentFalsePresentVersionCaptor() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        when(remoteCache.getWithMetadata("absent")).thenReturn(null);
        assertThat(cache.replaceString("absent", "v", Duration.ofSeconds(60))).isFalse();
        org.mockito.Mockito.verify(remoteCache, org.mockito.Mockito.never())
                .replaceWithVersion(anyString(), anyString(), org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any());

        MetadataValue<Object> metadata = mock(MetadataValue.class);
        when(metadata.getVersion()).thenReturn(7L);
        when(remoteCache.getWithMetadata("present")).thenReturn(metadata);
        when(remoteCache.replaceWithVersion(org.mockito.ArgumentMatchers.eq("present"),
                org.mockito.ArgumentMatchers.eq("v2"), org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq(60000L), org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS),
                org.mockito.ArgumentMatchers.eq(-1L), org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS)))
                .thenReturn(true);
        assertThat(cache.replaceString("present", "v2", Duration.ofSeconds(60))).isTrue();
    }

    @Test
    void incrementAbsentPutIfAbsentReturns1() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        when(remoteCache.getWithMetadata("rate:1")).thenReturn(null);
        when(remoteCache.putIfAbsent(org.mockito.ArgumentMatchers.eq("rate:1"),
                org.mockito.ArgumentMatchers.eq("1"), org.mockito.ArgumentMatchers.eq(60000L),
                org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS))).thenReturn(null);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.increment("rate:1", Duration.ofSeconds(60))).isEqualTo(1L);
        org.mockito.Mockito.verify(remoteCache).putIfAbsent(
                org.mockito.ArgumentMatchers.eq("rate:1"),
                org.mockito.ArgumentMatchers.eq("1"), org.mockito.ArgumentMatchers.eq(60000L),
                org.mockito.ArgumentMatchers.eq(java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    @Test
    void incrementRacePutIfAbsentThenCasRetrySucceeds() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        MetadataValue<Object> metadata = mock(MetadataValue.class);
        when(metadata.getValue()).thenReturn("41");
        when(metadata.getVersion()).thenReturn(3L);
        when(remoteCache.getWithMetadata("rate:1")).thenReturn(null, metadata);
        when(remoteCache.putIfAbsent(org.mockito.ArgumentMatchers.eq("rate:1"),
                org.mockito.ArgumentMatchers.eq("1"), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any())).thenReturn("existing");
        when(remoteCache.replaceWithVersion("rate:1", "42", 3L)).thenReturn(true);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThat(cache.increment("rate:1", Duration.ofSeconds(60))).isEqualTo(42L);
    }

    @Test
    void incrementCasExhausted8ThrowsExactMessage() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        MetadataValue<Object> metadata = mock(MetadataValue.class);
        when(metadata.getValue()).thenReturn("4");
        when(metadata.getVersion()).thenReturn(7L);
        when(remoteCache.getWithMetadata("rate:1")).thenReturn(metadata);
        when(remoteCache.replaceWithVersion("rate:1", "5", 7L)).thenReturn(false);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThatThrownBy(() -> cache.increment("rate:1", Duration.ofMinutes(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not atomically increment cache key: rate:1");
        org.mockito.Mockito.verify(remoteCache, org.mockito.Mockito.times(8)).replaceWithVersion("rate:1", "5", 7L);
    }

    @Test
    void incrementNonNumericPropagatesNumberFormat() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        MetadataValue<Object> metadata = mock(MetadataValue.class);
        when(metadata.getValue()).thenReturn("abc");
        when(remoteCache.getWithMetadata("rate:1")).thenReturn(metadata);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        assertThatThrownBy(() -> cache.increment("rate:1", Duration.ofMinutes(1)))
                .isInstanceOf(NumberFormatException.class);
    }

    @Test
    void remainingTtlNullAndZeroLifespanMinus1() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        when(remoteCache.getWithMetadata("missing")).thenReturn(null);
        assertThat(cache.getRemainingTtlSeconds("missing")).isEqualTo(-1L);

        MetadataValue<Object> zero = mock(MetadataValue.class);
        when(zero.getLifespan()).thenReturn(0);
        when(remoteCache.getWithMetadata("zero")).thenReturn(zero);
        assertThat(cache.getRemainingTtlSeconds("zero")).isEqualTo(-1L);
    }

    @Test
    void remainingTtlLiveWindowAndExpiredZero() {
        RemoteCache<String, Object> remoteCache = mock(RemoteCache.class);
        DistributedCacheService cache = new DistributedCacheService(() -> remoteCache, new CacheProperties());

        MetadataValue<Object> live = mock(MetadataValue.class);
        when(live.getLifespan()).thenReturn(3600);
        when(live.getCreated()).thenReturn(System.currentTimeMillis());
        when(remoteCache.getWithMetadata("live")).thenReturn(live);
        long liveTtl = cache.getRemainingTtlSeconds("live");
        assertThat(liveTtl).isBetween(3598L, 3600L);

        MetadataValue<Object> expired = mock(MetadataValue.class);
        when(expired.getLifespan()).thenReturn(3600);
        when(expired.getCreated()).thenReturn(System.currentTimeMillis() - 7200_000L);
        when(remoteCache.getWithMetadata("expired")).thenReturn(expired);
        assertThat(cache.getRemainingTtlSeconds("expired")).isEqualTo(0L);
    }

    @Test
    void cacheEntryCreateOverloadsDistinctInstants() {
        java.time.Instant created = java.time.Instant.parse("2026-03-01T08:00:00Z");
        java.time.Instant soft = java.time.Instant.parse("2026-03-01T09:00:00Z");
        java.time.Instant hard = java.time.Instant.parse("2026-03-01T10:00:00Z");
        CacheEntry<String> e = CacheEntry.create("v", soft, hard, created);
        assertThat(e.getCreatedAt()).isEqualTo(created);
        assertThat(e.getSoftTtl()).isEqualTo(soft);
        assertThat(e.getHardTtl()).isEqualTo(hard);
        assertThat(e.getVersion()).isEqualTo(0L);

        CacheEntry<String> ttl = CacheEntry.create("v", 60L, 120L);
        assertThat(java.time.Duration.between(ttl.getCreatedAt(), ttl.getSoftTtl()))
                .isEqualTo(java.time.Duration.ofSeconds(60));
        assertThat(java.time.Duration.between(ttl.getCreatedAt(), ttl.getHardTtl()))
                .isEqualTo(java.time.Duration.ofSeconds(120));
        assertThat(ttl.isFresh()).isTrue();

        CacheEntry<String> single = CacheEntry.create("v", 60L);
        assertThat(single.getSoftTtl()).isEqualTo(single.getHardTtl());
    }
}
