package id.payu.gateway.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.application.service.PaymentMethodService;
import id.payu.gateway.interfaces.dto.ApiResponse;
import jakarta.ws.rs.core.Response;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of PaymentMethodResource (/api/v1/payments/methods).
 *
 * <p>Resource is pure passthrough: it builds PaymentContext from the five
 * query parameters verbatim (nulls included — the service null-guards amount
 * itself) and wraps the service list in ApiResponse.success. The
 * @DefaultValue("IDR") binding is container surface, excluded here.
 * BigDecimal scale caveat: expected context uses the identical scale string
 * because record equals is scale-sensitive.
 */
class PaymentMethodResourceTest {

    private PaymentMethodResource resource;
    private PaymentMethodService service;

    @BeforeEach
    void setUp() {
        resource = new PaymentMethodResource();
        service = mock(PaymentMethodService.class);
        resource.paymentMethodService = service;
    }

    @Test
    void passesAllParametersVerbatimIntoContextAndWrapsListSameInstance() {
        @SuppressWarnings("unchecked")
        List<PaymentMethodService.PaymentMethodInfo> methods = mock(List.class);
        when(service.getAvailableMethods(any())).thenReturn(methods);

        Instant before = Instant.now();
        Response r = resource.getPaymentMethods(
                new BigDecimal("100000.00"), "USD", "VERIFIED", "user-1", "partner-9");
        Instant after = Instant.now();

        assertEquals(200, r.getStatus());
        ArgumentCaptor<PaymentMethodService.PaymentContext> captor =
                ArgumentCaptor.forClass(PaymentMethodService.PaymentContext.class);
        verify(service).getAvailableMethods(captor.capture());
        assertEquals(new PaymentMethodService.PaymentContext(
                new BigDecimal("100000.00"), "USD", "VERIFIED", "user-1", "partner-9"), captor.getValue());
        ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
        assertTrue(envelope.success());
        assertSame(methods, envelope.data());
        assertNull(envelope.error());
        assertTrue(!envelope.timestamp().isBefore(before) && !envelope.timestamp().isAfter(after),
                envelope.timestamp().toString());
    }

    @Test
    void nullParametersPassThroughUnchanged() {
        when(service.getAvailableMethods(any())).thenReturn(List.of());

        Response r = resource.getPaymentMethods(null, null, null, null, null);

        assertEquals(200, r.getStatus());
        ArgumentCaptor<PaymentMethodService.PaymentContext> captor =
                ArgumentCaptor.forClass(PaymentMethodService.PaymentContext.class);
        verify(service).getAvailableMethods(captor.capture());
        assertEquals(new PaymentMethodService.PaymentContext(null, null, null, null, null), captor.getValue());
    }

    @Test
    void serviceExceptionPropagatesSameInstance() {
        RuntimeException boom = new RuntimeException("methods down");
        when(service.getAvailableMethods(any())).thenThrow(boom);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> resource.getPaymentMethods(new BigDecimal("1.00"), "IDR", null, null, null));
        assertSame(boom, thrown);
    }
}
