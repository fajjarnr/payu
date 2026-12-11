package id.payu.fx.adapter.web;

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

import id.payu.fx.application.service.FxConversionNotFoundException;
import id.payu.fx.application.service.FxConversionService;
 import id.payu.api.common.response.ApiResponse;
import id.payu.fx.application.service.FxRateNotFoundException;
import id.payu.fx.application.service.FxRateService;
import id.payu.fx.domain.model.ConversionStatus;
import id.payu.fx.domain.model.FxConversion;
import id.payu.fx.domain.model.FxRate;
import id.payu.fx.interfaces.dto.ConvertCurrencyRequest;
import id.payu.fx.interfaces.dto.FxConversionResponse;
import id.payu.fx.interfaces.dto.FxRateResponse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Characterization of FxController (fx-service /v1).
 *
 * <p>Plain instantiation with manual mocks + real SimpleMeterRegistry.
 * Bypassed container surface (not claimed): @PreAuthorize, @Valid on
 * ConvertCurrencyRequest, @Idempotent/@Audited on create/reverse, and
 * @AuthenticationPrincipal binding (Jwt is mocked directly).
 *
 * <p>Pinned asymmetry (gate loop 103): getConversions reads the account via
 * generic jwt.getClaim("account_id") with NO subject fallback, unlike
 * create/get/reverse which use getClaimAsString + getSubject fallback
 * (BUG-AUTH-013 comment) — ticketed FX-LIST-CLAIM-NO-FALLBACK-001.
 * Ownership check dereferences conversion.getAccountId().equals(...) —
 * null-account persisted conversions are contract-unreachable
 * (nullable=false), so that NPE is excluded; the reachable null-JWT-account
 * edge (equals(null) == false -> 403) is pinned instead.
 */
class FxControllerTest {

    private FxController controller;
    private FxRateService rateService;
    private FxConversionService conversionService;
    private SimpleMeterRegistry registry;
    private Jwt jwt;

    @BeforeEach
    void setUp() {
        rateService = mock(FxRateService.class);
        conversionService = mock(FxConversionService.class);
        registry = new SimpleMeterRegistry();
        controller = new FxController(rateService, conversionService, registry);
        jwt = mock(Jwt.class);
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private FxRate rate(UUID id) {
        FxRate rate = new FxRate();
        rate.setId(id);
        rate.setFromCurrency("USD");
        rate.setToCurrency("IDR");
        rate.setRate(new BigDecimal("15800.25"));
        rate.setInverseRate(new BigDecimal("0.00006329"));
        rate.setValidFrom(LocalDateTime.of(2026, 1, 1, 10, 0));
        rate.setValidUntil(LocalDateTime.of(2026, 1, 2, 10, 0));
        rate.setSource("BI-FAST-FEED");
        rate.setObservedAt(LocalDateTime.of(2026, 1, 1, 9, 59));
        return rate;
    }

    private FxConversion conversion(UUID id, String accountId, ConversionStatus status) {
        return FxConversion.builder()
                .id(id)
                .accountId(accountId)
                .fromCurrency("USD")
                .toCurrency("IDR")
                .fromAmount(new BigDecimal("100.00"))
                .toAmount(new BigDecimal("1580000.00"))
                .exchangeRate(new BigDecimal("15800"))
                .fee(new BigDecimal("250.00"))
                .conversionDate(LocalDateTime.of(2026, 1, 1, 11, 0))
                .status(status)
                .build();
    }

    private void stubJwtAccount(String claimAccount, String subject) {
        when(jwt.getClaimAsString("account_id")).thenReturn(claimAccount);
        when(jwt.getSubject()).thenReturn(subject);
    }

    private double counterValue(String name) {
        return registry.find(name).counter().count();
    }

    // ---------- status / rates ----------

    @Test
    void statusLiteralMapAndNoCountersTouched() {
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.getFxStatus();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("service", "fx-service", "status", "UP", "version", "1.0.0"),
                r.getBody().getData());
        assertEquals(0.0, counterValue("fx.rate.queries"));
        assertEquals(0.0, counterValue("fx.conversions"));
    }

