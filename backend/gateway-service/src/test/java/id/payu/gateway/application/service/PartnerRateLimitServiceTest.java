package id.payu.gateway.application.service;

import id.payu.gateway.adapter.cache.HotRodCacheClient;
import id.payu.gateway.domain.entity.PartnerRatePlan;
import id.payu.gateway.domain.entity.RatePlan;
import id.payu.gateway.domain.repository.PartnerRatePlanRepository;
import id.payu.gateway.domain.repository.RatePlanRepository;
import id.payu.gateway.domain.vo.RateLimit;
import io.smallrye.mutiny.Uni;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link PartnerRateLimitService} (loop 93) with
 * mocked repositories/cache and synchronous Unis. Pinned quirks:
 * at-limit counts are ALLOWED (strict > deny) with remaining 0;
 * allowed results carry limit/current/retryAfter 0 and null window;
 * counter parse failures degrade to 0; any top-level failure
 * recovers to allowAll.
 */
class PartnerRateLimitServiceTest {

    private static final String PARTNER = "partner-1";
    private static final String ENDPOINT = "/v1/partner/payments";

    private PartnerRatePlanRepository partnerRepo;
    private RatePlanRepository ratePlanRepo;
    private HotRodCacheClient cache;
    private PartnerRateLimitService service;
    private RateLimit limit;

    @BeforeEach
    void setUp() {
        partnerRepo = mock(PartnerRatePlanRepository.class);
        ratePlanRepo = mock(RatePlanRepository.class);
        cache = mock(HotRodCacheClient.class);
        when(cache.increment(anyString(), any(Duration.class)))
                .thenReturn(Uni.createFrom().item(1L));
        service = new PartnerRateLimitService();
        service.partnerRatePlanRepository = partnerRepo;
        service.ratePlanRepository = ratePlanRepo;
        service.cache = cache;
        limit = new RateLimit(10, 100, 1000);
    }

    private String key(String window) {
        return "partner:ratelimit:" + PARTNER + ":" + ENDPOINT.hashCode() + ":" + window;
    }

    private void stubPlan(RateLimit effective) {
        PartnerRatePlan assignment = new PartnerRatePlan("a1", PARTNER, "plan-1");
        when(partnerRepo.findEffectiveByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().item(Optional.of(assignment)));
        RatePlan plan = mock(RatePlan.class);
        when(plan.getEffectiveLimit(ENDPOINT)).thenReturn(effective);
        when(ratePlanRepo.findById("plan-1")).thenReturn(Uni.createFrom().item(Optional.of(plan)));
    }

    private void stubCounters(String minute, String hour, String day) {
        when(cache.get(key("minute"))).thenReturn(Uni.createFrom().item(minute));
        when(cache.get(key("hour"))).thenReturn(Uni.createFrom().item(hour));
        when(cache.get(key("day"))).thenReturn(Uni.createFrom().item(day));
    }

    @Test
    void noAssignmentAllowsAll() {
        when(partnerRepo.findEffectiveByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().item(Optional.empty()));

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();

        assertTrue(check.allowed());
        assertEquals(Long.MAX_VALUE, check.remaining());
        assertEquals(Long.MAX_VALUE, check.limit());
        assertEquals(0, check.current());
        assertEquals(0, check.retryAfter());
        assertNull(check.limitingWindow());
    }

    @Test
    void assignmentWithoutPlanAllowsAll() {
        PartnerRatePlan assignment = new PartnerRatePlan("a1", PARTNER, "plan-1");
        when(partnerRepo.findEffectiveByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().item(Optional.of(assignment)));
        when(ratePlanRepo.findById("plan-1"))
                .thenReturn(Uni.createFrom().item(Optional.empty()));

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();

        assertTrue(check.allowed());
        assertEquals(Long.MAX_VALUE, check.remaining());
    }

    @Test
    void topLevelFailureRecoversAllowAll() {
        when(partnerRepo.findEffectiveByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("db down")));

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();

