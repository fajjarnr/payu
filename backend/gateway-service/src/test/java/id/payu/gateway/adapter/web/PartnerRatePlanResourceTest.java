package id.payu.gateway.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.application.service.PartnerRateLimitService;
import id.payu.gateway.domain.entity.PartnerRatePlan;
import id.payu.gateway.domain.entity.RatePlan;
import id.payu.gateway.domain.repository.PartnerRatePlanRepository;
import id.payu.gateway.domain.repository.RatePlanRepository;
import id.payu.gateway.domain.vo.RateLimit;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of PartnerRatePlanResource (admin rate-plan endpoints).
 *
 * <p>Fixed (loop 96 pins, loop 146 fixes):
 * <ul>
 *   <li>RATEPLAN-STATUS-MAPOF-NPE-001: status body is a LinkedHashMap so the
 *       null limitingWindow of allowed results serializes instead of NPE.</li>
 *   <li>RATEPLAN-ASSIGN-NULLMSG-NPE-001: assign recovery uses a LinkedHashMap
 *       so a messageless exception still recovers to 400 (error key, null value).</li>
 *   <li>JAX-RS @DefaultValue is bypassed in direct calls: tests pass the
 *       endpoint explicitly (simulating the container default "/api/v1/accounts").</li>
 *   <li>createRatePlan validates synchronously BEFORE any Uni exists (direct
 *       assertThrows, no await); updateRatePlan's RateLimit.of throw happens
 *       inside flatMap and surfaces on await.</li>
 * </ul>
 */
class PartnerRatePlanResourceTest {

    private PartnerRatePlanResource resource;
    private RatePlanRepository ratePlanRepository;
    private PartnerRatePlanRepository partnerRatePlanRepository;
    private PartnerRateLimitService service;

    @BeforeEach
    void setUp() {
        resource = new PartnerRatePlanResource();
        ratePlanRepository = mock(RatePlanRepository.class);
        partnerRatePlanRepository = mock(PartnerRatePlanRepository.class);
        service = mock(PartnerRateLimitService.class);
        resource.ratePlanRepository = ratePlanRepository;
        resource.partnerRatePlanRepository = partnerRatePlanRepository;
        resource.partnerRateLimitService = service;
    }

    private RatePlan plan(String id) {
        return new RatePlan(id, "pro", "desc", RateLimit.of(10, 100, 1000));
    }

    // ---------- list / get / delete ----------

    @Test
    void listActiveOnlyReturnsFindAllActiveInstanceVerbatim() {
        @SuppressWarnings("unchecked")
        Multi<RatePlan> active = mock(Multi.class);

 when(ratePlanRepository.findAllActive()).thenReturn(active);
 Multi<RatePlan> result = resource.listRatePlans(true);

        assertSame(active, result);
        verify(ratePlanRepository).findAllActive();
        verify(ratePlanRepository, never()).findAll();
    }

    @Test
    void listInactiveReturnsFindAllInstanceVerbatim() {
        @SuppressWarnings("unchecked")
        Multi<RatePlan> all = mock(Multi.class);
        when(ratePlanRepository.findAll()).thenReturn(all);

        assertSame(all, resource.listRatePlans(false));
        verify(ratePlanRepository, never()).findAllActive();
    }

    @Test
    void getPresent200EntityEmpty404NoEntity() {
        RatePlan plan = plan("p1");
        when(ratePlanRepository.findById("p1")).thenReturn(Uni.createFrom().item(Optional.of(plan)));
        Response ok = resource.getRatePlan("p1").await().indefinitely();
        assertEquals(200, ok.getStatus());
        assertSame(plan, ok.getEntity());

        when(ratePlanRepository.findById("nope")).thenReturn(Uni.createFrom().item(Optional.empty()));
        Response missing = resource.getRatePlan("nope").await().indefinitely();
        assertEquals(404, missing.getStatus());
        assertNull(missing.getEntity());
    }

    @Test
    void deleteTrue204False404() {
        when(ratePlanRepository.deleteById("p1")).thenReturn(Uni.createFrom().item(true));
        assertEquals(204, resource.deleteRatePlan("p1").await().indefinitely().getStatus());

        when(ratePlanRepository.deleteById("nope")).thenReturn(Uni.createFrom().item(false));
        Response r = resource.deleteRatePlan("nope").await().indefinitely();
        assertEquals(404, r.getStatus());
        assertNull(r.getEntity());
    }

