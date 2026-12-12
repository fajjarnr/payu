package id.payu.gateway.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Characterization of CheckoutService (hosted checkout tokens).
 *
 * <p>State machine: PENDING → PAID (completeCheckout replaces the stored
 * record with a PAID copy); expiry is +24h from creation with two separate
 * Instant.now() calls (createdAt/expiresAt), so expiry assertions are
 * bracketed, never exact-duration. Expired states are unreachable via the
 * public API, hence the narrow reflection seeding of the private sessions
 * map for expired/PAID+expired cases only.
 *
 * <p>Fixed (loop 154): amount validation now guards createCheckoutToken
 * (null -> "amount is required"; <= 0 -> "amount must be positive"; nothing
 * stored on rejection). createCheckoutToken(null request) still NPEs
 * incidentally at the resource log line in prod shape — the RESOURCE guards
 * null requests with a 400 before calling the service.
 */
class CheckoutServiceTest {

    private CheckoutService service;
    private GatewaySchedulerLockService lock;

    @BeforeEach
    void setUp() throws Exception {
        service = new CheckoutService();
        lock = mock(GatewaySchedulerLockService.class);
        Field f = CheckoutService.class.getDeclaredField("schedulerLock");
        f.setAccessible(true);
        f.set(service, lock);
    }

    @SuppressWarnings("unchecked")
    private Map<String, CheckoutService.CheckoutSession> sessions() throws Exception {
        Field f = CheckoutService.class.getDeclaredField("sessions");
        f.setAccessible(true);
        return (Map<String, CheckoutService.CheckoutSession>) f.get(service);
    }

