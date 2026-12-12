package id.payu.gateway.adapter.web;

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
import static org.mockito.Mockito.when;

import id.payu.gateway.application.service.CheckoutService;
import id.payu.gateway.application.service.PaymentMethodService;
import id.payu.gateway.interfaces.dto.ApiError;
import id.payu.gateway.interfaces.dto.ApiResponse;
import jakarta.ws.rs.core.Response;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of CheckoutResource (/api/v1/checkout).
 *
 * <p>No media-type assertions: none of the builders call .type() (the
 * @Produces applies only in-container). Fixed (loop 154):
 * CHECKOUT-PAGE-AMOUNT-NPE-001 (create validates amount; page guards null
 * amount -> 404 HTML) and CHECKOUT-PAYLOAD-NULL-001 (null payload -> same
 * exact 400 branch, loop 149). The 400-branch ApiError carries a literal
 * null timestamp (constructed directly, not via ApiError.of) — asserted null.
 */
class CheckoutResourceTest {

    private CheckoutResource resource;
    private CheckoutService checkoutService;
    private PaymentMethodService paymentMethodService;

    @BeforeEach
    void setUp() {
        resource = new CheckoutResource();
        checkoutService = mock(CheckoutService.class);
        paymentMethodService = mock(PaymentMethodService.class);
        resource.checkoutService = checkoutService;
        resource.paymentMethodService = paymentMethodService;
    }

    private CheckoutService.CheckoutSession session(String token, String itemName, BigDecimal amount) {
        Instant now = Instant.now();
        return new CheckoutService.CheckoutSession(
                token, "partner-1", "order-1", amount, "IDR", itemName,
                "Cust", "cust@example.com", "https://cb", "https://redir",
                "PENDING", null, null, now, now.plusSeconds(3600),
                "https://checkout.payu.fajjjar.my.id/pay/" + token);
    }

    private static void assertBracketed(Instant ts, Instant before, Instant after) {
        assertTrue(ts != null && !ts.isBefore(before) && !ts.isAfter(after), String.valueOf(ts));
    }

    // ---------- create ----------

    @Test
    void createReturns201SuccessEnvelopeWithSameSessionAndRequest() {
        CheckoutService.CheckoutSession session = session("snap-1", "Item", new BigDecimal("10.00"));
        CheckoutService.CreateCheckoutRequest request = new CheckoutService.CreateCheckoutRequest(
                "partner-1", "order-1", new BigDecimal("10.00"), "IDR", "Item", "Cust",
                "c@e.com", "https://cb", "https://redir");
        when(checkoutService.createCheckoutToken(any())).thenReturn(session);

        Instant before = Instant.now();
        Response r = resource.createCheckoutToken(request);
        Instant after = Instant.now();

        assertEquals(201, r.getStatus());
        ArgumentCaptor<CheckoutService.CreateCheckoutRequest> captor =
                ArgumentCaptor.forClass(CheckoutService.CreateCheckoutRequest.class);
        verify(checkoutService).createCheckoutToken(captor.capture());
        assertSame(request, captor.getValue());
        ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
        assertTrue(envelope.success());
        assertSame(session, envelope.data());
        assertNull(envelope.error());
        assertNull(envelope.correlationId());
        assertBracketed(envelope.timestamp(), before, after);
    }

    // ---------- get session ----------