    // ---------- create ----------

    @Test
    void createHappyPathDefaultsOverridesAndMapsSavedInstance() {
        RatePlan saved = plan("saved-id");
        when(ratePlanRepository.save(any(RatePlan.class)))
                .thenAnswer(inv -> Uni.createFrom().item(saved));
        var request = new PartnerRatePlanResource.CreateRatePlanRequest(
                "pro", "desc", 10, 100, 1000,
                Map.of("/api/v1/pay", Map.of("requestsPerMinute", 5),
                        "/api/v1/full", Map.of("requestsPerMinute", 1, "requestsPerHour", 2, "requestsPerDay", 3)));

        Response r = resource.createRatePlan(request).await().indefinitely();

        assertEquals(201, r.getStatus());
        assertSame(saved, r.getEntity());
        ArgumentCaptor<RatePlan> captor = ArgumentCaptor.forClass(RatePlan.class);
        verify(ratePlanRepository).save(captor.capture());
        RatePlan built = captor.getValue();
        assertEquals("pro", built.getName());
        assertEquals("desc", built.getDescription());
        assertEquals(RateLimit.of(10, 100, 1000), built.getDefaultLimit());
        assertTrue(UUID.fromString(built.getId()) != null);
        assertEquals(Map.of(
                "/api/v1/pay", RateLimit.of(5, 1000, 10000),
                "/api/v1/full", RateLimit.of(1, 2, 3)), built.getEndpointOverrides());
        assertEquals(RateLimit.of(5, 1000, 10000), built.getEffectiveLimit("/api/v1/pay"));
        assertEquals(RateLimit.of(10, 100, 1000), built.getEffectiveLimit("/api/v1/other"));
    }

    @Test
    void createNullOverridesSkipped() {
        when(ratePlanRepository.save(any(RatePlan.class)))
                .thenAnswer(inv -> Uni.createFrom().item(inv.getArgument(0, RatePlan.class)));
        var request = new PartnerRatePlanResource.CreateRatePlanRequest("pro", null, 1, 2, 3, null);

        Response r = resource.createRatePlan(request).await().indefinitely();

        assertEquals(201, r.getStatus());
        ArgumentCaptor<RatePlan> captor = ArgumentCaptor.forClass(RatePlan.class);
        verify(ratePlanRepository).save(captor.capture());
        assertTrue(captor.getValue().getEndpointOverrides().isEmpty());
        assertNull(captor.getValue().getDescription());
    }

    @Test
    void createNullNameThrowsSynchronouslyAndNeverSaves() {
        var request = new PartnerRatePlanResource.CreateRatePlanRequest(null, "d", 1, 2, 3, null);

        NullPointerException ex = assertThrows(NullPointerException.class,
                () -> resource.createRatePlan(request));
        assertEquals("Name cannot be null", ex.getMessage());
        verify(ratePlanRepository, never()).save(any());
    }

    @Test
    void createNegativeLimitThrowsSynchronouslyAndNeverSaves() {
        var request = new PartnerRatePlanResource.CreateRatePlanRequest("pro", "d", -1, 2, 3, null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> resource.createRatePlan(request));
        assertEquals("Requests per minute cannot be negative", ex.getMessage());
        verify(ratePlanRepository, never()).save(any());
    }

    // ---------- update ----------

    @Test
    void updateMissingReturns404AndNeverSaves() {
        when(ratePlanRepository.findById("nope")).thenReturn(Uni.createFrom().item(Optional.empty()));
        var request = new PartnerRatePlanResource.UpdateRatePlanRequest("n", "d", 1, 2, 3);

        Response r = resource.updateRatePlan("nope", request).await().indefinitely();

        assertEquals(404, r.getStatus());
        verify(ratePlanRepository, never()).save(any());
    }

