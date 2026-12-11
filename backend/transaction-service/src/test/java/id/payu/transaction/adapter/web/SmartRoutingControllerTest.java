package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.transaction.domain.model.Money;
import id.payu.transaction.domain.model.TransferMethod;
import id.payu.transaction.domain.model.TransferRoute;
import id.payu.transaction.domain.port.in.SmartRoutingUseCase;
import id.payu.transaction.interfaces.dto.RouteRecommendationResponse;
import id.payu.transaction.interfaces.dto.TransferRouteResponse;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of SmartRoutingController
 * (transaction-service). No prior controller test exists (service layer is
 * covered by SmartRoutingServiceTest).
 *
 * <p>Raw ResponseEntity bodies (NO envelope, no BaseController). Every
 * endpoint builds Money.of(amount, currency) FIRST — null amount IAE is
 * pinned per site (four separate copies; HTTP-unreachable since amount is a
 * required @RequestParam, so direct-call characterization only). Negative
 * amounts pass Money.of (no positivity check) and reach the useCase.
 * findBest/findFastest/recommend map eligible=LITERAL true; getAllRoutes
 * computes per-element eligibility via route.isEligibleFor(money) and calls
 * the no-arg port (bankCode dead there). Money equality is compareTo-based
 * with scale-4 normalization, so captors compare via Money not raw amounts.
 * BYPASSED: @PreAuthorize, @RequestParam defaults/binding.
 */
class SmartRoutingControllerTest {

