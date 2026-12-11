package id.payu.cache.service;

import id.payu.cache.model.CacheEntry;
import id.payu.cache.properties.CacheProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link CacheService} layered get/put/SWR semantics
 * with mocked concrete tiers and a capturing executor. Loop 58 flipped the
 * loop-57 getAndRefresh pins (null result not put, throwing refresher
 * invoked once; see L-577) and pinned the SWR-expired double-invoke as a
 * deferred defect (CACHE-SWR-DOUBLEINVOKE-001).
 */
class CacheServiceTest {

    private DistributedCacheService distributed;
    private LocalCacheService local;
    private List<Runnable> capturedTasks;
    private CacheService service;

    private static final Duration SOFT = Duration.ofSeconds(30);
    private static final Duration HARD = Duration.ofSeconds(60);

    @BeforeEach
    void setUp() {
        distributed = mock(DistributedCacheService.class);
        local = mock(LocalCacheService.class);
        when(local.isEnabled()).thenReturn(true);
        capturedTasks = new ArrayList<>();
        service = new CacheService(distributed, local, new CacheProperties(), capturedTasks::add);
    }

    private CacheEntry<String> entry(String value, long softOffsetSec, long hardOffsetSec) {
        Instant now = Instant.now();
        return new CacheEntry<>(value, now.minusSeconds(3600),
                now.plusSeconds(softOffsetSec), now.plusSeconds(hardOffsetSec), 0L);
    }

    @Test
    void getLocalHitShortCircuitsDistributed() {
        when(local.get("k", String.class)).thenReturn("local");

        assertThat(service.get("k", String.class, () -> "fallback")).isEqualTo("local");
        verify(distributed, never()).get(any(), any());
    }

    @Test
    void getDistributedHitPopulatesLocal() {
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.get("k", String.class)).thenReturn("dist");

