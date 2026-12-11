package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.partner.application.service.MerchantService;
import id.payu.partner.interfaces.dto.CreateMerchantRequest;
import id.payu.partner.interfaces.dto.CreateQrPaymentRequest;
import id.payu.partner.interfaces.dto.MerchantResponse;
import id.payu.partner.interfaces.dto.QrPaymentResponse;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Plain-instantiation characterization of MerchantController (partner-service).
 *
 * <p>Delta over MerchantControllerConcurrencyIdempotencyTest (MockMvc +
 * IdempotencyInterceptor on generateDynamicQr only — 409-on-different-payload
 * and 10-thread single mutation; stubs use any() and pin no envelope): plain
 * pins here cover exact captors, envelope identity (assertSame sentinels),
 * PageRequest construction/rejection, and the confirmQrPayment inline
 * Jwt-cast identity matrix. Concurrency/interceptor behaviour is NOT claimed.
 * BYPASSED: class @PreAuthorize("hasRole('ADMIN')"), method isAuthenticated()
 * override, @Audited, @Valid, @Idempotent aspect, @RequestParam binding
 * (payerAccountId=null direct call reaches the equals quirk only because
 * binding is bypassed). SecurityContext cleared before AND after each test.
 */
class MerchantControllerTest {

    private MerchantController controller;
    private MerchantService service;