    @Test
    void updateAllNullLeavesPlanUntouchedButStillSavesSameInstance() {
        RatePlan plan = plan("p1");
        RatePlan saved = plan("saved-other");
        when(ratePlanRepository.findById("p1")).thenReturn(Uni.createFrom().item(Optional.of(plan)));
        when(ratePlanRepository.save(any(RatePlan.class))).thenReturn(Uni.createFrom().item(saved));
        var request = new PartnerRatePlanResource.UpdateRatePlanRequest(null, null, null, null, null);

        Response r = resource.updateRatePlan("p1", request).await().indefinitely();

        assertEquals(200, r.getStatus());
        assertSame(saved, r.getEntity());
        ArgumentCaptor<RatePlan> captor = ArgumentCaptor.forClass(RatePlan.class);
        verify(ratePlanRepository).save(captor.capture());
        assertSame(plan, captor.getValue());
        assertEquals("pro", plan.getName());
        assertEquals("desc", plan.getDescription());
        assertEquals(RateLimit.of(10, 100, 1000), plan.getDefaultLimit());
    }

    @Test
    void updateNameOnlyKeepsLimitsAndDescription() {
        RatePlan plan = plan("p1");
        when(ratePlanRepository.findById("p1")).thenReturn(Uni.createFrom().item(Optional.of(plan)));
        when(ratePlanRepository.save(any(RatePlan.class)))
                .thenAnswer(inv -> Uni.createFrom().item(inv.getArgument(0, RatePlan.class)));
        var request = new PartnerRatePlanResource.UpdateRatePlanRequest("enterprise", null, null, null, null);

        resource.updateRatePlan("p1", request).await().indefinitely();

        assertEquals("enterprise", plan.getName());
        assertEquals("desc", plan.getDescription());
        assertEquals(RateLimit.of(10, 100, 1000), plan.getDefaultLimit());
    }

    @Test
    void updateSingleLimitMergesPerFieldFromCurrent() {
        RatePlan plan = plan("p1");
        when(ratePlanRepository.findById("p1")).thenReturn(Uni.createFrom().item(Optional.of(plan)));
        when(ratePlanRepository.save(any(RatePlan.class)))
                .thenAnswer(inv -> Uni.createFrom().item(inv.getArgument(0, RatePlan.class)));
        var request = new PartnerRatePlanResource.UpdateRatePlanRequest(null, null, 99, null, null);

        resource.updateRatePlan("p1", request).await().indefinitely();

        assertEquals(RateLimit.of(99, 100, 1000), plan.getDefaultLimit());
        assertEquals("pro", plan.getName());
    }

    @Test
    void updateNegativeLimitFailsUniAndNeverSavesButNameAlreadyMutated() {
        RatePlan plan = plan("p1");
        when(ratePlanRepository.findById("p1")).thenReturn(Uni.createFrom().item(Optional.of(plan)));
        var request = new PartnerRatePlanResource.UpdateRatePlanRequest("newname", null, -5, null, null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> resource.updateRatePlan("p1", request).await().indefinitely());
        assertEquals("Requests per minute cannot be negative", ex.getMessage());
        // Name mutation (earlier in flatMap) already applied in-memory; save skipped.
        assertEquals("newname", plan.getName());
        verify(ratePlanRepository, never()).save(any());
    }

    // ---------- assignments / partner views ----------

    @Test
    void assignSuccess201EntityFromService() {
        PartnerRatePlan assignment = new PartnerRatePlan("a1", "partner-1", "plan-9");
        when(service.assignRatePlan("partner-1", "plan-9")).thenReturn(Uni.createFrom().item(assignment));

        Response r = resource.assignRatePlan(
                new PartnerRatePlanResource.AssignRatePlanRequest("partner-1", "plan-9"))
                .await().indefinitely();

        assertEquals(201, r.getStatus());
        assertSame(assignment, r.getEntity());
    }

    @Test
    void assignFailureRecovers400WithErrorMessage() {
        when(service.assignRatePlan(anyString2(), anyString2()))
                .thenReturn(Uni.createFrom().failure(new IllegalStateException("plan missing")));

        Response r = resource.assignRatePlan(
                new PartnerRatePlanResource.AssignRatePlanRequest("partner-1", "plan-9"))
                .await().indefinitely();

        assertEquals(400, r.getStatus());
        assertEquals(Map.of("error", "plan missing"), r.getEntity());
    }

    private static String anyString2() {
        return org.mockito.ArgumentMatchers.anyString();
    }

    @Test
    void assignMessagelessFailureRecovers400WithNullError() {
        when(service.assignRatePlan(anyString2(), anyString2()))
                .thenReturn(Uni.createFrom().failure(new IllegalStateException()));

        Response r = resource.assignRatePlan(
                new PartnerRatePlanResource.AssignRatePlanRequest("partner-1", "plan-9"))
                .await().indefinitely();

        assertEquals(400, r.getStatus());
        java.util.LinkedHashMap<String, Object> expected = new java.util.LinkedHashMap<>();
        expected.put("error", null);
        assertEquals(expected, r.getEntity());
    }