    @Test
    void createTokenNullAmountRejectedAndNothingStored() throws Exception {
        CheckoutService.CreateCheckoutRequest bad = new CheckoutService.CreateCheckoutRequest(
                "partner-1", "order-1", null, "IDR", "Item", "Cust",
                "cust@example.com", "https://cb", "https://redir");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.createCheckoutToken(bad));
        assertEquals("amount is required", ex.getMessage());
        assertTrue(sessions().isEmpty());
    }

    @Test
    void createTokenZeroAndNegativeAmountRejected() throws Exception {
        for (String amount : new String[] {"0", "-1.00"}) {
            CheckoutService.CreateCheckoutRequest bad = new CheckoutService.CreateCheckoutRequest(
                    "partner-1", "order-1", new BigDecimal(amount), "IDR", "Item", "Cust",
                    "cust@example.com", "https://cb", "https://redir");

            IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                    () -> service.createCheckoutToken(bad));
            assertEquals("amount must be positive", ex.getMessage());
        }
        assertTrue(sessions().isEmpty());
    }

    private CheckoutService.CreateCheckoutRequest request(String currency) {
        return new CheckoutService.CreateCheckoutRequest(
                "partner-1", "order-1", new BigDecimal("75000.00"), currency,
                "Item", "Cust", "cust@example.com", "https://cb", "https://redir");
    }

    private CheckoutService.CheckoutSession crafted(String token, String status, Instant expiresAt) {
        Instant now = Instant.now();
        return new CheckoutService.CheckoutSession(
                token, "partner-1", "order-1", new BigDecimal("75000.00"), "IDR",
                "Item", "Cust", "cust@example.com", "https://cb", "https://redir",
                status, null, null, now.minus(2, ChronoUnit.HOURS), expiresAt,
                "https://checkout.payu.fajjjar.my.id/pay/" + token);
    }

    @Test
    void createDefaultsCurrencyAndBracketsExpiry() {
        Instant before = Instant.now();
        CheckoutService.CheckoutSession s = service.createCheckoutToken(request(null));
        Instant after = Instant.now();

        assertTrue(s.token().matches("^snap-[0-9a-f]{24}$"), s.token());
        assertEquals("https://checkout.payu.fajjjar.my.id/pay/" + s.token(), s.checkoutUrl());
        assertEquals("IDR", s.currency());
        assertEquals("PENDING", s.status());
        assertNull(s.paymentMethod());
        assertNull(s.paymentReference());
        assertEquals("partner-1", s.partnerId());
        assertEquals("order-1", s.orderId());
        assertEquals(new BigDecimal("75000.00"), s.amount());
        assertEquals("Item", s.itemName());
        assertEquals("Cust", s.customerName());
        assertEquals("cust@example.com", s.customerEmail());
        assertEquals("https://cb", s.callbackUrl());
        assertEquals("https://redir", s.redirectUrl());
        // Two separate now() calls: bracket each instant independently.
 assertTrue(!s.createdAt().isBefore(before) && !s.createdAt().isAfter(after), s.createdAt().toString());
 assertTrue(!s.expiresAt().isBefore(before.plus(24, ChronoUnit.HOURS))
 && !s.expiresAt().isAfter(after.plus(24, ChronoUnit.HOURS)), s.expiresAt().toString());
        assertTrue(!s.expiresAt().isBefore(s.createdAt().plus(24, ChronoUnit.HOURS)));
    }

    @Test
    void createPreservesExplicitAndEmptyCurrency() {
        assertEquals("USD", service.createCheckoutToken(request("USD")).currency());
        // Only null defaults; empty string is preserved as-is.
        assertEquals("", service.createCheckoutToken(request("")).currency());
    }

    @Test
    void getSessionHitReturnsStoredInstanceMissThrowsExact() {
        CheckoutService.CheckoutSession created = service.createCheckoutToken(request("IDR"));
        assertSame(created, service.getSession(created.token()));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.getSession("snap-unknown"));
        assertEquals("Checkout session not found: snap-unknown", ex.getMessage());
    }

    @Test
    void completeTransitionsToPaidPreservingFieldsAndOriginalUntouched() {
        CheckoutService.CheckoutSession created = service.createCheckoutToken(request("IDR"));

        CheckoutService.CheckoutSession paid = service.completeCheckout(created.token(), "QRIS", "ref-1");

        assertNotSame(created, paid);
        assertEquals("PAID", paid.status());
        assertEquals("QRIS", paid.paymentMethod());
        assertEquals("ref-1", paid.paymentReference());
        assertEquals(created.token(), paid.token());
        assertEquals(created.partnerId(), paid.partnerId());
        assertEquals(created.orderId(), paid.orderId());
        assertEquals(created.amount(), paid.amount());
        assertEquals(created.currency(), paid.currency());
        assertEquals(created.createdAt(), paid.createdAt());
        assertEquals(created.expiresAt(), paid.expiresAt());
        assertEquals(created.checkoutUrl(), paid.checkoutUrl());
 assertEquals(created.itemName(), paid.itemName());
 assertEquals(created.customerName(), paid.customerName());
 assertEquals(created.customerEmail(), paid.customerEmail());
 assertEquals(created.callbackUrl(), paid.callbackUrl());
 assertEquals(created.redirectUrl(), paid.redirectUrl());
        // Stored copy replaced; original record untouched.
        assertSame(paid, service.getSession(created.token()));
        assertEquals("PENDING", created.status());
    }

    @Test
    void completeAcceptsNullPaymentMethodAndReferenceAsIs() {
        CheckoutService.CheckoutSession created = service.createCheckoutToken(request("IDR"));

        CheckoutService.CheckoutSession paid = service.completeCheckout(created.token(), null, null);

        assertEquals("PAID", paid.status());
        assertNull(paid.paymentMethod());
        assertNull(paid.paymentReference());
    }

    @Test
    void doubleCompleteThrowsNotPendingExact() {
        CheckoutService.CheckoutSession created = service.createCheckoutToken(request("IDR"));
        service.completeCheckout(created.token(), "VA", "ref-1");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.completeCheckout(created.token(), "VA", "ref-1"));
        assertEquals("Checkout session is not pending: PAID", ex.getMessage());
    }

    @Test
    void completeUnknownThrowsNotFoundExact() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.completeCheckout("snap-unknown", "QRIS", "ref-1"));
        assertEquals("Checkout session not found: snap-unknown", ex.getMessage());
    }

    @Test
    void completeExpiredPendingSeededThrowsExpiredAndStaysPending() throws Exception {
        CheckoutService.CheckoutSession expired = crafted("snap-expired", "PENDING",
                Instant.now().minus(1, ChronoUnit.HOURS));
        sessions().put(expired.token(), expired);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.completeCheckout("snap-expired", "QRIS", "ref-1"));
        assertEquals("Checkout session has expired", ex.getMessage());
        assertSame(expired, service.getSession("snap-expired"));
        assertEquals("PENDING", service.getSession("snap-expired").status());
    }

    @Test
    void completePaidAndExpiredReportsNotPendingFirst() throws Exception {
        // Precedence pin: the not-pending check (line 101) beats expiry (line 104).
        CheckoutService.CheckoutSession paidExpired = crafted("snap-paid-expired", "PAID",
                Instant.now().minus(1, ChronoUnit.HOURS));
        sessions().put(paidExpired.token(), paidExpired);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.completeCheckout("snap-paid-expired", "QRIS", "ref-1"));
        assertEquals("Checkout session is not pending: PAID", ex.getMessage());
    }

    @Test
    void cleanupLockDeniedKeepsExpiredSessions() throws Exception {
        when(lock.tryAcquire(any(), any())).thenReturn(false);
        CheckoutService.CheckoutSession expired = crafted("snap-expired", "PENDING",
                Instant.now().minus(1, ChronoUnit.HOURS));
        sessions().put(expired.token(), expired);

        service.cleanupExpiredSessions();

        verify(lock).tryAcquire(eq("gateway-checkout-cleanupExpiredSessions"), eq(Duration.ofMinutes(5)));
        assertSame(expired, service.getSession("snap-expired"));
    }

    @Test
    void cleanupLockGrantedRemovesOnlyExpired() throws Exception {
        when(lock.tryAcquire(any(), any())).thenReturn(true);
        CheckoutService.CheckoutSession expired = crafted("snap-expired", "PENDING",
                Instant.now().minus(1, ChronoUnit.HOURS));
        CheckoutService.CheckoutSession fresh = crafted("snap-fresh", "PENDING",
                Instant.now().plus(1, ChronoUnit.HOURS));
        Map<String, CheckoutService.CheckoutSession> map = sessions();
        map.put(expired.token(), expired);
        map.put(fresh.token(), fresh);

        service.cleanupExpiredSessions();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.getSession("snap-expired"));
        assertEquals("Checkout session not found: snap-expired", ex.getMessage());
        assertSame(fresh, service.getSession("snap-fresh"));
    }

    @Test
    void createdSessionIsStoredForLaterLookup() throws Exception {
        CheckoutService.CheckoutSession created = service.createCheckoutToken(request("IDR"));

        assertEquals(1, sessions().size());
        assertSame(created, sessions().get(created.token()));
        assertTrue(sessions() instanceof ConcurrentHashMap);
    }
}