    @BeforeEach
    void setUp() {
        service = mock(MerchantService.class);
        controller = new MerchantController(service);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void setJwtUser(String accountIdClaim, String subject) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value").header("alg", "none")
                .claim("iss", "https://idp.example/payu");
        if (subject != null) {
            builder.subject(subject);
        }
        if (accountIdClaim != null) {
            builder.claim("account_id", accountIdClaim);
        }
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(builder.build()));
    }

    @Test
    void createMerchant201CaptorSameRequestAssertSameDataNoLocation() {
        CreateMerchantRequest request = new CreateMerchantRequest();
        MerchantResponse created = new MerchantResponse();
        when(service.createMerchant(eq(7L), any())).thenReturn(created);

        ResponseEntity<ApiResponse<MerchantResponse>> r = controller.createMerchant(7L, request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertNull(r.getHeaders().getLocation());
        assertTrue(r.getBody().isSuccess());
        assertSame(created, r.getBody().getData());
        ArgumentCaptor<CreateMerchantRequest> captor = ArgumentCaptor.forClass(CreateMerchantRequest.class);
        verify(service).createMerchant(eq(7L), captor.capture());
        assertSame(request, captor.getValue());
    }

    @Test
    void getMerchantForPartnerCaptor() {
        MerchantResponse merchant = new MerchantResponse();
        when(service.getMerchantForPartner(7L, 9L)).thenReturn(merchant);

        ResponseEntity<ApiResponse<MerchantResponse>> r = controller.getMerchant(7L, 9L);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(merchant, r.getBody().getData());
        verify(service).getMerchantForPartner(7L, 9L);
    }

    @Test
    void listByPartnerCaptorPageableFieldsAndAssertSamePage() {
        MerchantResponse merchant = new MerchantResponse();
        Page<MerchantResponse> page = new PageImpl<>(List.of(merchant), PageRequest.of(2, 5), 42L);
        when(service.listByPartner(eq(7L), any(Pageable.class))).thenReturn(page);

        ResponseEntity<ApiResponse<Page<MerchantResponse>>> r = controller.listByPartner(7L, 2, 5);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(page, r.getBody().getData());
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(service).listByPartner(eq(7L), captor.capture());
        Pageable pageable = captor.getValue();
        assertEquals(2, pageable.getPageNumber());
        assertEquals(5, pageable.getPageSize());
        assertEquals(1, pageable.getSort().get().count());
        Sort.Order order = pageable.getSort().get().findFirst().orElseThrow();
        assertEquals("createdAt", order.getProperty());
        assertEquals(Sort.Direction.DESC, order.getDirection());
    }

    @Test
    void listNegativePageIAEBeforeService() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.listByPartner(7L, -1, 5));
        assertTrue(thrown.getMessage().contains("less than"));
        verifyNoInteractions(service);
    }

    @Test
    void listZeroSizeIAEBeforeService() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.listByPartner(7L, 0, 0));
        assertTrue(thrown.getMessage().contains("less than"));
        verifyNoInteractions(service);
    }

    @Test
    void activateCaptor() {
        MerchantResponse merchant = new MerchantResponse();
        when(service.activateMerchantForPartner(7L, 9L)).thenReturn(merchant);

        ResponseEntity<ApiResponse<MerchantResponse>> r = controller.activate(7L, 9L);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(merchant, r.getBody().getData());
        verify(service).activateMerchantForPartner(7L, 9L);
    }

    @Test
    void generateQr201CaptorSameRequest() {
        CreateQrPaymentRequest request = new CreateQrPaymentRequest();
        QrPaymentResponse qr = new QrPaymentResponse();
        when(service.generateDynamicQr(eq(9L), any())).thenReturn(qr);

        ResponseEntity<ApiResponse<QrPaymentResponse>> r = controller.generateQr(9L, request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertNull(r.getHeaders().getLocation());
        assertSame(qr, r.getBody().getData());
        ArgumentCaptor<CreateQrPaymentRequest> captor = ArgumentCaptor.forClass(CreateQrPaymentRequest.class);
        verify(service).generateDynamicQr(eq(9L), captor.capture());
        assertSame(request, captor.getValue());
    }

    @Test
    void getQrPaymentCaptorVerbatim() {
        QrPaymentResponse qr = new QrPaymentResponse();
        when(service.getQrPayment("REF/odd-1_x")).thenReturn(qr);

        ResponseEntity<ApiResponse<QrPaymentResponse>> r = controller.getQrPayment("REF/odd-1_x");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(qr, r.getBody().getData());
        verify(service).getQrPayment("REF/odd-1_x");
    }

    // ---------- confirmQrPayment identity matrix ----------

    @Test
    void confirmClaimMatchProceedsCaptorVerbatim() {
        setJwtUser("acct-A", "acct-A");
        QrPaymentResponse qr = new QrPaymentResponse();
        when(service.confirmQrPayment("ref-1", "acct-A")).thenReturn(qr);

        ResponseEntity<ApiResponse<QrPaymentResponse>> r = controller.confirmQrPayment("ref-1", "acct-A");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(qr, r.getBody().getData());
        verify(service).confirmQrPayment("ref-1", "acct-A");
    }

    @Test
    void confirmClaimWinsOverSubjectCompetingDenied() {
        setJwtUser("acct-A", "acct-B");

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.confirmQrPayment("ref-1", "acct-B"));
        assertEquals("Cannot initiate QR payment for another user's account", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void confirmBlankClaimVerbatimNoSubjectFallbackDenied() {
        setJwtUser("", "acct-B");

        assertThrows(AccessDeniedException.class,
                () -> controller.confirmQrPayment("ref-1", "acct-B"));
        verifyNoInteractions(service);
    }

    @Test
    void confirmBlankClaimPayerBlankProceeds() {
        setJwtUser("", "acct-B");
        QrPaymentResponse qr = new QrPaymentResponse();
        when(service.confirmQrPayment("ref-1", "")).thenReturn(qr);

        ResponseEntity<ApiResponse<QrPaymentResponse>> r = controller.confirmQrPayment("ref-1", "");

        assertSame(qr, r.getBody().getData());
        verify(service).confirmQrPayment("ref-1", "");
    }

    @Test
    void confirmNullClaimSubjectFallbackProceeds() {
        setJwtUser(null, "acct-B");
        QrPaymentResponse qr = new QrPaymentResponse();
        when(service.confirmQrPayment("ref-1", "acct-B")).thenReturn(qr);

        controller.confirmQrPayment("ref-1", "acct-B");

        verify(service).confirmQrPayment("ref-1", "acct-B");
    }

    @Test
    void confirmBothNullPayerNullProceedsQuirk() {
        setJwtUser(null, null);
        QrPaymentResponse qr = new QrPaymentResponse();
        when(service.confirmQrPayment(eq("ref-1"), isNull())).thenReturn(qr);

        ResponseEntity<ApiResponse<QrPaymentResponse>> r = controller.confirmQrPayment("ref-1", null);

        assertSame(qr, r.getBody().getData());
        verify(service).confirmQrPayment(eq("ref-1"), isNull());
    }

    @Test
    void confirmBothNullPayerNonNullDenied() {
        setJwtUser(null, null);

        assertThrows(AccessDeniedException.class,
                () -> controller.confirmQrPayment("ref-1", "someone"));
        verifyNoInteractions(service);
    }

    @Test
    void confirmMismatchDeniedExactMessageBeforeService() {
        setJwtUser("acct-A", "acct-A");

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.confirmQrPayment("ref-1", "acct-other"));
        assertEquals("Cannot initiate QR payment for another user's account", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void confirmNoAuthenticationNPEBeforeService() {
        assertThrows(NullPointerException.class,
                () -> controller.confirmQrPayment("ref-1", "acct-A"));
        verifyNoInteractions(service);
    }

    @Test
    void confirmStringPrincipalClassCastBeforeService() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("acct-A", null));

        assertThrows(ClassCastException.class,
                () -> controller.confirmQrPayment("ref-1", "acct-A"));
        verifyNoInteractions(service);
    }
}