        assertTrue(check.allowed());
        assertEquals(Long.MAX_VALUE, check.limit());
    }

    @Test
    void underLimitsAllowedWithMinuteRemainingAndZeroedFields() {
        stubPlan(limit);
        stubCounters("3", "50", "900");

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();

        assertTrue(check.allowed());
        assertEquals(7, check.remaining());
        assertEquals(0, check.limit());
        assertEquals(0, check.current());
        assertEquals(0, check.retryAfter());
        assertNull(check.limitingWindow());
    }

    @Test
    void atLimitMinuteAllowedWithZeroRemaining() {
        stubPlan(limit);
        stubCounters("10", "0", "0");

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();

        assertTrue(check.allowed());
        assertEquals(0, check.remaining());
    }

    @Test
    void minuteExceededDeniedWithSixtyRetry() {
        stubPlan(limit);
        stubCounters("11", "0", "0");

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();

        assertFalse(check.allowed());
        assertEquals("minute", check.limitingWindow());
        assertEquals(10, check.limit());
        assertEquals(11, check.current());
        assertEquals(60, check.retryAfter());
        assertEquals(0, check.remaining());
    }

    @Test
    void hourExceededDeniedWithBracketedRetry() {
        stubPlan(limit);
        stubCounters("0", "101", "0");
        long before = java.time.Instant.now().getEpochSecond();

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();
        long after = java.time.Instant.now().getEpochSecond();

        assertFalse(check.allowed());
        assertEquals("hour", check.limitingWindow());
        assertEquals(100, check.limit());
        assertEquals(101, check.current());
        long minRetry = 3600 - (after % 3600);
        long maxRetry = 3600 - (before % 3600);
        assertTrue(check.retryAfter() >= Math.min(minRetry, maxRetry)
                && check.retryAfter() <= Math.max(minRetry, maxRetry));
    }

    @Test
    void dayExceededDeniedAndMinutePrecedenceWins() {
        stubPlan(limit);
        stubCounters("0", "0", "1001");

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();
        assertFalse(check.allowed());
        assertEquals("day", check.limitingWindow());
        assertEquals(1000, check.limit());
        assertTrue(check.retryAfter() >= 1 && check.retryAfter() <= 86400);

        stubCounters("11", "101", "0");
        var both = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();
        assertEquals("minute", both.limitingWindow());
    }

    @Test
    void counterGarbageNullAndFailureDegradeToZero() {
        stubPlan(limit);
        stubCounters("not-a-number", null, "5");

        var check = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();
        assertTrue(check.allowed());
        assertEquals(10, check.remaining());

        when(cache.get(key("minute")))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("cache down")));
        var check2 = service.checkRateLimit(PARTNER, ENDPOINT).await().indefinitely();
        assertTrue(check2.allowed());
        assertEquals(10, check2.remaining());
    }

    @Test
    void getEffectiveRateLimitPassthroughAndNulls() {
        stubPlan(limit);
        assertEquals(limit, service.getEffectiveRateLimit(PARTNER, ENDPOINT).await().indefinitely());

        when(partnerRepo.findEffectiveByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().item(Optional.empty()));
        assertNull(service.getEffectiveRateLimit(PARTNER, ENDPOINT).await().indefinitely());
    }

    @Test
    void getPartnerRatePlanEmptySkipsPlanLookupAndPresentPassesThrough() {
        when(partnerRepo.findEffectiveByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().item(Optional.empty()));
        assertEquals(Optional.empty(),
                service.getPartnerRatePlan(PARTNER).await().indefinitely());
        verify(ratePlanRepo, never()).findById(anyString());

        RatePlan plan = mock(RatePlan.class);
        PartnerRatePlan assignment = new PartnerRatePlan("a1", PARTNER, "plan-1");
        when(partnerRepo.findEffectiveByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().item(Optional.of(assignment)));
        when(ratePlanRepo.findById("plan-1")).thenReturn(Uni.createFrom().item(Optional.of(plan)));
        assertEquals(Optional.of(plan), service.getPartnerRatePlan(PARTNER).await().indefinitely());
    }

    @Test
    void assignRatePlanDeactivatesThenSavesNewAssignment() {
        when(partnerRepo.deactivateByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().voidItem());
        when(partnerRepo.save(any())).thenAnswer(inv -> Uni.createFrom().item(inv.getArgument(0, PartnerRatePlan.class)));

        PartnerRatePlan saved = service.assignRatePlan(PARTNER, "plan-9").await().indefinitely();

        assertEquals(PARTNER, saved.getPartnerId());
        assertEquals("plan-9", saved.getRatePlanId());
        assertNotNull(UUID.fromString(saved.getId()));
        assertTrue(saved.isActive());
        assertNull(saved.getEffectiveUntil());
        verify(partnerRepo).deactivateByPartnerId(PARTNER);
    }

    @Test
    void assignDeactivateFailurePropagatesAndSkipsSave() {
        RuntimeException boom = new RuntimeException("deactivate failed");
        when(partnerRepo.deactivateByPartnerId(PARTNER))
                .thenReturn(Uni.createFrom().failure(boom));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> service.assignRatePlan(PARTNER, "plan-9").await().indefinitely());
        org.junit.jupiter.api.Assertions.assertSame(boom, thrown);
        verify(partnerRepo, never()).save(any());
    }

    @Test
    void recordRequestIncrementsAllWindowsWithTtls() {
        service.recordRequest(PARTNER, ENDPOINT);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Duration> ttls = ArgumentCaptor.forClass(Duration.class);
        verify(cache, org.mockito.Mockito.times(3)).increment(keys.capture(), ttls.capture());
        assertEquals(List.of(key("minute"), key("hour"), key("day")), keys.getAllValues());
        assertEquals(List.of(Duration.ofSeconds(60), Duration.ofSeconds(3600), Duration.ofSeconds(86400)),
                ttls.getAllValues());
    }

    @Test
    void recordRequestIncrementFailureSwallowed() {
        when(cache.increment(anyString(), any(Duration.class)))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("cache down")));

        service.recordRequest(PARTNER, ENDPOINT); // must not throw
        verify(cache, org.mockito.Mockito.times(3)).increment(anyString(), any(Duration.class));
    }

    @Test
    void checkFactoriesExact() {
        var all = PartnerRateLimitService.RateLimitCheck.allowAll();
        assertTrue(all.allowed());
        assertEquals(Long.MAX_VALUE, all.remaining());
        assertEquals(Long.MAX_VALUE, all.limit());
        assertEquals(0, all.current());
        assertEquals(0, all.retryAfter());
        assertNull(all.limitingWindow());

        var denied = PartnerRateLimitService.RateLimitCheck.denied(10, 11, 60, "minute");
        assertFalse(denied.allowed());
        assertEquals(0, denied.remaining());
        assertEquals(10, denied.limit());
        assertEquals(11, denied.current());
        assertEquals(60, denied.retryAfter());
        assertEquals("minute", denied.limitingWindow());
    }
}
