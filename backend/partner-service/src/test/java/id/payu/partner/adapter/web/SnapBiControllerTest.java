package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.partner.application.service.PartnerService;
import id.payu.partner.adapter.persistence.entity.PartnerEntity;
import id.payu.partner.domain.PartnerStatus;
import id.payu.partner.application.service.SnapBiPaymentService;
import id.payu.partner.application.service.SnapBiSignatureService;
import id.payu.partner.application.service.SnapBiTokenService;
import id.payu.partner.interfaces.dto.snap.PaymentResponse;
import id.payu.partner.interfaces.dto.snap.PaymentStatusResponse;
import id.payu.partner.interfaces.dto.snap.RefundResponse;
import id.payu.partner.interfaces.dto.snap.PaymentRequest;
import id.payu.partner.interfaces.dto.snap.RefundRequest;
import id.payu.partner.interfaces.dto.snap.TokenResponse;
import id.payu.partner.interfaces.dto.snap.SnapErrorResponse;
import id.payu.security.multitenancy.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Characterization of SnapBiController (partner-service).
 *
 * <p>Plain instantiation with manual mocks and a REAL ObjectMapper (parse
 * branches need genuine JSON behavior). Bypassed (not claimed): @Idempotent,
 * @Valid, header binding requirements (a null X-TIMESTAMP NPEs in the plain
 * harness but never reaches the controller via MVC), security filters.
 *
 * <p>Pinned chain order per endpoint: timestamp window (±300s) FIRST, then
 * bearer/client resolution, partner lookup, TenantContext.setTenantId, HMAC
 * signature over the raw body and signedEndpoint (context-path stripped),
 * JSON parse, service delegation. Divergences pinned as-is: token endpoint
 * splits unknown-client (4012502) vs inactive (4012503) while bearer
 * endpoints collapse both into 4012507; the status endpoint's
 * signature-exception message is "Invalid Request" vs "Invalid Request
 * Body" elsewhere; refund-v1.0 rejects blank originalReferenceNo AFTER
 * parsing. The unused X-EXTERNAL-ID header on createPayment is declared
 * here (sole occurrence is the parameter) — pin-as-is, no ticket.
 */
class SnapBiControllerTest {

    private SnapBiController controller;
    private PartnerService partnerService;
    private SnapBiSignatureService signatureService;
    private SnapBiTokenService tokenService;
    private SnapBiPaymentService paymentService;

    private static final Long PARTNER_ID = 1001L;
    private static final String SECRET = "secret-1";
    private static final String SIGNATURE = "sig-abc";
    private static final String TOKEN_BODY = "{\"grantType\":\"client_credentials\"}";
    private static final String PAYMENT_BODY =
            "{\"partnerReferenceNo\":\"REF-PAY-1\",\"amount\":{\"value\":750000.00,\"currency\":\"IDR\"},"
                    + "\"beneficiaryAccountNo\":\"1234567890\",\"beneficiaryBankCode\":\"014\","
                    + "\"sourceAccountNo\":\"9876543210\"}";
    private static final String REFUND_BODY =
            "{\"partnerRefundNo\":\"RFD-1\",\"amount\":{\"value\":100000.00,\"currency\":\"IDR\"},"
                    + "\"reason\":\"wrong amount\"}";
    private static final String REFUND_V10_BODY =
            "{\"originalReferenceNo\":\"ORIG-1\",\"partnerReferenceNo\":\"RFD-2\","
                    + "\"amount\":{\"value\":100000.00,\"currency\":\"IDR\"},\"reason\":\"duplicate\"}";

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        partnerService = mock(PartnerService.class);
        signatureService = mock(SnapBiSignatureService.class);
        tokenService = mock(SnapBiTokenService.class);
        paymentService = mock(SnapBiPaymentService.class);
        controller = new SnapBiController(partnerService, signatureService, tokenService,
                paymentService, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private PartnerEntity partner(PartnerStatus status) {
        PartnerEntity partner = new PartnerEntity();
        partner.setId(PARTNER_ID);
        partner.setClientId("key-B");
        partner.setClientSecret(SECRET);
        partner.setName("TokoBapak");
        partner.setStatus(status);
        partner.setTenantId("tenant-77");
        return partner;
    }

    private String nowTs() {
        return OffsetDateTime.now().toString();
    }

    private String staleTs(long secondsAgo) {
        return OffsetDateTime.now().minusSeconds(secondsAgo).toString();
    }

    private HttpServletRequest request(String uri, String contextPath) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn(uri);
        when(request.getContextPath()).thenReturn(contextPath);
        return request;
    }

