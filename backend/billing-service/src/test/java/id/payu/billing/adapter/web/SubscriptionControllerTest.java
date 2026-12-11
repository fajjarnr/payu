package id.payu.billing.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.billing.application.service.SubscriptionService;
import id.payu.billing.domain.model.BillingInterval;
import id.payu.billing.domain.model.ChargeStatus;
import id.payu.billing.domain.model.Subscription;
import id.payu.billing.domain.model.SubscriptionActor;
import id.payu.billing.domain.model.SubscriptionCharge;
import id.payu.billing.domain.model.SubscriptionPlan;
import id.payu.billing.domain.model.SubscriptionStatus;
import id.payu.billing.interfaces.dto.CreateSubscriptionPlanRequest;
import id.payu.billing.interfaces.dto.SubscribeRequest;
import id.payu.billing.interfaces.dto.SubscriptionChargeResponse;
import id.payu.billing.interfaces.dto.SubscriptionPlanResponse;
import id.payu.billing.interfaces.dto.SubscriptionResponse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Characterization of SubscriptionController (billing-service).
 *
 * <p>Plain instantiation (single mocked SubscriptionService); identity is
 * resolved from SecurityContextHolder by the controller's currentActor().
 * Real Jwt fixtures via builder (absent claims naturally read null).
 * Bypassed container surface (not claimed): @Valid, @PreAuthorize,
 * @Audited, @Idempotent, @ResponseStatus (201s are declarative only —
 * bodies are pinned, HTTP status is not observable from return values).
 *
 * <p>Pinned quirks: createPlan parses billingInterval (toUpperCase+valueOf)
 * BEFORE resolving the actor, so an invalid/null interval fails even
 * unauthenticated. A Jwt with null subject passes the controller gate but
 * dies in SubscriptionActor's compact constructor ("Authenticated subject
 * is required"). partner_id claim beats partnerId claim; the subject
 * fallback for partnerId applies only with ROLE_PARTNER. Authority matches
 * are exact/case-sensitive. The controller is not a BaseController:
 * methods return ApiResponse.success bodies directly.
 */
class SubscriptionControllerTest {

    private SubscriptionController controller;
    private SubscriptionService service;

    private static final UUID PLAN_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID SUB_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final SubscriptionActor DEFAULT_ACTOR =
            new SubscriptionActor("sub-auth", "acc-auth", null, false, false);

    @BeforeEach
    void setUp() {
        service = mock(SubscriptionService.class);
        controller = new SubscriptionController(service);
        authenticate(jwtWithClaims("sub-auth", "acc-auth", null, null), "ROLE_USER");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Jwt jwtWithClaims(String subject, String accountId, String partnerIdSnake, String partnerIdCamel) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value")
                .header("alg", "none")
                .claim("iss", "https://idp.example/payu");
        if (subject != null) {
            builder.subject(subject);
        }
        if (accountId != null) {
            builder.claim("account_id", accountId);
        }
        if (partnerIdSnake != null) {
            builder.claim("partner_id", partnerIdSnake);
        }
        if (partnerIdCamel != null) {
            builder.claim("partnerId", partnerIdCamel);
        }
        return builder.build();
    }

