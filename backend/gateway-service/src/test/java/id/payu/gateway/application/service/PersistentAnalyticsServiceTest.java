package id.payu.gateway.application.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.domain.entity.ApiAnalyticsEvent;
import id.payu.gateway.config.GatewayConfig;
import id.payu.gateway.domain.repository.ApiAnalyticsRepository;
import id.payu.gateway.domain.vo.HttpMethod;
import io.smallrye.mutiny.Uni;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Plain-instantiation characterization of PersistentAnalyticsService
 * (gateway-service, Quarkus — no @QuarkusTest). Same-package test assigns
 * package-private @Inject fields and calls package-private init/scheduled
 * methods directly. Private field mutation uses JDK reflection (gateway has
 * no spring-test/ReflectionTestUtils).
 *
 * <p>Ticket ANALYTICS-FLUSH-POLL-LOSS-001 FIXED: flushBuffer checks count
 * BEFORE poll (while (count < batchSize && (e = poll()) != null)), so a
 * partial drain never discards the (batchSize+1)-th event and bufferSize
 * stays truthful (see partialDrainNoEventLossAndNoPhantomSize).
 */
class PersistentAnalyticsServiceTest {

    private ApiAnalyticsRepository repo;
    private GatewaySchedulerLockService lock;
    private PersistentAnalyticsService svc;

    @BeforeEach
    void setUp() {
        repo = mock(ApiAnalyticsRepository.class);
        lock = mock(GatewaySchedulerLockService.class);
        svc = newService(repo, lock);
    }

    private static PersistentAnalyticsService newService(ApiAnalyticsRepository repo,
                                                         GatewaySchedulerLockService lock) {
        PersistentAnalyticsService s = new PersistentAnalyticsService();
        s.analyticsRepository = repo;
        s.schedulerLock = lock;
        return s;
    }

    /** init() with mocked config interfaces; retentionDays stubbed 7 to prove init ignores it. */
    private void initWith(boolean enabled, int batchSize) {
        GatewayConfig config = mock(GatewayConfig.class);
        GatewayConfig.AnalyticsConfig analytics = mock(GatewayConfig.AnalyticsConfig.class);
        when(config.analytics()).thenReturn(analytics);
        when(analytics.enabled()).thenReturn(enabled);
        when(analytics.batchSize()).thenReturn(batchSize);
        when(analytics.retentionDays()).thenReturn(7);
        svc.config = config;
        svc.init();
        verify(analytics, never()).retentionDays();
    }

