package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.partner.application.service.PaymentLinkService;
import id.payu.partner.interfaces.dto.PaymentLinkResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of PublicPaymentLinkController
 * (partner-service). No prior test exists.
 *
 * <p>confirmPayment validation order is pinned as-is: PAY_001 (method
 * null/blank) before PAY_002 (reference null/blank) before PAY_003 whitelist
 * (toUpperCase() with NO Locale — observed behavior holds under the test JVM
 * default locale; a Turkish default locale would uppercase "qris" to a
 * dotted-I form and reject it; no locale-independent acceptance is claimed).
 * No trimming anywhere: guards use isBlank only, whitelist check uppercases
 * without trimming, and accepted values reach the service with ORIGINAL
 * casing/padding verbatim. BYPASSED: @Audited, @Idempotent aspect,
 * @RequestParam binding (nulls reachable only via direct call).
 */
class PublicPaymentLinkControllerTest {

    private PublicPaymentLinkController controller;
    private PaymentLinkService service;

    @BeforeEach
    void setUp() {
        service = mock(PaymentLinkService.class);
        controller = new PublicPaymentLinkController(service);
    }

    private void assertError(ResponseEntity<ApiResponse<PaymentLinkResponse>> r, String code, String message) {
        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertFalse(r.getBody().isSuccess());
        assertNull(r.getBody().getData());
        assertEquals(code, r.getBody().getError().getCode());
        assertEquals(message, r.getBody().getError().getMessage());
    }

    @Test
    void getBySlugVerbatimOk() {
        PaymentLinkResponse link = new PaymentLinkResponse();
        when(service.getBySlug("slug-odd_1")).thenReturn(link);

        ResponseEntity<ApiResponse<PaymentLinkResponse>> r = controller.getBySlug("slug-odd_1");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(link, r.getBody().getData());
        verify(service).getBySlug("slug-odd_1");
    }

    @Test
    void confirmNullMethodPAY001BeforeService() {
        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", null, "ref-1");

        assertError(r, "PAY_001", "paymentMethod is required");
        verifyNoInteractions(service);
    }

    @Test
    void confirmBlankMethodPAY001Whitespace() {
        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", "  ", "ref-1");

        assertError(r, "PAY_001", "paymentMethod is required");
        verifyNoInteractions(service);
    }

    @Test
    void confirmBothBlankPAY001WinsOrder() {
        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", "", "");

        assertError(r, "PAY_001", "paymentMethod is required");
        verifyNoInteractions(service);
    }

    @Test
    void confirmBlankReferencePAY002OrderBeforeWhitelist() {
        // unknown method + blank reference: PAY_002 must win (reference checked first)
        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", "bitcoin", " ");

        assertError(r, "PAY_002", "paymentReference is required");
        verifyNoInteractions(service);
    }

    @Test
    void confirmNullReferencePAY002() {
        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", "QRIS", null);

        assertError(r, "PAY_002", "paymentReference is required");
        verifyNoInteractions(service);
    }

    @Test
    void confirmUnknownMethodPAY003RawCaseInMessage() {
        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", "bitcoin", "ref-1");

        assertError(r, "PAY_003", "Unknown paymentMethod: bitcoin");
        verifyNoInteractions(service);
    }

    @Test
    void confirmPaddedValidMethodNoTrimPAY003() {
        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", " QRIS ", "ref-1");

        assertError(r, "PAY_003", "Unknown paymentMethod:  QRIS ");
        verifyNoInteractions(service);
    }

    @Test
    void confirmPaddedReferenceVerbatimToService() {
        PaymentLinkResponse link = new PaymentLinkResponse();
        when(service.confirmPayment("slug-1", "QRIS", " ref-pad ")).thenReturn(link);

        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", "QRIS", " ref-pad ");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(link, r.getBody().getData());
        verify(service).confirmPayment("slug-1", "QRIS", " ref-pad ");
    }

    @Test
    void confirmLowercaseQrisProceedsOriginalCaseVerbatim() {
        PaymentLinkResponse link = new PaymentLinkResponse();
        when(service.confirmPayment("slug-1", "qris", "ref-1")).thenReturn(link);

        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", "qris", "ref-1");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(link, r.getBody().getData());
        verify(service).confirmPayment("slug-1", "qris", "ref-1");
    }

    @Test
    void confirmAllSixAcceptedMethodsProceedVerbatim() {
        for (String method : new String[]{"BANK_TRANSFER", "VA", "QRIS", "EWALLET", "CREDIT_CARD", "DEBIT_CARD"}) {
            PaymentLinkResponse link = new PaymentLinkResponse();
            when(service.confirmPayment(eq("slug-1"), eq(method), eq("ref-1"))).thenReturn(link);

            ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                    controller.confirmPayment("slug-1", method, "ref-1");

            assertEquals(HttpStatus.OK, r.getStatusCode(), method);
            assertSame(link, r.getBody().getData(), method);
            verify(service).confirmPayment("slug-1", method, "ref-1");
        }
    }

    @Test
    void confirmMixedCaseProceedsVerbatim() {
        PaymentLinkResponse link = new PaymentLinkResponse();
        when(service.confirmPayment("slug-1", "Ewallet", "ref-9")).thenReturn(link);

        ResponseEntity<ApiResponse<PaymentLinkResponse>> r =
                controller.confirmPayment("slug-1", "Ewallet", "ref-9");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(link, r.getBody().getData());
        verify(service).confirmPayment("slug-1", "Ewallet", "ref-9");
    }
}