    @Test
    void getSessionBuildsContextAndWrapsSessionPlusMethods() {
        CheckoutService.CheckoutSession session = session("snap-1", "Item", new BigDecimal("75000.00"));
        List<PaymentMethodService.PaymentMethodInfo> methods = List.of(
                mock(PaymentMethodService.PaymentMethodInfo.class));
        when(checkoutService.getSession("snap-1")).thenReturn(session);
        when(paymentMethodService.getAvailableMethods(any())).thenReturn(methods);

        Response r = resource.getCheckoutSession("snap-1");

        assertEquals(200, r.getStatus());
        ArgumentCaptor<PaymentMethodService.PaymentContext> captor =
                ArgumentCaptor.forClass(PaymentMethodService.PaymentContext.class);
        verify(paymentMethodService).getAvailableMethods(captor.capture());
        assertEquals(new PaymentMethodService.PaymentContext(
                new BigDecimal("75000.00"), "IDR", null, null, "partner-1"), captor.getValue());
        ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
        assertTrue(envelope.success());
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) envelope.data();
        assertSame(session, data.get("session"));
        assertSame(methods, data.get("paymentMethods"));
        assertEquals(2, data.size());
    }

    @Test
    void getSessionUnknownPropagatesIllegalArgumentUnchanged() {
        IllegalArgumentException boom = new IllegalArgumentException("Checkout session not found: snap-x");
        when(checkoutService.getSession("snap-x")).thenThrow(boom);

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resource.getCheckoutSession("snap-x"));
        assertSame(boom, thrown);
    }

    // ---------- complete ----------

    @Test
    void completeNullPayload400ExactErrorAndServiceNeverCalled() {
        // CHECKOUT-PAYLOAD-NULL-001 fixed: null payload takes the same exact
        // 400 branch as a missing paymentMethod (no NPE at payload.get).
        Response r = resource.completeCheckout("snap-1", null);

        assertEquals(400, r.getStatus());
        ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
        assertFalse(envelope.success());
        assertNull(envelope.data());
        assertNull(envelope.correlationId());
        ApiError error = envelope.error();
        assertEquals("BAD_REQUEST", error.error());
        assertEquals("paymentMethod is required", error.message());
        assertNull(error.path());
        assertEquals(400, error.status());
        assertNull(error.timestamp());
        assertNull(error.correlationId());
        assertNull(error.requestId());
        verify(checkoutService, never()).completeCheckout(any(), any(), any());
    }

    @Test
    void completeMissingOrBlankPaymentMethod400ExactErrorAndServiceNeverCalled() {
        Instant before = Instant.now();
        Response missing = resource.completeCheckout("snap-1", Map.of("paymentReference", "r1"));
        Instant after = Instant.now();

        assertEquals(400, missing.getStatus());
        ApiResponse<?> envelope = (ApiResponse<?>) missing.getEntity();
        assertFalse(envelope.success());
        assertNull(envelope.data());
        assertNull(envelope.correlationId());
        ApiError error = envelope.error();
        assertEquals("BAD_REQUEST", error.error());
        assertEquals("paymentMethod is required", error.message());
        assertNull(error.path());
        assertEquals(400, error.status());
        assertNull(error.timestamp());
        assertNull(error.correlationId());
        assertNull(error.requestId());
        assertBracketed(envelope.timestamp(), before, after);

        Response blank = resource.completeCheckout("snap-1", Map.of("paymentMethod", "  "));
        assertEquals(400, blank.getStatus());
        verify(checkoutService, never()).completeCheckout(any(), any(), any());
    }

    @Test
    void completeHappyPassesMethodAndReferenceAndWrapsCompleted() {
        CheckoutService.CheckoutSession completed = session("snap-1", "Item", new BigDecimal("10.00"));
        when(checkoutService.completeCheckout(eq("snap-1"), eq("QRIS"), eq("ref-1"))).thenReturn(completed);

        Response r = resource.completeCheckout("snap-1",
                Map.of("paymentMethod", "QRIS", "paymentReference", "ref-1"));

        assertEquals(200, r.getStatus());
        ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
        assertTrue(envelope.success());
        assertSame(completed, envelope.data());
    }

    @Test
    void completeMissingReferencePassesNullThrough() {
        CheckoutService.CheckoutSession completed = session("snap-1", "Item", new BigDecimal("10.00"));
        when(checkoutService.completeCheckout(eq("snap-1"), eq("VA"), eq(null))).thenReturn(completed);

        Response r = resource.completeCheckout("snap-1", Map.of("paymentMethod", "VA"));

        assertEquals(200, r.getStatus());
        verify(checkoutService).completeCheckout("snap-1", "VA", null);
    }

    // ---------- page ----------

    @Test
    void checkoutPageRendersItemAmountCurrencyOrderAndSinglePercentWidth() {
        when(checkoutService.getSession("snap-1"))
                .thenReturn(session("snap-1", "Coffee Beans", new BigDecimal("75000.00")));

        Response r = resource.checkoutPage("snap-1");

        assertEquals(200, r.getStatus());
        String html = (String) r.getEntity();
        assertTrue(html.contains("Coffee Beans"), html);
        assertTrue(html.contains("IDR 75000.00"), html);
        assertTrue(html.contains("Order: order-1"), html);
        assertTrue(html.contains("width: 100%"), html);
        assertTrue(!html.contains("%%"), html);
        assertTrue(html.contains("<h2>PayU Checkout</h2>"), html);
    }

    @Test
    void checkoutPageItemNameNullFallsBackToOrderIdTwice() {
        when(checkoutService.getSession("snap-1"))
                .thenReturn(session("snap-1", null, new BigDecimal("10.00")));

        Response r = resource.checkoutPage("snap-1");

        String html = (String) r.getEntity();
        long occurrences = html.split("order-1", -1).length - 1;
        assertEquals(2, occurrences, html);
    }

    @Test
    void checkoutPageUnknownToken404ExactHtml() {
        when(checkoutService.getSession("snap-x"))
                .thenThrow(new IllegalArgumentException("Checkout session not found: snap-x"));

        Response r = resource.checkoutPage("snap-x");

        assertEquals(404, r.getStatus());
        assertEquals("<html><body><h2>Checkout not found</h2></body></html>", r.getEntity());
    }

    @Test
    void checkoutPageOtherRuntimeExceptionPropagatesUncaught() {
        IllegalStateException boom = new IllegalStateException("store down");
        when(checkoutService.getSession("snap-1")).thenThrow(boom);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> resource.checkoutPage("snap-1"));
        assertSame(boom, thrown);
    }

    @Test
    void checkoutPageNullAmountReturns404Html() {
        // CHECKOUT-PAGE-AMOUNT-NPE-001 fixed: explicit null-amount check
        // before formatting returns the same 404 HTML as unknown tokens.
        when(checkoutService.getSession("snap-1")).thenReturn(session("snap-1", "Item", null));

        Response r = resource.checkoutPage("snap-1");

        assertEquals(404, r.getStatus());
        assertEquals("<html><body><h2>Checkout not found</h2></body></html>", r.getEntity());
    }

    @Test
    void createNullRequest400ExactErrorAndServiceNeverCalled() {
        Response r = resource.createCheckoutToken(null);

        assertEquals(400, r.getStatus());
        ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
        assertFalse(envelope.success());
        assertNull(envelope.data());
        ApiError error = envelope.error();
        assertEquals("BAD_REQUEST", error.error());
        assertEquals("request is required", error.message());
        assertEquals(400, error.status());
        assertNull(error.timestamp());
        verify(checkoutService, never()).createCheckoutToken(any());
    }

    @Test
    void createInvalidAmount400WithServiceMessage() {
        when(checkoutService.createCheckoutToken(any()))
                .thenThrow(new IllegalArgumentException("amount is required"));
        CheckoutService.CreateCheckoutRequest request = new CheckoutService.CreateCheckoutRequest(
                "partner-1", "order-1", null, "IDR", "Item", "Cust",
                "cust@example.com", "https://cb", "https://redir");

        Response r = resource.createCheckoutToken(request);

        assertEquals(400, r.getStatus());
        ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
        assertEquals("amount is required", envelope.error().message());
        assertEquals("BAD_REQUEST", envelope.error().error());
        assertNull(envelope.error().timestamp());
    }
}