    private void authenticate(Jwt jwt, String... authorities) {
        List<SimpleGrantedAuthority> granted = List.of(authorities).stream()
                .map(SimpleGrantedAuthority::new).toList();
        Authentication auth = new UsernamePasswordAuthenticationToken(jwt, null, granted);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private SubscriptionPlanActorCapture captureGetPlanActor() {
        SubscriptionPlan plan = planFixture();
        when(service.getPlan(any(), any())).thenReturn(plan);
        ApiResponse<SubscriptionPlanResponse> body = controller.getPlan(PLAN_ID);
        ArgumentCaptor<SubscriptionActor> captor = ArgumentCaptor.forClass(SubscriptionActor.class);
        verify(service).getPlan(captor.capture(), eq(PLAN_ID));
        return new SubscriptionPlanActorCapture(captor.getValue(), body);
    }

    private record SubscriptionPlanActorCapture(SubscriptionActor actor, ApiResponse<SubscriptionPlanResponse> body) {
    }

    // ---------- fixtures ----------

    private SubscriptionPlan planFixture() {
        SubscriptionPlan plan = new SubscriptionPlan();
        plan.setId(PLAN_ID);
        plan.setPartnerId("partner-1");
        plan.setPlanName("Pro");
        plan.setDescription("pro plan");
        plan.setBillingInterval(BillingInterval.MONTHLY);
        plan.setPrice(new BigDecimal("99000.00"));
        plan.setCurrency("IDR");
        plan.setTrialDays(14);
        plan.setGracePeriodDays(3);
        plan.setActive(true);
        plan.setCreatedAt(LocalDateTime.of(2026, 1, 10, 8, 0));
        plan.setUpdatedAt(LocalDateTime.of(2026, 2, 10, 8, 0));
        return plan;
    }

    private SubscriptionPlanResponse expectedPlan(SubscriptionPlan p) {
        return new SubscriptionPlanResponse(p.getId(), p.getPartnerId(), p.getPlanName(), p.getDescription(),
                "MONTHLY", p.getPrice(), p.getCurrency(), p.getTrialDays(), p.getGracePeriodDays(),
                p.isActive(), p.getCreatedAt(), p.getUpdatedAt());
    }

    private Subscription subscriptionFixture() {
        Subscription sub = new Subscription();
        sub.setId(SUB_ID);
        sub.setAccountId("acc-9");
        sub.setPlanId(PLAN_ID);
        sub.setPartnerId("partner-1");
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setCurrentPrice(new BigDecimal("99000.00"));
        sub.setCurrency("IDR");
        sub.setExternalReferenceId("ext-ref-1");
        sub.setTrialEndAt(LocalDateTime.of(2026, 4, 2, 0, 0));
        sub.setCurrentPeriodStart(LocalDateTime.of(2026, 3, 1, 0, 0));
        sub.setCurrentPeriodEnd(LocalDateTime.of(2026, 4, 1, 0, 0));
        sub.setNextBillingAt(LocalDateTime.of(2026, 4, 3, 0, 0));
        sub.setDunningAttempts(2);
        sub.setLastChargeAt(LocalDateTime.of(2026, 3, 1, 1, 0));
        sub.setCancelledAt(LocalDateTime.of(2026, 5, 1, 0, 0));
        sub.setCancellationReason("user-request");
        sub.setCreatedAt(LocalDateTime.of(2026, 1, 15, 10, 0));
        sub.setUpdatedAt(LocalDateTime.of(2026, 3, 2, 1, 0));
        return sub;
    }

    private SubscriptionResponse expectedSubscription(Subscription s) {
        return new SubscriptionResponse(s.getId(), s.getAccountId(), s.getPlanId(), s.getPartnerId(),
                "ACTIVE", s.getCurrentPrice(), s.getCurrency(), s.getExternalReferenceId(),
                s.getTrialEndAt(), s.getCurrentPeriodStart(), s.getCurrentPeriodEnd(), s.getNextBillingAt(),
                s.getDunningAttempts(), s.getLastChargeAt(), s.getCancelledAt(), s.getCancellationReason(),
                s.getCreatedAt(), s.getUpdatedAt());
    }

    private SubscriptionCharge chargeFixture() {
        SubscriptionCharge charge = new SubscriptionCharge();
        charge.setId(UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab"));
        charge.setSubscriptionId(SUB_ID);
        charge.setAccountId("acc-9");
        charge.setAmount(new BigDecimal("99000.00"));
        charge.setCurrency("IDR");
        charge.setStatus(ChargeStatus.SUCCEEDED);
        charge.setAttemptNumber(1);
        charge.setFailureReason("none");
        charge.setIdempotencyKey("idem-charge-1");
        charge.setBillingPeriodStart(LocalDateTime.of(2026, 3, 1, 0, 0));
        charge.setBillingPeriodEnd(LocalDateTime.of(2026, 4, 1, 0, 0));
        charge.setCreatedAt(LocalDateTime.of(2026, 3, 1, 1, 0));
        charge.setChargedAt(LocalDateTime.of(2026, 3, 1, 1, 5));
        return charge;
    }

    private SubscriptionChargeResponse expectedCharge(SubscriptionCharge c) {
        return new SubscriptionChargeResponse(c.getId(), c.getSubscriptionId(), c.getAccountId(), c.getAmount(),
                c.getCurrency(), "SUCCEEDED", c.getAttemptNumber(), c.getFailureReason(), c.getIdempotencyKey(),
                c.getBillingPeriodStart(), c.getBillingPeriodEnd(), c.getCreatedAt(), c.getChargedAt());
    }

    // ---------- actor derivation matrix (via getPlan representative) ----------

    @Test
    void actorPlainUserDefault() {
        SubscriptionPlanActorCapture captured = captureGetPlanActor();
        assertEquals(new SubscriptionActor("sub-auth", "acc-auth", null, false, false), captured.actor());
        assertTrue(captured.body().isSuccess());
        assertNull(captured.body().getError());
    }

    @Test
    void actorAccountIdFallsBackToSubject() {
        authenticate(jwtWithClaims("sub-x", null, null, null), "ROLE_USER");
        assertEquals(new SubscriptionActor("sub-x", "sub-x", null, false, false), captureGetPlanActor().actor());
    }

    @Test
    void actorPartnerIdSnakeBeatsCamel() {
        authenticate(jwtWithClaims("sub-x", "acc-x", "snake-p", "camel-p"), "ROLE_USER");
        assertEquals(new SubscriptionActor("sub-x", "acc-x", "snake-p", false, false), captureGetPlanActor().actor());
    }

    @Test
    void actorPartnerIdCamelFallbackWithoutPartnerAuthority() {
        authenticate(jwtWithClaims("sub-x", "acc-x", null, "camel-p"), "ROLE_USER");
        assertEquals(new SubscriptionActor("sub-x", "acc-x", "camel-p", false, false), captureGetPlanActor().actor());
    }

    @Test
    void actorPartnerSubjectFallbackOnlyWithPartnerRole() {
        authenticate(jwtWithClaims("sub-p", "acc-p", null, null), "ROLE_PARTNER");
        assertEquals(new SubscriptionActor("sub-p", "acc-p", "sub-p", true, false), captureGetPlanActor().actor());
    }

    @Test
    void actorPrivilegedRolesEach() {
        SubscriptionPlan plan = planFixture();
        when(service.getPlan(any(), any())).thenReturn(plan);
        for (String role : List.of("ROLE_ADMIN", "ROLE_BACKOFFICE", "ROLE_SYSTEM")) {
            authenticate(jwtWithClaims("sub-x", "acc-x", null, null), role);
            controller.getPlan(PLAN_ID);
        }
        // all three roles collapse to the identical privileged actor record
        verify(service, org.mockito.Mockito.times(3)).getPlan(
                eq(new SubscriptionActor("sub-x", "acc-x", null, false, true)), eq(PLAN_ID));
    }

    @Test
    void actorLowercaseRolesAreNotPartnerNorPrivileged() {
        authenticate(jwtWithClaims("sub-x", "acc-x", null, null), "role_partner", "role_admin");
        assertEquals(new SubscriptionActor("sub-x", "acc-x", null, false, false), captureGetPlanActor().actor());
    }

    @Test
    void actorNullSubjectDiesInActorConstructor() {
        authenticate(jwtWithClaims(null, "acc-auth", null, null), "ROLE_USER");
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.getPlan(PLAN_ID));
        assertEquals("Authenticated subject is required", thrown.getMessage());
        verify(service, never()).getPlan(any(), any());
    }

    @Test
    void noAuthenticationAccessDeniedServiceNever() {
        SecurityContextHolder.clearContext();
        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.getPlan(PLAN_ID));
        assertEquals("Authenticated JWT is required", thrown.getMessage());
        verify(service, never()).getPlan(any(), any());
    }