        assertThat(service.get("k", String.class, () -> "fallback")).isEqualTo("dist");
        verify(local).put("k", "dist");
    }

    @Test
    void getDistributedErrorFallsBackToSupplierAndPuts() {
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.get("k", String.class)).thenThrow(new RuntimeException("down"));

        assertThat(service.get("k", String.class, () -> "supplied")).isEqualTo("supplied");
        verify(distributed).put("k", "supplied");
    }

    @Test
    void getAllMissSupplierNullReturnsNullNoPut() {
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.get("k", String.class)).thenReturn(null);

        assertThat(service.get("k", String.class)).isNull();
        verify(distributed, never()).put(any(), any());
    }

    @Test
    void getSkipsLocalWhenDisabled() {
        when(local.isEnabled()).thenReturn(false);
        when(distributed.get("k", String.class)).thenReturn("dist");

        assertThat(service.get("k", String.class, () -> "fallback")).isEqualTo("dist");
        verify(local, never()).put(any(), any());
    }

    @Test
    void putDualWrites() {
        service.put("k", "v");

        verify(distributed).put("k", "v");
        verify(local).put("k", "v");
    }

    @Test
    void putDistributedFailureStillWritesLocal() {
        doThrow(new RuntimeException("down")).when(distributed).put("k", "v");

        service.put("k", "v");

        verify(local).put("k", "v");
    }

    @Test
    void putWithTtlsConvertsToSeconds() {
        service.put("k", "v", SOFT, HARD);

        verify(distributed).put("k", "v", 30L, 60L);
        verify(local).put("k", "v");
    }

    @Test
    void invalidateEvictsBothTiersEvenWhenDistributedThrows() {
        doThrow(new RuntimeException("down")).when(distributed).evict("k");

        service.invalidate("k");
        verify(distributed).evict("k");

        verify(local).evict("k");
    }

    @Test
    void existsFalseFromDistributedIsAuthoritative() {
        when(distributed.exists("k")).thenReturn(false);

        assertThat(service.exists("k")).isFalse();
        verify(local, never()).get(any(), any());
    }

    @Test
    void existsFallsBackToLocalOnlyOnDistributedError() {
        when(distributed.exists("k")).thenThrow(new RuntimeException("down"));
        when(local.get("k", Object.class)).thenReturn("present");

        assertThat(service.exists("k")).isTrue();
    }

    @Test
    void swrLocalHitShortCircuits() {
        when(local.get("k", String.class)).thenReturn("local");

        assertThat(service.getWithStaleWhileRevalidate("k", String.class, () -> "fb", SOFT, HARD))
                .isEqualTo("local");
        verify(distributed, never()).getEntry(any(), any());
    }

    @Test
    void swrExpiredEntryRefreshesSynchronously() {
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.getEntry("k", String.class)).thenReturn(entry("old", -300, -60));

        String result = service.getWithStaleWhileRevalidate("k", String.class, () -> "fresh", SOFT, HARD);

        assertThat(result).isEqualTo("fresh");
        verify(distributed).put("k", "fresh", 30L, 60L);
        assertThat(capturedTasks).isEmpty();
    }

    @Test
    void swrExpiredEntryNullFallbackDoesNotPut() {
        // Loop 58 fix (CACHE-GETANDREFRESH-001): expired branch guards null
        // like sibling paths — a null fallback result leaves the expired
        // entry in place so the next call retries instead of serving a
        // null-valued entry until hard TTL.
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.getEntry("k", String.class)).thenReturn(entry("old", -300, -60));

        String result = service.getWithStaleWhileRevalidate("k", String.class, () -> null, SOFT, HARD);

        assertThat(result).isNull();
        verify(distributed, never()).put(eq("k"), isNull(), eq(30L), eq(60L));
    }

    @Test
    void swrExpiredThrowingFallbackInvokedOnce() {
        // Loop 59 fix (CACHE-SWR-DOUBLEINVOKE-001): fallback runs outside the
        // getEntry try — a throw propagates from the FIRST invocation.
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.getEntry("k", String.class)).thenReturn(entry("old", -300, -60));
        AtomicInteger calls = new AtomicInteger();
        Supplier<String> throwing = () -> {
            calls.incrementAndGet();
            throw new RuntimeException("fallback boom");
        };

        assertThatThrownBy(() -> service.getWithStaleWhileRevalidate("k", String.class, throwing, SOFT, HARD))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("fallback boom");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void swrStaleAsyncRejectionServesStaleWithoutSyncFallback() {
        // Loop 59: submit rejection (custom AbortPolicy executors; prod
        // DiscardPolicy never throws) serves stale — no sync fallback call.
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.getEntry("k", String.class)).thenReturn(entry("stale", -60, 300));
        CacheService rejectingService = new CacheService(distributed, local, new CacheProperties(),
                r -> {
                    throw new java.util.concurrent.RejectedExecutionException("executor full");
                });
        AtomicInteger calls = new AtomicInteger();

        String result = rejectingService.getWithStaleWhileRevalidate("k", String.class,
                () -> {
                    calls.incrementAndGet();
                    return "fallback";
                }, SOFT, HARD);

        assertThat(result).isEqualTo("stale");
        assertThat(calls.get()).isZero();
    }

    @Test
    void swrStaleEntryServesStaleAndRefreshesAsynchronously() {
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.getEntry("k", String.class)).thenReturn(entry("stale", -60, 300));
        AtomicInteger fallbackCalls = new AtomicInteger();
        Supplier<String> fallback = () -> {
            fallbackCalls.incrementAndGet();
            return "refreshed";
        };

        String result = service.getWithStaleWhileRevalidate("k", String.class, fallback, SOFT, HARD);

        assertThat(result).isEqualTo("stale");
        assertThat(fallbackCalls.get()).isZero();
        assertThat(capturedTasks).hasSize(1);

        capturedTasks.get(0).run();

        assertThat(fallbackCalls.get()).isEqualTo(1);
        verify(distributed).put("k", "refreshed", 30L, 60L);
    }

    @Test
    void swrStaleAsyncRefreshNullAndThrowingAreSwallowed() {
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.getEntry("k", String.class)).thenReturn(entry("stale", -60, 300));

        String first = service.getWithStaleWhileRevalidate("k", String.class, () -> null, SOFT, HARD);
        assertThat(first).isEqualTo("stale");
        capturedTasks.get(0).run();
        verify(distributed, never()).put(any(), any(), any(Long.class), any(Long.class));

        assertThat(service.getWithStaleWhileRevalidate("k", String.class,
                () -> {
                    throw new RuntimeException("refresh failed");
                }, SOFT, HARD)).isEqualTo("stale");
        capturedTasks.get(1).run();
    }

    @Test
    void swrFreshEntryServesAndPopulatesLocalWithoutRefresh() {
        when(local.get("k", String.class)).thenReturn(null);
        when(distributed.getEntry("k", String.class)).thenReturn(entry("fresh", 60, 300));

        assertThat(service.getWithStaleWhileRevalidate("k", String.class, () -> "fb", SOFT, HARD))
                .isEqualTo("fresh");
        verify(local).put("k", "fresh");
        assertThat(capturedTasks).isEmpty();
    }

    @Test
    void getAndRefreshFreshEntryNullRefresherDoesNotPut() {
        // Loop 58 fix (CACHE-GETANDREFRESH-001): put guarded on non-null in
        // every branch; return value is the refresher result as-is (null),
        // consistent with all sibling paths — never the stale entry value.
        when(distributed.getEntry("k", String.class)).thenReturn(entry("old", 60, 300));

        String result = service.getAndRefresh("k", String.class, () -> null, SOFT, HARD);

        assertThat(result).isNull();
        verify(distributed, never()).put(eq("k"), isNull(), eq(30L), eq(60L));
    }

    @Test
    void getAndRefreshThrowingRefresherInvokedOnce() {
        // Loop 58 fix: refresher runs outside the getEntry try — a throw
        // propagates from the FIRST invocation (no catch-retry).
        when(distributed.getEntry("k", String.class)).thenReturn(entry("old", 60, 300));
        AtomicInteger calls = new AtomicInteger();
        Supplier<String> throwing = () -> {
            calls.incrementAndGet();
            throw new RuntimeException("refresh boom");
        };

        assertThatThrownBy(() -> service.getAndRefresh("k", String.class, throwing, SOFT, HARD))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("refresh boom");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void getAndRefreshExpiredEntryUsesGuardedFallthrough() {
        when(distributed.getEntry("k", String.class)).thenReturn(entry("old", -300, -60));

        assertThat(service.getAndRefresh("k", String.class, () -> "fresh", SOFT, HARD)).isEqualTo("fresh");
        verify(distributed).put("k", "fresh", 30L, 60L);
    }
}
