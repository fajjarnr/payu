package id.payu.promotion.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.promotion.application.service.PromotionService;
import id.payu.promotion.domain.PromotionRewardType;
import id.payu.promotion.domain.PromotionStatus;
import id.payu.promotion.domain.PromotionType;
import id.payu.promotion.domain.RewardStatus;
import id.payu.promotion.domain.RewardType;
import id.payu.promotion.domain.model.Promotion;
import id.payu.promotion.domain.model.Reward;
import id.payu.promotion.interfaces.dto.ClaimPromotionRequest;
import id.payu.promotion.interfaces.dto.CreatePromotionRequest;
import id.payu.promotion.interfaces.dto.PromotionResponse;
import id.payu.promotion.interfaces.dto.RewardResponse;
import id.payu.promotion.interfaces.dto.UpdatePromotionRequest;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Characterization of PromotionResource (/promotions).
 *
 * <p>Plain instantiation bypasses @PreAuthorize, @Valid (incl. @NotBlank on
 * ClaimPromotionRequest.accountId), and parameter binding — not claimed.
 * Promotion's BaseController.created(template, vars) override needs a bound
 * ServletRequestAttributes (fromCurrentRequest + replacePath), hence the
 * MockHttpServletRequest setup in created-path tests.
 *
 * <p>Pinned asymmetry (gate loop 106): extractAccountId throws ISE only for
 * absent/non-Jwt authentication; a Jwt with neither account_id nor sub
 * returns null which flows INTO the secured claim request (service decides).
 * listPromotions is the READY-070 stub: raw empty List body, no envelope,
 * service never called.
 */
class PromotionResourceTest {

    private PromotionResource resource;
    private PromotionService service;

    @BeforeEach
    void setUp() {
        service = mock(PromotionService.class);
        resource = new PromotionResource(service);
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private void bindRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/v1/promotions");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private Promotion promotion(UUID id) {
        Promotion p = new Promotion();
        p.setId(id);
        p.setVersion(3L);
        p.setCode("PROMO-CODE-1");
        p.setName("Promo One");
        p.setDescription("Desc one");
        p.setMerchantCodes("MCH-ALL");
        p.setCategoryCodes("CAT-ALL");
        p.setPromotionType(PromotionType.CASHBACK);
        p.setRewardType(PromotionRewardType.PERCENTAGE);
        p.setRewardValue(new BigDecimal("10.50"));
        p.setMinTransactionAmount(new BigDecimal("50000.00"));
        p.setMaxRedemptions(1000);
        p.setRedemptionCount(17);
        p.setStatus(PromotionStatus.DRAFT);
        p.setStartDate(LocalDateTime.of(2026, 1, 1, 0, 0));
        p.setEndDate(LocalDateTime.of(2026, 12, 31, 23, 59));
        p.setCreatedAt(LocalDateTime.of(2026, 1, 2, 8, 30));
        p.setUpdatedAt(LocalDateTime.of(2026, 6, 2, 8, 30));
        return p;
    }