    @Test
    void unauthenticatedTokenAccessDenied() {
        Jwt jwt = jwtWithClaims("sub-auth", "acc-auth", null, null);
        UsernamePasswordAuthenticationToken token =
                new UsernamePasswordAuthenticationToken(jwt, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        token.setAuthenticated(false);
        SecurityContextHolder.getContext().setAuthentication(token);

        assertThrows(AccessDeniedException.class, () -> controller.getPlan(PLAN_ID));
        verify(service, never()).getPlan(any(), any());
    }

    @Test
    void nonJwtPrincipalAccessDenied() {
        Authentication token = new UsernamePasswordAuthenticationToken(
                "string-principal", null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContextHolder.getContext().setAuthentication(token);

        assertThrows(AccessDeniedException.class, () -> controller.getPlan(PLAN_ID));
        verify(service, never()).getPlan(any(), any());
    }

    // ---------- endpoints ----------

    @Test
    void createPlanHappyLowercaseIntervalAndArgOrder() {
        SubscriptionPlan plan = planFixture();
        when(service.createPlan(any(), any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(plan);
        CreateSubscriptionPlanRequest request = new CreateSubscriptionPlanRequest(
                "partner-req", "Pro", "pro plan", "monthly", new BigDecimal("99000.00"), "IDR", 14, 3);

        ApiResponse<SubscriptionPlanResponse> body = controller.createPlan(request);

        assertTrue(body.isSuccess());
        assertEquals(expectedPlan(plan), body.getData());
        ArgumentCaptor<SubscriptionActor> actorCaptor = ArgumentCaptor.forClass(SubscriptionActor.class);
        verify(service).createPlan(actorCaptor.capture(), eq("partner-req"), eq("Pro"), eq("pro plan"),
                eq(BillingInterval.MONTHLY), eq(new BigDecimal("99000.00")), eq("IDR"), eq(14), eq(3));
        assertEquals(DEFAULT_ACTOR, actorCaptor.getValue());
    }

    @Test
    void createPlanInvalidIntervalFailsBeforeActorResolution() {
        SecurityContextHolder.clearContext();
        CreateSubscriptionPlanRequest request = new CreateSubscriptionPlanRequest(
                "partner-req", "Pro", "d", "HOURLY", new BigDecimal("1"), "IDR", 0, 0);

        assertThrows(IllegalArgumentException.class, () -> controller.createPlan(request));
        verify(service, never()).createPlan(any(), any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void createPlanNullIntervalNpesBeforeActorResolution() {
        SecurityContextHolder.clearContext();
        CreateSubscriptionPlanRequest request = new CreateSubscriptionPlanRequest(
                "partner-req", "Pro", "d", null, new BigDecimal("1"), "IDR", 0, 0);

        assertThrows(NullPointerException.class, () -> controller.createPlan(request));
        verify(service, never()).createPlan(any(), any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void getPlansByPartnerMapsInOrderAndEmptyPassesThrough() {
        SubscriptionPlan p1 = planFixture();
        SubscriptionPlan p2 = planFixture();
        p2.setId(UUID.randomUUID());
        p2.setPlanName("Basic");
        when(service.getPlansByPartner(any(), any())).thenReturn(List.of(p1, p2));

        ApiResponse<List<SubscriptionPlanResponse>> body = controller.getPlansByPartner("partner-1");

        assertEquals(List.of(expectedPlan(p1), expectedPlan(p2)), body.getData());
        ArgumentCaptor<SubscriptionActor> captor = ArgumentCaptor.forClass(SubscriptionActor.class);
        verify(service).getPlansByPartner(captor.capture(), eq("partner-1"));
        assertEquals(DEFAULT_ACTOR, captor.getValue());

        when(service.getPlansByPartner(any(), any())).thenReturn(List.of());
        assertEquals(List.of(), controller.getPlansByPartner("partner-1").getData());
    }

    @Test
    void deactivatePlanSuccessNullData() {
        ApiResponse<Void> body = controller.deactivatePlan(PLAN_ID);

        assertTrue(body.isSuccess());
        assertNull(body.getData());
        assertNull(body.getError());
        ArgumentCaptor<SubscriptionActor> captor = ArgumentCaptor.forClass(SubscriptionActor.class);
        verify(service).deactivatePlan(captor.capture(), eq(PLAN_ID));
        assertEquals(DEFAULT_ACTOR, captor.getValue());
    }

    @Test
    void subscribeHappyCaptorAndMapping() {
        Subscription sub = subscriptionFixture();
        when(service.subscribe(any(), any(), any(), any())).thenReturn(sub);

        ApiResponse<SubscriptionResponse> body = controller.subscribe(
                new SubscribeRequest("acc-9", PLAN_ID, "ext-ref-1"));

        assertEquals(expectedSubscription(sub), body.getData());
        ArgumentCaptor<SubscriptionActor> captor = ArgumentCaptor.forClass(SubscriptionActor.class);
        verify(service).subscribe(captor.capture(), eq("acc-9"), eq(PLAN_ID), eq("ext-ref-1"));
        assertEquals(DEFAULT_ACTOR, captor.getValue());
    }

    @Test
    void getSubscriptionHappy() {
        Subscription sub = subscriptionFixture();
        when(service.getSubscription(any(), any())).thenReturn(sub);

        ApiResponse<SubscriptionResponse> body = controller.getSubscription(SUB_ID);

        assertEquals(expectedSubscription(sub), body.getData());
        verify(service).getSubscription(eq(DEFAULT_ACTOR), eq(SUB_ID));
    }

    @Test
    void getSubscriptionsByAccountMaps() {
        Subscription sub = subscriptionFixture();
        when(service.getSubscriptionsByAccount(any(), any())).thenReturn(List.of(sub));

        ApiResponse<List<SubscriptionResponse>> body = controller.getSubscriptionsByAccount("acc-9");

        assertEquals(List.of(expectedSubscription(sub)), body.getData());
        verify(service).getSubscriptionsByAccount(eq(DEFAULT_ACTOR), eq("acc-9"));
    }

    @Test
    void getSubscriptionsByPartnerMaps() {
        Subscription sub = subscriptionFixture();
        when(service.getSubscriptionsByPartner(any(), any())).thenReturn(List.of(sub));

        ApiResponse<List<SubscriptionResponse>> body = controller.getSubscriptionsByPartner("partner-1");

        assertEquals(List.of(expectedSubscription(sub)), body.getData());
        verify(service).getSubscriptionsByPartner(eq(DEFAULT_ACTOR), eq("partner-1"));
    }

    @Test
    void cancelWithReasonAndNullReasonVerbatim() {
        Subscription sub = subscriptionFixture();
        when(service.cancelSubscription(any(), any(), any())).thenReturn(sub);

        assertEquals(expectedSubscription(sub),
                controller.cancelSubscription(SUB_ID, "too-expensive").getData());
        verify(service).cancelSubscription(eq(DEFAULT_ACTOR), eq(SUB_ID), eq("too-expensive"));

        controller.cancelSubscription(SUB_ID, null);
        verify(service).cancelSubscription(eq(DEFAULT_ACTOR), eq(SUB_ID), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void getChargesMaps() {
        SubscriptionCharge charge = chargeFixture();
        when(service.getChargesBySubscription(any(), any())).thenReturn(List.of(charge));

        ApiResponse<List<SubscriptionChargeResponse>> body = controller.getCharges(SUB_ID);

        assertEquals(List.of(expectedCharge(charge)), body.getData());
        verify(service).getChargesBySubscription(eq(DEFAULT_ACTOR), eq(SUB_ID));
    }
}