    private static void setField(Object target, String name, Object value) {
        try {
            Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private ConcurrentLinkedQueue<ApiAnalyticsEvent> buffer() {
        try {
            Field f = PersistentAnalyticsService.class.getDeclaredField("eventBuffer");
            f.setAccessible(true);
            return (ConcurrentLinkedQueue<ApiAnalyticsEvent>) f.get(svc);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private List<String> bufferedIds() {
        return buffer().stream().map(ApiAnalyticsEvent::getId).toList();
    }

    private void record(String partner) {
        svc.recordEvent(partner, "/v1/pay", "POST", 201, 42L, "10.0.0.9", "UA-sentinel", "corr-1");
    }

    private void stubFlushOk() {
        when(lock.tryAcquire(any(), any())).thenReturn(true);
        when(repo.saveBatch(any())).thenReturn(Uni.createFrom().voidItem());
    }

    // ---------- init / retention ----------

    @Test
    void initIgnoresConfigRetentionHardcodes90And365() {
        initWith(true, 100);
        assertEquals(Map.of("detailedDays", 90, "aggregatedDays", 365), svc.getRetentionConfig());
    }

    // ---------- recordEvent gating ----------

    @Test
    void recordBeforeInitNoopDefaultDisabled() {
        record("p1");
        assertEquals(0, svc.getBufferSize());
        verify(repo, never()).saveBatch(any());
    }

    @Test
    void recordDisabledNoop() {
        initWith(false, 2);
        record("p1");
        record("p2");
        assertEquals(0, svc.getBufferSize());
        verify(lock, never()).tryAcquire(any(), any());
    }

    @Test
    void recordBelowBatchNoFlush() {
        initWith(true, 2);
        record("p1");
        assertEquals(1, svc.getBufferSize());
        verify(lock, never()).tryAcquire(any(), any());
        verify(repo, never()).saveBatch(any());
    }

    @Test
    void recordAtBatchFlushesFifoWithExactFields() {
        initWith(true, 2);
        stubFlushOk();
        Instant before = Instant.now();
        record("partner-A");
        record("partner-B");
        Instant after = Instant.now();

        ArgumentCaptor<String> lockName = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Duration> lockDur = ArgumentCaptor.forClass(Duration.class);
        verify(lock).tryAcquire(lockName.capture(), lockDur.capture());
        assertEquals("gateway-analytics-flushBuffer", lockName.getValue());
        assertEquals(Duration.ofMinutes(5), lockDur.getValue());

        ArgumentCaptor<List<ApiAnalyticsEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveBatch(captor.capture());
        List<ApiAnalyticsEvent> batch = captor.getValue();
        assertEquals(2, batch.size());
        assertEquals("partner-A", batch.get(0).getPartnerId());
        assertEquals("partner-B", batch.get(1).getPartnerId());
        ApiAnalyticsEvent e = batch.get(0);
        assertEquals(e.getId(), UUID.fromString(e.getId()).toString());
        assertEquals("/v1/pay", e.getEndpoint());
        assertEquals(HttpMethod.POST, e.getMethod());
        assertEquals(201, e.getStatusCode());
        assertEquals(42L, e.getDurationMs());
        assertEquals("10.0.0.9", e.getClientIp());
        assertEquals("UA-sentinel", e.getUserAgent());
        assertEquals("corr-1", e.getCorrelationId());
        assertTrue(!e.getTimestamp().isBefore(before) && !e.getTimestamp().isAfter(after));
        assertEquals(0, svc.getBufferSize());
    }

    // ---------- flushBuffer ----------

    @Test
    void flushEmptyAndDisabledReturnBeforeLock() {
        initWith(true, 10);
        svc.flushBuffer();
        verify(lock, never()).tryAcquire(any(), any());

        record("p1");
        setField(svc, "enabled", false);
        svc.flushBuffer();
        verify(lock, never()).tryAcquire(any(), any());
        assertEquals(1, svc.getBufferSize());
    }

    @Test
    void flushLockDeniedRetainsThenSucceeds() {
        initWith(true, 10);
        record("p1");
        record("p2");
        List<String> ids = bufferedIds();
        when(lock.tryAcquire(any(), any())).thenReturn(false);

        svc.flushBuffer();
        assertEquals(2, svc.getBufferSize());
        verify(repo, never()).saveBatch(any());

        stubFlushOk();
        svc.flushBuffer();
        ArgumentCaptor<List<ApiAnalyticsEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveBatch(captor.capture());
        assertEquals(ids, captor.getValue().stream().map(ApiAnalyticsEvent::getId).toList());
        assertEquals(0, svc.getBufferSize());
    }

    @Test
    void partialDrainNoEventLossAndNoPhantomSize() {
        // ANALYTICS-FLUSH-POLL-LOSS-001: count checked BEFORE poll, so the
        // (batchSize+1)-th event stays buffered and bufferSize stays truthful.
        initWith(true, 10);
        for (int i = 1; i <= 5; i++) {
            record("p" + i);
        }
        List<String> ids = bufferedIds();
        assertEquals(5, ids.size());
        setField(svc, "batchSize", 2);
        stubFlushOk();

        svc.flushBuffer();
        ArgumentCaptor<List<ApiAnalyticsEvent>> first = ArgumentCaptor.forClass(List.class);
        verify(repo, times(1)).saveBatch(first.capture());
        assertEquals(ids.subList(0, 2), first.getValue().stream().map(ApiAnalyticsEvent::getId).toList());
        assertEquals(List.of(ids.get(2), ids.get(3), ids.get(4)), bufferedIds());
        assertEquals(3, svc.getBufferSize());

        svc.flushBuffer();
        ArgumentCaptor<List<ApiAnalyticsEvent>> second = ArgumentCaptor.forClass(List.class);
        verify(repo, times(2)).saveBatch(second.capture());
        assertEquals(List.of(ids.get(2), ids.get(3)),
                second.getAllValues().get(1).stream().map(ApiAnalyticsEvent::getId).toList());
        assertEquals(List.of(ids.get(4)), bufferedIds());
        assertEquals(1, svc.getBufferSize());

        svc.flushBuffer();
        ArgumentCaptor<List<ApiAnalyticsEvent>> third = ArgumentCaptor.forClass(List.class);
        verify(repo, times(3)).saveBatch(third.capture());
        assertEquals(List.of(ids.get(4)),
                third.getAllValues().get(2).stream().map(ApiAnalyticsEvent::getId).toList());
        assertEquals(0, svc.getBufferSize());
        assertTrue(buffer().isEmpty());
    }

    @Test
    void saveFailureRequeuesSameIds() {
        initWith(true, 2);
        when(lock.tryAcquire(any(), any())).thenReturn(true);
        when(repo.saveBatch(any())).thenReturn(Uni.createFrom().failure(new RuntimeException("db down")));
        record("p1");
        record("p2");
        List<String> ids = bufferedIds();
        assertEquals(2, svc.getBufferSize());

        when(repo.saveBatch(any())).thenReturn(Uni.createFrom().voidItem());
        svc.flushBuffer();
        ArgumentCaptor<List<ApiAnalyticsEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo, times(2)).saveBatch(captor.capture());
        assertEquals(ids, captor.getAllValues().get(1).stream().map(ApiAnalyticsEvent::getId).toList());
        assertEquals(0, svc.getBufferSize());
    }
    // ---------- aggregate / cleanup ----------

    @Test
    void aggregateGatingAndYesterdayCaptor() {
        initWith(false, 10);
        svc.aggregateDailyMetrics();
        verify(lock, never()).tryAcquire(any(), any());

        setField(svc, "enabled", true);
        when(lock.tryAcquire(eq("gateway-analytics-aggregateDailyMetrics"), eq(Duration.ofMinutes(30))))
                .thenReturn(true);
        when(repo.aggregateDailyMetrics(any())).thenReturn(Uni.createFrom().voidItem());
        Instant beforeCalc = LocalDate.now(ZoneId.systemDefault()).minusDays(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant();
        svc.aggregateDailyMetrics();
        Instant afterCalc = LocalDate.now(ZoneId.systemDefault()).minusDays(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant();

        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        verify(repo).aggregateDailyMetrics(captor.capture());
        assertTrue(captor.getValue().equals(beforeCalc) || captor.getValue().equals(afterCalc));
    }

    @Test
    void aggregateFailureSwallowedAndCleanupCutoffs() {
        initWith(true, 10);
        when(lock.tryAcquire(any(), any())).thenReturn(true);
        when(repo.aggregateDailyMetrics(any()))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("agg fail")));
        assertDoesNotThrow(svc::aggregateDailyMetrics);

        when(repo.deleteOlderThan(any())).thenReturn(Uni.createFrom().item(7L));
        Instant before = Instant.now().minus(Duration.ofDays(90));
        svc.cleanupDetailedData();
        Instant after = Instant.now().minus(Duration.ofDays(90));
        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        verify(repo).deleteOlderThan(captor.capture());
        assertTrue(!captor.getValue().isBefore(before) && !captor.getValue().isAfter(after));

        // retention field read: 7 days
        setField(svc, "detailedRetentionDays", 7);
        Instant b7 = Instant.now().minus(Duration.ofDays(7));
        svc.cleanupDetailedData();
        Instant a7 = Instant.now().minus(Duration.ofDays(7));
        ArgumentCaptor<Instant> captor2 = ArgumentCaptor.forClass(Instant.class);
        verify(repo, times(2)).deleteOlderThan(captor2.capture());
        Instant second = captor2.getAllValues().get(1);
        assertTrue(!second.isBefore(b7) && !second.isAfter(a7));
        verify(lock, times(2)).tryAcquire(eq("gateway-analytics-cleanupDetailedData"), eq(Duration.ofMinutes(30)));
    }

    @Test
    void cleanupDisabledNoLock() {
        initWith(false, 10);
        svc.cleanupDetailedData();
        verify(lock, never()).tryAcquire(any(), any());
        verify(repo, never()).deleteOlderThan(any());
    }

    // ---------- delegations ----------

    @Test
    void delegationsAssertSameAndHttpMethodConversion() {
        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        Instant to = Instant.parse("2026-02-01T00:00:00Z");

        Uni<ApiAnalyticsRepository.PartnerMetrics> pm = Uni.createFrom().nullItem();
        when(repo.getPartnerMetrics(eq("partner-X"), eq(from), eq(to))).thenReturn(pm);
        assertSame(pm, svc.getPartnerMetrics("partner-X", from, to));

        Uni<ApiAnalyticsRepository.EndpointMetrics> em = Uni.createFrom().nullItem();
        ArgumentCaptor<HttpMethod> methodCaptor = ArgumentCaptor.forClass(HttpMethod.class);
        when(repo.getEndpointMetrics(eq("/v1/pay"), methodCaptor.capture(), eq(from), eq(to))).thenReturn(em);
        assertSame(em, svc.getEndpointMetrics("/v1/pay", "post", from, to));
        assertEquals(HttpMethod.POST, methodCaptor.getValue());

        svc.getEndpointMetrics("/v1/pay", "brew", from, to);
        assertEquals(HttpMethod.GET, methodCaptor.getAllValues().get(1));
        svc.getEndpointMetrics("/v1/pay", null, from, to);
        assertEquals(HttpMethod.GET, methodCaptor.getAllValues().get(2));

        io.smallrye.mutiny.Multi<ApiAnalyticsRepository.EndpointUsage> multi =
                io.smallrye.mutiny.Multi.createFrom().empty();
        when(repo.getTopEndpoints(eq(5), eq(from), eq(to))).thenReturn(multi);
        assertSame(multi, svc.getTopEndpoints(5, from, to));
    }
}