    private PromotionResponse expectedResponse(UUID id) {
        return new PromotionResponse(id, "PROMO-CODE-1", "Promo One", "Desc one",
                PromotionType.CASHBACK, PromotionRewardType.PERCENTAGE,
                new BigDecimal("10.50"), 1000, 17, new BigDecimal("50000.00"),
                PromotionStatus.DRAFT, LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 12, 31, 23, 59), LocalDateTime.of(2026, 1, 2, 8, 30));
    }

    private Reward reward(UUID id) {
        return new Reward(id, "acc-1", "txn-1", "PROMO-CODE-1", RewardType.CASHBACK,
                new BigDecimal("100.00"), 5, new BigDecimal("1000.00"), "MCH-1", "CAT-1",
                RewardStatus.AWARDED, LocalDateTime.of(2027, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 3, 9, 0), 2L);
    }

 private Jwt jwt(String accountIdClaim, String subject) {
 Jwt.Builder builder = Jwt.withTokenValue("token-value").header("alg", "none").claim("iss", "payu-test");
 if (accountIdClaim != null) {
 builder.claim("account_id", accountIdClaim);
 }
 if (subject != null) {
 builder.subject(subject);
 }
 return builder.build();
 }

    private void authenticate(Jwt jwt) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(jwt, null, List.of()));
    }

    // ---------- create / update / activate ----------

    @Test
    void create201LocationExactAndResponseMappingRecordEquality() {
        bindRequest();
        UUID id = UUID.randomUUID();
        when(service.createPromotion(any())).thenReturn(promotion(id));
 CreatePromotionRequest request = new CreatePromotionRequest(
 "PROMO-CODE-1", "Promo One", "Desc", PromotionType.CASHBACK,
 PromotionRewardType.PERCENTAGE, new BigDecimal("10.50"), 1000,
 new BigDecimal("50000.00"), LocalDateTime.of(2026, 1, 1, 0, 0),
 LocalDateTime.of(2026, 12, 31, 23, 59));

        ResponseEntity<?> r = resource.createPromotion(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("http://localhost/api/v1/promotions/" + id,
                r.getHeaders().getLocation().toString());
        assertEquals(expectedResponse(id), ((ApiResponse<?>) r.getBody()).getData());
        verify(service).createPromotion(request);
    }

    @Test
    void createIae400Promo001Verbatim() {
        when(service.createPromotion(any())).thenThrow(new IllegalArgumentException("code exists"));

        ResponseEntity<?> r = resource.createPromotion(null);

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        ApiResponse<?> body = (ApiResponse<?>) r.getBody();
        assertFalse(body.isSuccess());
        assertNull(body.getData());
        assertEquals("PROMO_001", body.getError().getCode());
        assertEquals("code exists", body.getError().getMessage());
    }

    @Test
    void createRuntimeExceptionPropagatesUncaught() {
        RuntimeException boom = new IllegalStateException("db down");
        when(service.createPromotion(any())).thenThrow(boom);

        assertSame(boom, assertThrows(IllegalStateException.class, () -> resource.createPromotion(null)));
    }

    @Test
    void update200AndIae400Promo002() {
        UUID id = UUID.randomUUID();
        when(service.updatePromotion(eq(id), any())).thenReturn(promotion(id));

        ResponseEntity<?> ok = resource.updatePromotion(id, null);

        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals(expectedResponse(id), ((ApiResponse<?>) ok.getBody()).getData());

        org.mockito.Mockito.doThrow(new IllegalArgumentException("bad dates"))
                .when(service).updatePromotion(any(), any());
        ResponseEntity<?> bad = resource.updatePromotion(id, null);
        assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());
        assertEquals("PROMO_002", ((ApiResponse<?>) bad.getBody()).getError().getCode());
        assertEquals("bad dates", ((ApiResponse<?>) bad.getBody()).getError().getMessage());
    }

    @Test
    void activate200AndIae400Promo004() {
        UUID id = UUID.randomUUID();
        when(service.activatePromotion(id)).thenReturn(promotion(id));
 ResponseEntity<?> ok = resource.activatePromotion(id);
 assertEquals(HttpStatus.OK, ok.getStatusCode());
 assertEquals(expectedResponse(id), ((ApiResponse<?>) ok.getBody()).getData());

        org.mockito.Mockito.doThrow(new IllegalArgumentException("expired promo"))
                .when(service).activatePromotion(any());
        ResponseEntity<?> bad = resource.activatePromotion(id);
        assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());
        assertEquals("PROMO_004", ((ApiResponse<?>) bad.getBody()).getError().getCode());
        assertEquals("expired promo", ((ApiResponse<?>) bad.getBody()).getError().getMessage());
    }

    // ---------- claim (JWT account resolution) ----------

    private ClaimPromotionRequest claimRequestFromBody() {
        return new ClaimPromotionRequest("spoofed-acc", "txn-1", new BigDecimal("1000.00"), "MCH-1", "CAT-1");
    }

    @Test
    void claimAccountClaimWinsOverSubjectAndBodySpoofDiscarded() {
        bindRequest();
        authenticate(jwt("acc-claim", "subject-distinct"));
        UUID rewardId = UUID.randomUUID();
        when(service.claimPromotion(eq("PROMO-CODE-1"), any())).thenReturn(reward(rewardId));

        ResponseEntity<?> r = resource.claimPromotion("PROMO-CODE-1", claimRequestFromBody());

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("http://localhost/api/v1/promotions/rewards/" + rewardId,
                r.getHeaders().getLocation().toString());
        ArgumentCaptor<ClaimPromotionRequest> captor = ArgumentCaptor.forClass(ClaimPromotionRequest.class);
        verify(service).claimPromotion(eq("PROMO-CODE-1"), captor.capture());
        assertEquals(new ClaimPromotionRequest("acc-claim", "txn-1", new BigDecimal("1000.00"), "MCH-1", "CAT-1"),
                captor.getValue());
 RewardResponse data = (RewardResponse) ((ApiResponse<?>) r.getBody()).getData();
 assertEquals(new RewardResponse(rewardId, "acc-1", "txn-1", "PROMO-CODE-1", RewardType.CASHBACK,
 new BigDecimal("100.00"), 5, new BigDecimal("1000.00"), RewardStatus.AWARDED,
 LocalDateTime.of(2027, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 3, 9, 0)), data);
    }

    @Test
    void claimSubjectFallbackWhenClaimAbsent() {
        bindRequest();
        authenticate(jwt(null, "subject-42"));
        when(service.claimPromotion(any(), any())).thenReturn(reward(UUID.randomUUID()));

        resource.claimPromotion("CODE", claimRequestFromBody());

        ArgumentCaptor<ClaimPromotionRequest> captor = ArgumentCaptor.forClass(ClaimPromotionRequest.class);
        verify(service).claimPromotion(eq("CODE"), captor.capture());
        assertEquals("subject-42", captor.getValue().accountId());
        assertEquals("txn-1", captor.getValue().transactionId());
    }

    @Test
    void claimBothNullAccountPassesNullIntoSecuredRequest() {
        bindRequest();
        authenticate(jwt(null, null));
        when(service.claimPromotion(any(), any())).thenReturn(reward(UUID.randomUUID()));

        resource.claimPromotion("CODE", claimRequestFromBody());

        ArgumentCaptor<ClaimPromotionRequest> captor = ArgumentCaptor.forClass(ClaimPromotionRequest.class);
        verify(service).claimPromotion(eq("CODE"), captor.capture());
        assertNull(captor.getValue().accountId());
        assertEquals(new BigDecimal("1000.00"), captor.getValue().transactionAmount());
        assertEquals("MCH-1", captor.getValue().merchantCode());
        assertEquals("CAT-1", captor.getValue().categoryCode());
    }

    @Test
    void claimNoAuthenticationThrowsIseServiceNeverCalled() {
        SecurityContextHolder.clearContext();

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> resource.claimPromotion("CODE", claimRequestFromBody()));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void claimNonJwtPrincipalThrowsIseServiceNeverCalled() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("plain-string-principal", null, List.of()));

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> resource.claimPromotion("CODE", claimRequestFromBody()));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void claimIae400Promo003() {
        authenticate(jwt("acc-1", "sub-1"));
        org.mockito.Mockito.doThrow(new IllegalArgumentException("already claimed"))
                .when(service).claimPromotion(any(), any());

        ResponseEntity<?> r = resource.claimPromotion("CODE", claimRequestFromBody());

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertEquals("PROMO_003", ((ApiResponse<?>) r.getBody()).getError().getCode());
        assertEquals("already claimed", ((ApiResponse<?>) r.getBody()).getError().getMessage());
    }

    // ---------- lookups ----------

    @Test
    void getByIdPresent200Absent404Promo404() {
        UUID id = UUID.randomUUID();
        when(service.getPromotion(id)).thenReturn(Optional.of(promotion(id)));
        ResponseEntity<?> ok = resource.getPromotion(id);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals(expectedResponse(id), ((ApiResponse<?>) ok.getBody()).getData());

        when(service.getPromotion(any())).thenReturn(Optional.empty());
        ResponseEntity<?> missing = resource.getPromotion(UUID.randomUUID());
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        ApiResponse<?> body = (ApiResponse<?>) missing.getBody();
        assertEquals("PROMO_404", body.getError().getCode());
        assertEquals("PromotionEntity not found", body.getError().getMessage());
        assertNull(body.getData());
    }

    @Test
    void getByCodePresent200Absent404() {
        UUID id = UUID.randomUUID();
        when(service.getPromotionByCode("PROMO-CODE-1")).thenReturn(Optional.of(promotion(id)));
 ResponseEntity<?> ok = resource.getPromotionByCode("PROMO-CODE-1");
 assertEquals(HttpStatus.OK, ok.getStatusCode());
 assertEquals(expectedResponse(id), ((ApiResponse<?>) ok.getBody()).getData());

        when(service.getPromotionByCode("NOPE")).thenReturn(Optional.empty());
        ResponseEntity<?> missing = resource.getPromotionByCode("NOPE");
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        assertEquals("PROMO_404", ((ApiResponse<?>) missing.getBody()).getError().getCode());
 assertEquals("PromotionEntity not found", ((ApiResponse<?>) missing.getBody()).getError().getMessage());
 assertNull(((ApiResponse<?>) missing.getBody()).getData());
    }

    @Test
    void activePromotionsMapsInOrder() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        when(service.getActivePromotions()).thenReturn(List.of(promotion(a), promotion(b)));

        ResponseEntity<?> r = resource.getActivePromotions();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        @SuppressWarnings("unchecked")
        List<PromotionResponse> data = (List<PromotionResponse>) ((ApiResponse<?>) r.getBody()).getData();
        assertEquals(List.of(expectedResponse(a), expectedResponse(b)), data);
    }

    @Test
    void listPromotionsReady070StubRawEmptyListNoEnvelopeNoServiceCall() {
        ResponseEntity<?> r = resource.listPromotions();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(List.of(), r.getBody());
        assertFalse(r.getBody() instanceof ApiResponse);
        verifyNoInteractions(service);
    }
}