    private void assertError(ResponseEntity<?> r, HttpStatus status, String code, String message) {
        assertEquals(status, r.getStatusCode());
        assertEquals(MediaType.APPLICATION_JSON, r.getHeaders().getContentType());
        SnapErrorResponse error = (SnapErrorResponse) r.getBody();
        assertEquals(code, error.getResponseCode());
        assertEquals(message, error.getResponseMessage());
    }

    private void assertTenantUnset() {
        assertFalse(TenantContext.isSet());
        assertEquals("default", TenantContext.getTenantId());
    }

    private void stubValidBearerChain() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignature(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(true);
    }

    // ---------- timestamp gate (representative: token endpoint) ----------

    @Test
    void tokenStaleTimestamp4002508AllCollaboratorsUntouched() {
        ResponseEntity<?> r = controller.getAccessToken("key-A", staleTs(310), SIGNATURE, TOKEN_BODY,
                request("/v1/partner/auth/token", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002508", "Invalid or expired timestamp");
        verifyNoInteractions(partnerService, signatureService, tokenService, paymentService);
        assertTenantUnset();
    }

    @Test
    void tokenGarbageTimestamp4002508() {
        ResponseEntity<?> r = controller.getAccessToken("key-A", "not-a-time", SIGNATURE, TOKEN_BODY,
                request("/v1/partner/auth/token", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002508", "Invalid or expired timestamp");
        verifyNoInteractions(partnerService, signatureService, tokenService, paymentService);
        assertTenantUnset();
    }

    @Test
    void tokenNullTimestampNpesUncaughtPlainHarnessOnly() {
        // OffsetDateTime.parse(null) NPEs; only DateTimeParseException is caught.
        // Via MVC a missing required header never reaches the controller.
        assertThrows(NullPointerException.class, () -> controller.getAccessToken(
                "key-A", null, SIGNATURE, TOKEN_BODY, request("/v1/partner/auth/token", "")));
        verifyNoInteractions(partnerService, signatureService, tokenService, paymentService);
    }

    // ---------- token endpoint ----------

    @Test
    void tokenHappyFullChainPartnerClientIdWinsOverHeaderKey() {
        when(partnerService.findByClientIdForAuth("key-A"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignatureWithClientKey(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(true);
        when(tokenService.generateAccessToken("key-B", PARTNER_ID.toString(), "TokoBapak"))
                .thenReturn("tok-1");
        String ts = nowTs();

        ResponseEntity<?> r = controller.getAccessToken("key-A", ts, SIGNATURE, TOKEN_BODY,
                request("/v1/partner/auth/token", ""));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        TokenResponse body = (TokenResponse) r.getBody();
        assertEquals("tok-1", body.accessToken);
        assertEquals("Bearer", body.tokenType);
        assertEquals("900", body.expiresIn);
        verify(signatureService).validateSignatureWithClientKey(
                eq(SECRET), eq("POST"), eq("/v1/partner/auth/token"), eq(ts), eq(TOKEN_BODY), eq(SIGNATURE));
        verify(tokenService).generateAccessToken("key-B", PARTNER_ID.toString(), "TokoBapak");
        assertEquals("tenant-77", TenantContext.getTenantId());
    }

    @Test
    void tokenUnknownClient4012502SignatureNever() {
        when(partnerService.findByClientIdForAuth("ghost")).thenReturn(Optional.empty());

        ResponseEntity<?> r = controller.getAccessToken("ghost", nowTs(), SIGNATURE, TOKEN_BODY,
                request("/v1/partner/auth/token", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012502", "Invalid Client Key");
        verify(signatureService, never()).validateSignatureWithClientKey(any(), any(), any(), any(), any(), any());
        assertTenantUnset();
    }

    @Test
    void tokenInactivePartner4012503() {
        when(partnerService.findByClientIdForAuth("key-A"))
                .thenReturn(Optional.of(partner(PartnerStatus.PENDING_APPROVAL)));

        ResponseEntity<?> r = controller.getAccessToken("key-A", nowTs(), SIGNATURE, TOKEN_BODY,
                request("/v1/partner/auth/token", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012503", "PartnerEntity is inactive");
        verify(signatureService, never()).validateSignatureWithClientKey(any(), any(), any(), any(), any(), any());
        assertTenantUnset();
    }

    @Test
    void tokenSignatureFalse4012504TenantAlreadySet() {
        when(partnerService.findByClientIdForAuth("key-A"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignatureWithClientKey(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(false);

        ResponseEntity<?> r = controller.getAccessToken("key-A", nowTs(), SIGNATURE, TOKEN_BODY,
                request("/v1/partner/auth/token", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012504", "Invalid Signature");
        assertEquals("tenant-77", TenantContext.getTenantId());
        verify(tokenService, never()).generateAccessToken(any(), any(), any());
    }

    @Test
    void tokenSignatureThrows4002501InvalidRequestBody() {
        when(partnerService.findByClientIdForAuth("key-A"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        doThrow(new RuntimeException("crypto boom")).when(signatureService)
                .validateSignatureWithClientKey(any(), any(), any(), any(), any(), any());

        ResponseEntity<?> r = controller.getAccessToken("key-A", nowTs(), SIGNATURE, TOKEN_BODY,
                request("/v1/partner/auth/token", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002501", "Invalid Request Body");
    }

    @Test
    void tokenMalformedJson4002501AfterValidSignature() {
        when(partnerService.findByClientIdForAuth("key-A"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignatureWithClientKey(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(true);

        ResponseEntity<?> r = controller.getAccessToken("key-A", nowTs(), SIGNATURE, "{not-json",
                request("/v1/partner/auth/token", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002501", "Invalid Request Body");
        verify(tokenService, never()).generateAccessToken(any(), any(), any());
    }

    @Test
    void tokenContextPathStrippedFromSignedEndpoint() {
        when(partnerService.findByClientIdForAuth("key-A"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignatureWithClientKey(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(true);
        when(tokenService.generateAccessToken(any(), any(), any())).thenReturn("tok-1");

        controller.getAccessToken("key-A", nowTs(), SIGNATURE, TOKEN_BODY,
                request("/api/v1/partner/auth/token", "/api"));

        ArgumentCaptor<String> endpoint = ArgumentCaptor.forClass(String.class);
        verify(signatureService).validateSignatureWithClientKey(anyString(), anyString(), endpoint.capture(),
                anyString(), anyString(), anyString());
        assertEquals("/v1/partner/auth/token", endpoint.getValue());
    }

    @Test
    void tokenNonPrefixContextKeepsFullUri() {
        when(partnerService.findByClientIdForAuth("key-A"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignatureWithClientKey(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(true);
        when(tokenService.generateAccessToken(any(), any(), any())).thenReturn("tok-1");

        controller.getAccessToken("key-A", nowTs(), SIGNATURE, TOKEN_BODY,
                request("/v1/partner/auth/token", "/other"));

        ArgumentCaptor<String> endpoint = ArgumentCaptor.forClass(String.class);
        verify(signatureService).validateSignatureWithClientKey(anyString(), anyString(), endpoint.capture(),
                anyString(), anyString(), anyString());
        assertEquals("/v1/partner/auth/token", endpoint.getValue());
    }

    // ---------- bearer chain (representative: createPayment) ----------

    @Test
    void paymentHappyFullChainCaptorAndSameBodyInstance() {
        stubValidBearerChain();
        PaymentResponse serviceResponse = mock(PaymentResponse.class);
        when(paymentService.createPayment(any(), any())).thenReturn(serviceResponse);
        String ts = nowTs();

        ResponseEntity<?> r = controller.createPayment("Bearer tok-x", "ext-1", ts, SIGNATURE, PAYMENT_BODY,
                request("/v1/partner/payments", ""));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(serviceResponse, r.getBody());
        verify(signatureService).validateSignature(eq(SECRET), eq("POST"), eq("/v1/partner/payments"),
                eq("tok-x"), eq(PAYMENT_BODY), eq(ts), eq(SIGNATURE));
        ArgumentCaptor<PaymentRequest> captor = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(paymentService).createPayment(eq(PARTNER_ID.toString()), captor.capture());
        PaymentRequest parsed = captor.getValue();
        assertEquals("REF-PAY-1", parsed.partnerReferenceNo);
        assertEquals(0, new BigDecimal("750000.00").compareTo(parsed.amount.value));
        assertEquals("IDR", parsed.amount.currency);
        assertEquals("1234567890", parsed.beneficiaryAccountNo);
        assertEquals("014", parsed.beneficiaryBankCode);
        assertEquals("9876543210", parsed.sourceAccountNo);
        assertEquals("tenant-77", TenantContext.getTenantId());
    }

    @Test
    void paymentAuthorizationVariants4012505() {
        for (String header : new String[] {null, "Basic abc", "Bearer", "bearer tok-x"}) {
            ResponseEntity<?> r = controller.createPayment(header, "ext-1", nowTs(), SIGNATURE, PAYMENT_BODY,
                    request("/v1/partner/payments", ""));
            assertError(r, HttpStatus.UNAUTHORIZED, "4012505", "Missing or Invalid Authorization Header");
        }
        verify(tokenService, never()).getClientIdFromToken(any());
        verifyNoInteractions(partnerService, signatureService, paymentService);
    }

    @Test
    void paymentBadToken4012506() {
        when(tokenService.getClientIdFromToken("tok-bad")).thenReturn(null);

        ResponseEntity<?> r = controller.createPayment("Bearer tok-bad", "ext-1", nowTs(), SIGNATURE,
                PAYMENT_BODY, request("/v1/partner/payments", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012506", "Invalid or Expired Token");
        verifyNoInteractions(partnerService, signatureService, paymentService);
    }

    @Test
    void paymentPartnerMissingAndInactiveBoth4012507() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B")).thenReturn(Optional.empty());

        ResponseEntity<?> missing = controller.createPayment("Bearer tok-x", "e", nowTs(), SIGNATURE,
                PAYMENT_BODY, request("/v1/partner/payments", ""));
        assertError(missing, HttpStatus.UNAUTHORIZED, "4012507", "PartnerEntity not found or inactive");

        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.PENDING_APPROVAL)));
        ResponseEntity<?> inactive = controller.createPayment("Bearer tok-x", "e", nowTs(), SIGNATURE,
                PAYMENT_BODY, request("/v1/partner/payments", ""));
        assertError(inactive, HttpStatus.UNAUTHORIZED, "4012507", "PartnerEntity not found or inactive");
        assertTenantUnset();
    }

    @Test
    void paymentSignatureFalse4012504() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignature(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(false);

        ResponseEntity<?> r = controller.createPayment("Bearer tok-x", "e", nowTs(), SIGNATURE, PAYMENT_BODY,
                request("/v1/partner/payments", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012504", "Invalid Signature");
        verify(paymentService, never()).createPayment(any(), any());
    }

    @Test
    void paymentSignatureThrows4002501() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        doThrow(new RuntimeException("crypto boom")).when(signatureService)
                .validateSignature(any(), any(), any(), any(), any(), any(), any());
        String ts = nowTs();

        ResponseEntity<?> r = controller.createPayment("Bearer tok-x", "e", ts, SIGNATURE, PAYMENT_BODY,
                request("/v1/partner/payments", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002501", "Invalid Request Body");
        verify(signatureService).validateSignature(eq(SECRET), eq("POST"), eq("/v1/partner/payments"),
                eq("tok-x"), eq(PAYMENT_BODY), eq(ts), eq(SIGNATURE));
    }

    @Test
    void paymentMalformedJson4002501PaymentNever() {
        stubValidBearerChain();

        ResponseEntity<?> r = controller.createPayment("Bearer tok-x", "e", nowTs(), SIGNATURE, "{bad-json",
                request("/v1/partner/payments", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002501", "Invalid Request Body");
        verify(paymentService, never()).createPayment(any(), any());
    }

    // ---------- payment status ----------

    @Test
    void statusHappyGetEmptyBodySignatureAndSameInstance() {
        stubValidBearerChain();
        PaymentStatusResponse serviceResponse = mock(PaymentStatusResponse.class);
        when(paymentService.getPaymentStatus(PARTNER_ID.toString(), "REF-9")).thenReturn(serviceResponse);
        String ts = nowTs();

        ResponseEntity<?> r = controller.getPaymentStatus("Bearer tok-x", ts, SIGNATURE, "REF-9",
                request("/v1/partner/payments/REF-9", ""));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(serviceResponse, r.getBody());
        verify(signatureService).validateSignature(eq(SECRET), eq("GET"), eq("/v1/partner/payments/REF-9"),
                eq("tok-x"), eq(""), eq(ts), eq(SIGNATURE));
        verify(paymentService).getPaymentStatus(PARTNER_ID.toString(), "REF-9");
    }

    @Test
    void statusSignatureThrowsMessageIsInvalidRequestNotBody() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        doThrow(new RuntimeException("crypto boom")).when(signatureService)
                .validateSignature(any(), any(), any(), any(), any(), any(), any());

        ResponseEntity<?> r = controller.getPaymentStatus("Bearer tok-x", nowTs(), SIGNATURE, "REF-9",
                request("/v1/partner/payments/REF-9", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002501", "Invalid Request");
        verify(paymentService, never()).getPaymentStatus(any(), any());
    }

    // ---------- refunds ----------

    @Test
    void refundLegacyHappyCaptor() {
        stubValidBearerChain();
        RefundResponse serviceResponse = mock(RefundResponse.class);
        when(paymentService.createRefund(any(), any(), any())).thenReturn(serviceResponse);

        String ts = nowTs();
        ResponseEntity<?> r = controller.createRefund("Bearer tok-x", ts, SIGNATURE, "REF-9", REFUND_BODY,
                request("/v1/partner/payments/REF-9/refund", ""));
        verify(signatureService).validateSignature(eq(SECRET), eq("POST"),
                eq("/v1/partner/payments/REF-9/refund"), eq("tok-x"), eq(REFUND_BODY), eq(ts), eq(SIGNATURE));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(serviceResponse, r.getBody());
        ArgumentCaptor<RefundRequest> captor = ArgumentCaptor.forClass(RefundRequest.class);
        verify(paymentService).createRefund(eq(PARTNER_ID.toString()), eq("REF-9"), captor.capture());
        assertEquals("RFD-1", captor.getValue().partnerRefundNo);
        assertEquals(0, new BigDecimal("100000.00").compareTo(captor.getValue().amount.value));
        assertEquals("IDR", captor.getValue().amount.currency);
        assertEquals("wrong amount", captor.getValue().reason);
    }

    @Test
    void refundMalformedJson4002501PaymentNever() {
        stubValidBearerChain();

        ResponseEntity<?> r = controller.createRefund("Bearer tok-x", nowTs(), SIGNATURE, "REF-9", "{bad",
                request("/v1/partner/payments/REF-9/refund", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002501", "Invalid Request Body");
        verify(paymentService, never()).createRefund(any(), any(), any());
    }

    @Test
    void refundV10HappyToLegacyMappingAndOriginalArg() {
        stubValidBearerChain();
        RefundResponse serviceResponse = mock(RefundResponse.class);
        when(paymentService.createRefund(any(), any(), any())).thenReturn(serviceResponse);

        String ts = nowTs();
        ResponseEntity<?> r = controller.createRefundV10("Bearer tok-x", ts, SIGNATURE, REFUND_V10_BODY,
                request("/v1.0/transfer-va/refund", ""));
        verify(signatureService).validateSignature(eq(SECRET), eq("POST"), eq("/v1.0/transfer-va/refund"),
                eq("tok-x"), eq(REFUND_V10_BODY), eq(ts), eq(SIGNATURE));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(serviceResponse, r.getBody());
        ArgumentCaptor<RefundRequest> captor = ArgumentCaptor.forClass(RefundRequest.class);
        // originalReferenceNo is the separate 2nd argument; legacy.partnerRefundNo comes from partnerReferenceNo
        verify(paymentService).createRefund(eq(PARTNER_ID.toString()), eq("ORIG-1"), captor.capture());
        assertEquals("RFD-2", captor.getValue().partnerRefundNo);
        assertEquals(0, new BigDecimal("100000.00").compareTo(captor.getValue().amount.value));
        assertEquals("IDR", captor.getValue().amount.currency);
        assertEquals("duplicate", captor.getValue().reason);
    }

    @Test
    void refundV10BlankOriginalReference4002501ExactMessage() {
        stubValidBearerChain();
        String blankBody = REFUND_V10_BODY.replace("\"ORIG-1\"", "\"  \"");

        ResponseEntity<?> blank = controller.createRefundV10("Bearer tok-x", nowTs(), SIGNATURE, blankBody,
                request("/v1.0/transfer-va/refund", ""));
        assertError(blank, HttpStatus.BAD_REQUEST, "4002501", "originalReferenceNo is required");

        String missingBody = REFUND_V10_BODY.replace("\"originalReferenceNo\":\"ORIG-1\",", "");
        ResponseEntity<?> missing = controller.createRefundV10("Bearer tok-x", nowTs(), SIGNATURE, missingBody,
                request("/v1.0/transfer-va/refund", ""));
        assertError(missing, HttpStatus.BAD_REQUEST, "4002501", "originalReferenceNo is required");

        verify(paymentService, never()).createRefund(any(), any(), any());
    }

    // ---------- per-endpoint ordering + signature branch pins (audit loop 114) ----------

    @Test
    void paymentStaleTimestampPrecedesAuthHeaderCheck() {
        ResponseEntity<?> r = controller.createPayment(null, "ext-1", staleTs(310), SIGNATURE, PAYMENT_BODY,
                request("/v1/partner/payments", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002508", "Invalid or expired timestamp");
        verifyNoInteractions(partnerService, signatureService, tokenService, paymentService);
        assertTenantUnset();
    }

    @Test
    void statusStaleTimestamp4002508Untouched() {
        ResponseEntity<?> r = controller.getPaymentStatus("Bearer tok-x", staleTs(310), SIGNATURE, "REF-9",
                request("/v1/partner/payments/REF-9", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002508", "Invalid or expired timestamp");
        verifyNoInteractions(partnerService, signatureService, tokenService, paymentService);
        assertTenantUnset();
    }

    @Test
    void refundStaleTimestamp4002508Untouched() {
        ResponseEntity<?> r = controller.createRefund("Bearer tok-x", staleTs(310), SIGNATURE, "REF-9", REFUND_BODY,
                request("/v1/partner/payments/REF-9/refund", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002508", "Invalid or expired timestamp");
        verifyNoInteractions(partnerService, signatureService, tokenService, paymentService);
        assertTenantUnset();
    }

    @Test
    void refundV10StaleTimestamp4002508Untouched() {
        ResponseEntity<?> r = controller.createRefundV10("Bearer tok-x", staleTs(310), SIGNATURE, REFUND_V10_BODY,
                request("/v1.0/transfer-va/refund", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002508", "Invalid or expired timestamp");
        verifyNoInteractions(partnerService, signatureService, tokenService, paymentService);
        assertTenantUnset();
    }

    @Test
    void tokenMalformedBodyWithBadSignatureYields4012504SignaturePrecedesParse() {
        when(partnerService.findByClientIdForAuth("key-A"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignatureWithClientKey(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(false);

        ResponseEntity<?> r = controller.getAccessToken("key-A", nowTs(), SIGNATURE, "{not-json",
                request("/v1/partner/auth/token", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012504", "Invalid Signature");
        verify(tokenService, never()).generateAccessToken(any(), any(), any());
    }

    @Test
    void paymentMalformedBodyWithBadSignatureYields4012504() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignature(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(false);

        ResponseEntity<?> r = controller.createPayment("Bearer tok-x", "e", nowTs(), SIGNATURE, "{bad-json",
                request("/v1/partner/payments", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012504", "Invalid Signature");
        verify(paymentService, never()).createPayment(any(), any());
    }

    @Test
    void statusSignatureFalse4012504() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignature(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(false);

        ResponseEntity<?> r = controller.getPaymentStatus("Bearer tok-x", nowTs(), SIGNATURE, "REF-9",
                request("/v1/partner/payments/REF-9", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012504", "Invalid Signature");
        verify(paymentService, never()).getPaymentStatus(any(), any());
    }

    @Test
    void refundSignatureFalse4012504() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        when(signatureService.validateSignature(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(false);

        ResponseEntity<?> r = controller.createRefund("Bearer tok-x", nowTs(), SIGNATURE, "REF-9", REFUND_BODY,
                request("/v1/partner/payments/REF-9/refund", ""));

        assertError(r, HttpStatus.UNAUTHORIZED, "4012504", "Invalid Signature");
        verify(paymentService, never()).createRefund(any(), any(), any());
    }

    @Test
    void refundV10SignatureThrows4002501() {
        when(tokenService.getClientIdFromToken("tok-x")).thenReturn("key-B");
        when(partnerService.findByClientIdForAuth("key-B"))
                .thenReturn(Optional.of(partner(PartnerStatus.ACTIVE)));
        doThrow(new RuntimeException("crypto boom")).when(signatureService)
                .validateSignature(any(), any(), any(), any(), any(), any(), any());

        ResponseEntity<?> r = controller.createRefundV10("Bearer tok-x", nowTs(), SIGNATURE, REFUND_V10_BODY,
                request("/v1.0/transfer-va/refund", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002501", "Invalid Request Body");
        verify(paymentService, never()).createRefund(any(), any(), any());
    }

    @Test
    void refundV10MalformedJson4002501PaymentNever() {
        stubValidBearerChain();

        ResponseEntity<?> r = controller.createRefundV10("Bearer tok-x", nowTs(), SIGNATURE, "{bad",
                request("/v1.0/transfer-va/refund", ""));

        assertError(r, HttpStatus.BAD_REQUEST, "4002501", "Invalid Request Body");
        verify(paymentService, never()).createRefund(any(), any(), any());
    }
}