    @Test
    void getPartnerRatePlanPresent200Empty404ExactError() {
        RatePlan plan = plan("p1");
        when(service.getPartnerRatePlan("partner-1")).thenReturn(Uni.createFrom().item(Optional.of(plan)));
        Response ok = resource.getPartnerRatePlan("partner-1").await().indefinitely();
        assertEquals(200, ok.getStatus());
        assertSame(plan, ok.getEntity());

        when(service.getPartnerRatePlan("ghost")).thenReturn(Uni.createFrom().item(Optional.empty()));
        Response missing = resource.getPartnerRatePlan("ghost").await().indefinitely();
        assertEquals(404, missing.getStatus());
        assertEquals(Map.of("error", "No rate plan assigned for partner: ghost"), missing.getEntity());
    }

    @Test
    void getPartnerLimitsDefaultsEndpointAndMapsExact() {
        when(service.getEffectiveRateLimit("partner-1", "/api/v1/*"))
                .thenReturn(Uni.createFrom().item(RateLimit.of(5, 50, 500)));

        Response r = resource.getPartnerLimits("partner-1", null).await().indefinitely();

        assertEquals(200, r.getStatus());
        assertEquals(Map.of(
                "partnerId", "partner-1",
                "endpoint", "/api/v1/*",
                "requestsPerMinute", 5,
                "requestsPerHour", 50,
                "requestsPerDay", 500), r.getEntity());
    }

    @Test
    void getPartnerLimitsNoLimit404Exact() {
        when(service.getEffectiveRateLimit("partner-1", "/api/v1/pay"))
                .thenReturn(Uni.createFrom().nullItem());

        Response r = resource.getPartnerLimits("partner-1", "/api/v1/pay").await().indefinitely();

        assertEquals(404, r.getStatus());
        assertEquals(Map.of("error", "No rate limit configured for partner"), r.getEntity());
    }

    @Test
    void checkStatusDeniedShapeMapsExactEightKeys() {
        when(service.checkRateLimit("partner-1", "/api/v1/accounts"))
                .thenReturn(Uni.createFrom().item(
                        new PartnerRateLimitService.RateLimitCheck(false, 0, 10, 11, 60, "minute")));

        Response r = resource.checkPartnerRateLimitStatus("partner-1", "/api/v1/accounts")
                .await().indefinitely();

        assertEquals(200, r.getStatus());
        assertEquals(Map.of(
                "partnerId", "partner-1",
                "endpoint", "/api/v1/accounts",
                "allowed", false,
                "remaining", 0L,
                "limit", 10L,
                "current", 11L,
                "retryAfter", 60L,
                "limitingWindow", "minute"), r.getEntity());
    }

    @Test
    void checkStatusAllowAllShape200WithNullLimitingWindowKey() {
        when(service.checkRateLimit("partner-1", "/api/v1/accounts"))
                .thenReturn(Uni.createFrom().item(PartnerRateLimitService.RateLimitCheck.allowAll()));

        Response r = resource.checkPartnerRateLimitStatus("partner-1", "/api/v1/accounts")
                .await().indefinitely();

        assertEquals(200, r.getStatus());
        java.util.LinkedHashMap<String, Object> expected = new java.util.LinkedHashMap<>();
        expected.put("partnerId", "partner-1");
        expected.put("endpoint", "/api/v1/accounts");
        expected.put("allowed", true);
        expected.put("remaining", Long.MAX_VALUE);
        expected.put("limit", Long.MAX_VALUE);
        expected.put("current", 0L);
        expected.put("retryAfter", 0L);
        expected.put("limitingWindow", null);
        assertEquals(expected, r.getEntity());
    }

    @Test
    void listCollectsRepoMultiItemsInOrder() {
        RatePlan a = plan("a");
        RatePlan b = plan("b");
        when(ratePlanRepository.findAllActive()).thenReturn(Multi.createFrom().items(a, b));

        List<RatePlan> items = resource.listRatePlans(true).collect().asList().await().indefinitely();

        assertEquals(List.of(a, b), items);
    }
}