    private SmartRoutingController controller;
    private SmartRoutingUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = mock(SmartRoutingUseCase.class);
        controller = new SmartRoutingController(useCase);
    }

    private void assertRoute(TransferRouteResponse r, TransferMethod method, String display,
                             String feePlain, String estimated, String minPlain, String maxPlain,
                             boolean eligible) {
        assertEquals(method, r.getMethod());
        assertEquals(display, r.getMethodDisplay());
        assertEquals(0, new BigDecimal(feePlain).compareTo(r.getFee()));
        assertEquals("IDR", r.getCurrency());
        assertEquals(estimated, r.getEstimatedTime());
        assertEquals(0, new BigDecimal(minPlain).compareTo(r.getMinAmount()));
        assertEquals(0, new BigDecimal(maxPlain).compareTo(r.getMaxAmount()));
        assertEquals(eligible, r.isEligible());
    }

    private void assertNullAmountIAE(Runnable call) {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, call::run);
        assertTrue(thrown.getMessage().contains("cannot be null"));
        verifyNoInteractions(useCase);
    }

    @Test
    void bestRoutesCaptorMoneyBankLiteralEligibleTrue() {
        Money money = Money.of(new BigDecimal("100000.00"), "IDR");
        when(useCase.findBestRoutes(eq(money), eq("BCA")))
                .thenReturn(List.of(TransferRoute.rtgs(), TransferRoute.biFast()));

        ResponseEntity<List<TransferRouteResponse>> r =
                controller.findBestRoutes(new BigDecimal("100000.00"), "IDR", "BCA");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().size());
        // rtgs is NOT eligible for 100k (min 100M) yet flag must be literal true
        assertRoute(r.getBody().get(0), TransferMethod.RTGS, "RTGS (High Value)", "25000", "5 minutes",
                "100000000", "10000000000", true);
        assertRoute(r.getBody().get(1), TransferMethod.BI_FAST, "BI-FAST (Real-time)", "2500", "30 seconds",
                "1", "50000000", true);
        verify(useCase).findBestRoutes(eq(money), eq("BCA"));
    }

    @Test
    void bestRoutesNullBankCodePassthrough() {
        Money money = Money.of(new BigDecimal("5000"), "IDR");
        when(useCase.findBestRoutes(eq(money), isNull())).thenReturn(List.of());

        ResponseEntity<List<TransferRouteResponse>> r =
                controller.findBestRoutes(new BigDecimal("5000"), "IDR", null);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(0, r.getBody().size());
        verify(useCase).findBestRoutes(eq(money), isNull());
    }

    @Test
    void bestRoutesNegativeAmountPassthroughNoPositivityCheck() {
        Money money = Money.of(new BigDecimal("-5000"), "IDR");
        when(useCase.findBestRoutes(eq(money), any())).thenReturn(List.of());

        ResponseEntity<List<TransferRouteResponse>> r =
                controller.findBestRoutes(new BigDecimal("-5000"), "IDR", "BCA");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(useCase).findBestRoutes(eq(money), eq("BCA"));
    }

    @Test
    void fastestTwinCaptorAndMapping() {
        Money money = Money.of(new BigDecimal("100000.00"), "IDR");
        when(useCase.findFastestRoutes(eq(money), eq("BRI"))).thenReturn(List.of(TransferRoute.rtgs()));

        ResponseEntity<List<TransferRouteResponse>> r =
                controller.findFastestRoutes(new BigDecimal("100000.00"), "IDR", "BRI");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        // rtgs ineligible at 100k (min 100M): eligible=true proves the LITERAL true copy
        assertRoute(r.getBody().get(0), TransferMethod.RTGS, "RTGS (High Value)", "25000", "5 minutes",
                "100000000", "10000000000", true);
        verify(useCase).findFastestRoutes(eq(money), eq("BRI"));
    }

    @Test
    void recommendNull204RawEmpty() {
        Money money = Money.of(new BigDecimal("100000.00"), "IDR");
        when(useCase.getRecommendedRoute(eq(money), eq("BCA"))).thenReturn(null);

        ResponseEntity<RouteRecommendationResponse> r =
                controller.getRecommendedRoute(new BigDecimal("100000.00"), "IDR", "BCA");

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        assertNull(r.getBody());
        verify(useCase).getRecommendedRoute(eq(money), eq("BCA"));
    }

    @Test
    void recommendMappingAllFieldsTotalCostDistinctFromFee() {
        Money money = Money.of(new BigDecimal("100000.00"), "IDR");
        SmartRoutingUseCase.RouteRecommendation rec = new SmartRoutingUseCase.RouteRecommendation(
                TransferRoute.rtgs(), "cheapest and fastest",
                Money.of(new BigDecimal("102500.00"), "IDR"), "30 seconds (est)");
        when(useCase.getRecommendedRoute(eq(money), eq("MANDIRI"))).thenReturn(rec);

        ResponseEntity<RouteRecommendationResponse> r =
                controller.getRecommendedRoute(new BigDecimal("100000.00"), "IDR", "MANDIRI");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        RouteRecommendationResponse body = r.getBody();
        // rtgs ineligible at 100k: eligible=true proves the LITERAL true copy in recommend
        assertRoute(body.getRoute(), TransferMethod.RTGS, "RTGS (High Value)", "25000", "5 minutes",
                "100000000", "10000000000", true);
        assertEquals("cheapest and fastest", body.getReason());
        assertEquals(0, new BigDecimal("102500.00").compareTo(body.getTotalCost()));
        assertEquals("IDR", body.getCurrency());
        assertEquals("30 seconds (est)", body.getEstimatedTime());
    }

    @Test
    void getAllEligibilityPerElementBankCodeDead() {
        when(useCase.getAllRoutes()).thenReturn(
                List.of(TransferRoute.biFast(), TransferRoute.rtgs(), TransferRoute.skn()));

        ResponseEntity<List<TransferRouteResponse>> r =
                controller.getAllRoutes(new BigDecimal("100000"), "IDR", "BCA");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(3, r.getBody().size());
        assertTrue(r.getBody().get(0).isEligible(), "biFast in range");
        assertTrue(!r.getBody().get(1).isEligible(), "rtgs min 100M not eligible");
        assertTrue(r.getBody().get(2).isEligible(), "skn in range");
        verify(useCase).getAllRoutes();
    }

    @Test
    void getAllCurrencyMismatchIneligible() {
        when(useCase.getAllRoutes()).thenReturn(List.of(TransferRoute.biFast()));

        ResponseEntity<List<TransferRouteResponse>> r =
                controller.getAllRoutes(new BigDecimal("100000"), "USD", null);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(!r.getBody().get(0).isEligible());
    }

    @Test
    void nullAmountIAEFindBestBeforeUseCase() {
        assertNullAmountIAE(() -> controller.findBestRoutes(null, "IDR", "BCA"));
    }

    @Test
    void nullAmountIAEFindFastestBeforeUseCase() {
        assertNullAmountIAE(() -> controller.findFastestRoutes(null, "IDR", "BCA"));
    }

    @Test
    void nullAmountIAERecommendBeforeUseCase() {
        assertNullAmountIAE(() -> controller.getRecommendedRoute(null, "IDR", "BCA"));
    }

    @Test
    void nullAmountIAEGetAllBeforeUseCase() {
        assertNullAmountIAE(() -> controller.getAllRoutes(null, "IDR", "BCA"));
    }
}