    @Test
    void currentRateMapsEveryFieldAndIncrementsCounter() {
        UUID id = UUID.randomUUID();
        when(rateService.getCurrentRate("USD", "IDR")).thenReturn(rate(id));

        ResponseEntity<ApiResponse<FxRateResponse>> r = controller.getCurrentRate("USD", "IDR");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        FxRateResponse data = r.getBody().getData();
        assertEquals(id, data.getId());
        assertEquals("USD", data.getFromCurrency());
        assertEquals("IDR", data.getToCurrency());
        assertEquals(new BigDecimal("15800.25"), data.getRate());
        assertEquals(new BigDecimal("0.00006329"), data.getInverseRate());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 0), data.getValidFrom());
        assertEquals(LocalDateTime.of(2026, 1, 2, 10, 0), data.getValidUntil());
        assertEquals("BI-FAST-FEED", data.getSource());
        assertEquals(LocalDateTime.of(2026, 1, 1, 9, 59), data.getObservedAt());
        assertEquals(1.0, counterValue("fx.rate.queries"));
    }

    @Test
    void currentRateServiceExceptionPropagatesAfterCounterIncrement() {
        RuntimeException boom = new RuntimeException("rate store down");
        when(rateService.getCurrentRate(any(), any())).thenThrow(boom);

        assertSame(boom, assertThrows(RuntimeException.class, () -> controller.getCurrentRate("USD", "IDR")));
        assertEquals(1.0, counterValue("fx.rate.queries"));
    }

    @Test
    void allRatesMapsListInOrder() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        when(rateService.getAllRates()).thenReturn(List.of(rate(a), rate(b)));

        ResponseEntity<ApiResponse<List<FxRateResponse>>> r = controller.getAllRates();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(List.of(a, b), r.getBody().getData().stream().map(FxRateResponse::getId).toList());
    }

    // ---------- conversions ----------

    private ConvertCurrencyRequest request() {
        ConvertCurrencyRequest request = new ConvertCurrencyRequest();
        request.setFromCurrency("USD");
        request.setToCurrency("IDR");
        request.setAmount(new BigDecimal("100.00"));
        return request;
    }

    @Test
    void estimateBuildsFromRequestFieldsOnlyAndIncrementsRateCounter() {
        FxConversion estimate = conversion(UUID.randomUUID(), null, ConversionStatus.PENDING);
        when(conversionService.estimateConversion(any())).thenReturn(estimate);

        ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.estimateConversion(request());

        assertEquals(HttpStatus.OK, r.getStatusCode());
        ArgumentCaptor<FxConversion> captor = ArgumentCaptor.forClass(FxConversion.class);
        verify(conversionService).estimateConversion(captor.capture());
        assertEquals("USD", captor.getValue().getFromCurrency());
        assertEquals("IDR", captor.getValue().getToCurrency());
        assertEquals(new BigDecimal("100.00"), captor.getValue().getFromAmount());
        assertNull(captor.getValue().getAccountId());
        assertNull(captor.getValue().getId());
        assertNull(captor.getValue().getStatus());
        assertEquals(1.0, counterValue("fx.rate.queries"));
        assertEquals(0.0, counterValue("fx.conversions"));
    }

    @Test
    void createUsesAccountClaimAndReturns201WithLocationAndCompletedStatus() {
        stubJwtAccount("acc-claim-1", "subject-ignored");
        UUID id = UUID.randomUUID();
        FxConversion persisted = conversion(id, "acc-claim-1", ConversionStatus.PENDING);
        when(conversionService.createConversion(any())).thenReturn(persisted);
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.setRequestURI("/v1/conversions");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));

        ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.createConversion(request(), jwt);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("http://localhost/v1/conversions/" + id, r.getHeaders().getLocation().toString());
        FxConversionResponse data = r.getBody().getData();
        assertEquals(id, data.getId());
        assertEquals("acc-claim-1", data.getAccountId());
        assertEquals("COMPLETED", data.getStatus());
        assertEquals(new BigDecimal("1580000.00"), data.getToAmount());
        assertEquals(new BigDecimal("250.00"), data.getFee());
        assertEquals(new BigDecimal("1579750.00"), data.getEffectiveAmount());
 assertEquals("USD", data.getFromCurrency());
 assertEquals("IDR", data.getToCurrency());
 assertEquals(new BigDecimal("100.00"), data.getFromAmount());
 assertEquals(new BigDecimal("15800"), data.getExchangeRate());
 assertEquals(LocalDateTime.of(2026, 1, 1, 11, 0), data.getConversionDate());
        assertEquals(ConversionStatus.COMPLETED, persisted.getStatus());
        ArgumentCaptor<FxConversion> captor = ArgumentCaptor.forClass(FxConversion.class);
        verify(conversionService).createConversion(captor.capture());
        assertEquals("acc-claim-1", captor.getValue().getAccountId());
        assertEquals(1.0, counterValue("fx.conversions"));
        assertEquals(1, registry.find("fx.conversion.duration").timer().count());
    }

    @Test
    void createFallsBackToSubjectWhenAccountClaimAbsent() {
        stubJwtAccount(null, "subject-42");
        FxConversion persisted = conversion(UUID.randomUUID(), "subject-42", ConversionStatus.PENDING);
        when(conversionService.createConversion(any())).thenReturn(persisted);
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.setRequestURI("/v1/conversions");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));

        controller.createConversion(request(), jwt);

        ArgumentCaptor<FxConversion> captor = ArgumentCaptor.forClass(FxConversion.class);
        verify(conversionService).createConversion(captor.capture());
        assertEquals("subject-42", captor.getValue().getAccountId());
    }

    @Test
    void getOwnConversion200() {
        stubJwtAccount("acc-1", "subject-1");
        UUID id = UUID.randomUUID();
        when(conversionService.getConversion(id)).thenReturn(conversion(id, "acc-1", ConversionStatus.COMPLETED));

        ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.getConversion(id, jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(id, r.getBody().getData().getId());
        assertEquals("COMPLETED", r.getBody().getData().getStatus());
    }

    @Test
    void getOtherUsersConversion403Exact() {
        stubJwtAccount("acc-other", "subject-1");
        UUID id = UUID.randomUUID();
        when(conversionService.getConversion(id)).thenReturn(conversion(id, "acc-owner", ConversionStatus.COMPLETED));

        ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.getConversion(id, jwt);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertEquals("FX_403", r.getBody().getError().getCode());
        assertEquals("Cannot access another user's conversion", r.getBody().getError().getMessage());
    }

    @Test
    void getConversionNullResolvedAccountIsForbiddenNotNpe() {
        stubJwtAccount(null, null);
        UUID id = UUID.randomUUID();
        when(conversionService.getConversion(id)).thenReturn(conversion(id, "acc-owner", ConversionStatus.COMPLETED));

        ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.getConversion(id, jwt);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
    }

    @Test
    void listConversionsUsesGenericClaimWithoutSubjectFallback() {
        FxConversion mine = conversion(UUID.randomUUID(), "acc-9", ConversionStatus.COMPLETED);
        when(conversionService.getConversionsByAccount("acc-9")).thenReturn(List.of(mine));
        when(jwt.getClaim("account_id")).thenReturn("acc-9");
        when(jwt.getSubject()).thenReturn("subject-must-not-be-used");

        ResponseEntity<ApiResponse<List<FxConversionResponse>>> r = controller.getConversions(jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(1, r.getBody().getData().size());
        verify(conversionService).getConversionsByAccount("acc-9");
        verify(jwt, never()).getSubject();
    }

    @Test
    void listConversionsNullClaimPassesNullToService() {
        when(jwt.getClaim("account_id")).thenReturn(null);
        when(jwt.getSubject()).thenReturn("subject-must-not-be-used");
        when(conversionService.getConversionsByAccount(null)).thenReturn(List.of());

        ResponseEntity<ApiResponse<List<FxConversionResponse>>> r = controller.getConversions(jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().getData().isEmpty());
        verify(conversionService).getConversionsByAccount(null);
        verify(jwt, never()).getSubject();
    }

    @Test
    void reverseHappyPathOrderGetReverseGetReturnsSecondInstance() {
        stubJwtAccount("acc-1", "subject-1");
        UUID id = UUID.randomUUID();
        FxConversion before = conversion(id, "acc-1", ConversionStatus.COMPLETED);
        FxConversion after = conversion(id, "acc-1", ConversionStatus.REVERSED);
        when(conversionService.getConversion(id)).thenReturn(before, after);

        ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.reverseConversion(id, jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals("REVERSED", r.getBody().getData().getStatus());
        org.mockito.InOrder ord = org.mockito.Mockito.inOrder(conversionService);
        ord.verify(conversionService).getConversion(id);
        ord.verify(conversionService).reverseConversion(id);
 ord.verify(conversionService).getConversion(id);
    }

    @Test
    void reverseOtherUsers403AndServiceReverseNeverCalled() {
        stubJwtAccount("acc-other", "subject-1");
        UUID id = UUID.randomUUID();
        when(conversionService.getConversion(id)).thenReturn(conversion(id, "acc-owner", ConversionStatus.COMPLETED));

        ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.reverseConversion(id, jwt);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertEquals("FX_403", r.getBody().getError().getCode());
        assertEquals("Cannot reverse another user's conversion", r.getBody().getError().getMessage());
        verify(conversionService, never()).reverseConversion(any());
    }


 @Test
 void getConversionSubjectFallbackWhenClaimAbsent() {
 stubJwtAccount(null, "acc-owner");
 UUID id = UUID.randomUUID();
 when(conversionService.getConversion(id)).thenReturn(conversion(id, "acc-owner", ConversionStatus.COMPLETED));

 ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.getConversion(id, jwt);

 assertEquals(HttpStatus.OK, r.getStatusCode());
 }

 @Test
 void reverseSubjectFallbackWhenClaimAbsent() {
 stubJwtAccount(null, "acc-owner");
 UUID id = UUID.randomUUID();
 when(conversionService.getConversion(id))
 .thenReturn(conversion(id, "acc-owner", ConversionStatus.COMPLETED),
 conversion(id, "acc-owner", ConversionStatus.REVERSED));

 ResponseEntity<ApiResponse<FxConversionResponse>> r = controller.reverseConversion(id, jwt);

 assertEquals(HttpStatus.OK, r.getStatusCode());
 assertEquals("REVERSED", r.getBody().getData().getStatus());
 verify(conversionService).reverseConversion(id);
 }
    // ---------- exception handlers ----------

    @Test
    void handleFxRateNotFound404Fx404() {
        ResponseEntity<ApiResponse<Object>> r =
                controller.handleFxRateNotFound(new FxRateNotFoundException("USD/XYZ"));

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("FX_404", r.getBody().getError().getCode());
        assertEquals("USD/XYZ", r.getBody().getError().getMessage());
    }

    @Test
    void handleFxConversionNotFound404FxConv404() {
        ResponseEntity<ApiResponse<Object>> r =
                controller.handleFxConversionNotFound(new FxConversionNotFoundException("conv-9"));

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("FX_CONV_404", r.getBody().getError().getCode());
        assertEquals("conv-9", r.getBody().getError().getMessage());
    }
}
