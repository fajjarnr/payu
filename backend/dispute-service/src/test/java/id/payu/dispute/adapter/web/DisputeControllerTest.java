package id.payu.dispute.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.dispute.domain.model.Dispute;
import id.payu.dispute.domain.model.DisputeEvidence;
import id.payu.dispute.domain.model.DisputeResolutionType;
import id.payu.dispute.domain.model.DisputeStatus;
import id.payu.dispute.domain.port.in.DisputeUseCase;
import id.payu.dispute.interfaces.dto.AddEvidenceRequest;
import id.payu.dispute.interfaces.dto.DisputeListResponse;
import id.payu.dispute.interfaces.dto.DisputeResponse;
import id.payu.dispute.interfaces.dto.EscalateDisputeRequest;
import id.payu.dispute.interfaces.dto.OpenDisputeRequest;
import id.payu.dispute.interfaces.dto.RejectDisputeRequest;
import id.payu.dispute.interfaces.dto.ResolveDisputeRequest;
import id.payu.dispute.interfaces.dto.StartInvestigationRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Characterization of DisputeController (dispute-service) body logic.
 *
 * <p>MockMvc role coverage lives in DisputeControllerSecurityTest; this plain
 * class pins only the delta it cannot observe (raw empty bodies, never()
 * proofs, exact captors, identity derivation) plus the uncovered operational
 * branches. Identity arrives as an Authentication parameter: operational
 * authorities (incl. lowercase plain names — body-logic only, @PreAuthorize
 * bypassed, HTTP reachability of lowercase forms NOT claimed) short-circuit
 * authenticatedCustomerId entirely; otherwise customer identity is
 * account_id claim (blank falls to subject) or token name for non-Jwt
 * principals, parsed with RuntimeException wrapped as
 * AccessDeniedException("Authenticated customer identity is invalid").
 * A null Authentication NPEs inside isOperational (direct-call only;
 * @CurrentSecurityContext makes it HTTP-unreachable). Null evidenceList /
 * null status NPE pins are fixture-reachable only (domain create() sets
 * both) and labeled as such.
 */
class DisputeControllerTest {

    private DisputeController controller;
    private DisputeUseCase useCase;

    private static final UUID DISPUTE_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID TRANSACTION_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final UUID AUTH_UUID = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");
    private static final UUID SUBJECT_UUID = UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed");
    private static final UUID REQUEST_CUSTOMER = UUID.fromString("2a2a2a2a-2222-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        useCase = mock(DisputeUseCase.class);
        controller = new DisputeController(useCase);
    }

    private Jwt jwt(String subject, String accountIdClaim) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value")
                .header("alg", "none")
                .claim("iss", "https://idp.example/payu");
        if (subject != null) {
            builder.subject(subject);
        }
        if (accountIdClaim != null) {
            builder.claim("account_id", accountIdClaim);
        }
        return builder.build();
    }

    private Authentication operationalAuth(String authority, String subject) {
        return new JwtAuthenticationToken(jwt(subject, null),
                List.of(new SimpleGrantedAuthority(authority)));
    }

    private Authentication userJwtAuth(String subject, String accountIdClaim) {
        return new JwtAuthenticationToken(jwt(subject, accountIdClaim),
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private Dispute disputeFixture() {
        DisputeEvidence e1 = DisputeEvidence.builder()
                .id(UUID.fromString("4d4d4d4d-4444-4abc-9def-0123456789ab"))
                .fileName("receipt.pdf")
                .fileUrl("https://files.example/receipt.pdf")
                .uploadedBy("customer-1")
                .uploadedAt(Instant.parse("2026-03-01T10:00:00Z"))
                .build();
        DisputeEvidence e2 = DisputeEvidence.builder()
                .id(UUID.fromString("5e5e5e5e-5555-4abc-9def-0123456789ab"))
                .fileName("photo.jpg")
                .fileUrl("https://files.example/photo.jpg")
                .uploadedBy("customer-2")
                .uploadedAt(Instant.parse("2026-03-01T11:00:00Z"))
                .build();
        return Dispute.builder()
                .id(DISPUTE_ID)
                .transactionId(TRANSACTION_ID)
                .customerId(AUTH_UUID)
                .merchantId(UUID.fromString("6f6f6f6f-6666-4abc-9def-0123456789ab"))
                .disputedAmount(new BigDecimal("250000.00"))
                .currency("IDR")
                .reason("double charged")
                .status(DisputeStatus.INVESTIGATING)
                .investigationId("inv-77")
                .resolutionType(DisputeResolutionType.REFUND_CUSTOMER)
                .resolution("full refund issued")
                .rejectionReason("rej-reason")
                .escalationReason("esc-reason")
                .openedAt(Instant.parse("2026-03-01T08:00:00Z"))
                .investigationStartedAt(Instant.parse("2026-03-01T09:00:00Z"))
                .resolvedAt(Instant.parse("2026-03-02T09:00:00Z"))
                .rejectedAt(Instant.parse("2026-03-03T09:00:00Z"))
                .escalatedAt(Instant.parse("2026-03-04T09:00:00Z"))
                .evidenceList(List.of(e1, e2))
                .build();
    }

    private void assertDisputeMapping(DisputeResponse r) {
        assertEquals(DISPUTE_ID, r.getId());
        assertEquals(TRANSACTION_ID, r.getTransactionId());
        assertEquals(AUTH_UUID, r.getCustomerId());
        assertEquals(UUID.fromString("6f6f6f6f-6666-4abc-9def-0123456789ab"), r.getMerchantId());
        assertEquals(new BigDecimal("250000.00"), r.getDisputedAmount());
        assertEquals("IDR", r.getCurrency());
        assertEquals("double charged", r.getReason());
        assertEquals("INVESTIGATING", r.getStatus());
        assertEquals("inv-77", r.getInvestigationId());
        assertEquals("REFUND_CUSTOMER", r.getResolutionType());
        assertEquals("full refund issued", r.getResolution());
        assertEquals("rej-reason", r.getRejectionReason());
        assertEquals("esc-reason", r.getEscalationReason());
        assertEquals(Instant.parse("2026-03-01T08:00:00Z"), r.getOpenedAt());
        assertEquals(Instant.parse("2026-03-01T09:00:00Z"), r.getInvestigationStartedAt());
        assertEquals(Instant.parse("2026-03-02T09:00:00Z"), r.getResolvedAt());
        assertEquals(Instant.parse("2026-03-03T09:00:00Z"), r.getRejectedAt());
        assertEquals(Instant.parse("2026-03-04T09:00:00Z"), r.getEscalatedAt());
        assertEquals(2, r.getEvidenceList().size());
        assertEquals(UUID.fromString("4d4d4d4d-4444-4abc-9def-0123456789ab"), r.getEvidenceList().get(0).getId());
        assertEquals("receipt.pdf", r.getEvidenceList().get(0).getFileName());
        assertEquals("https://files.example/receipt.pdf", r.getEvidenceList().get(0).getFileUrl());
        assertEquals("customer-1", r.getEvidenceList().get(0).getUploadedBy());
        assertEquals(Instant.parse("2026-03-01T10:00:00Z"), r.getEvidenceList().get(0).getUploadedAt());
        assertEquals(UUID.fromString("5e5e5e5e-5555-4abc-9def-0123456789ab"), r.getEvidenceList().get(1).getId());
        assertEquals("photo.jpg", r.getEvidenceList().get(1).getFileName());
        assertEquals("https://files.example/photo.jpg", r.getEvidenceList().get(1).getFileUrl());
        assertEquals("customer-2", r.getEvidenceList().get(1).getUploadedBy());
        assertEquals(Instant.parse("2026-03-01T11:00:00Z"), r.getEvidenceList().get(1).getUploadedAt());
    }

    private OpenDisputeRequest openRequest() {
        OpenDisputeRequest request = new OpenDisputeRequest();
        request.setTransactionId(TRANSACTION_ID);
        request.setCustomerId(REQUEST_CUSTOMER);
        request.setMerchantId(UUID.fromString("6f6f6f6f-6666-4abc-9def-0123456789ab"));
        request.setDisputedAmount(new BigDecimal("250000.00"));
        request.setCurrency("IDR");
        request.setReason("double charged");
        return request;
    }

    // ---------- identity derivation ----------

    @Test
    void openOperationalGarbageIdentityShortCircuitsToRequestCustomer() {
        Authentication ops = operationalAuth("ROLE_ADMIN", "not-a-uuid");
        when(useCase.openDispute(any(), any(), any(), any(), any(), any())).thenReturn(disputeFixture());

        ResponseEntity<DisputeResponse> r = controller.openDispute(openRequest(), ops);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertNull(r.getHeaders().getLocation());
        assertDisputeMapping(r.getBody());
        verify(useCase).openDispute(eq(TRANSACTION_ID), eq(REQUEST_CUSTOMER), any(), any(), any(), any());
    }

    @Test
    void openOperationalLowercaseAuthorityBodyLogicOnly() {
        Authentication ops = operationalAuth("admin", "whoever");
        when(useCase.openDispute(any(), any(), any(), any(), any(), any())).thenReturn(disputeFixture());

        controller.openDispute(openRequest(), ops);

        verify(useCase).openDispute(any(), eq(REQUEST_CUSTOMER), any(), any(), any(), any());
    }

    @Test
    void openUserIgnoresRequestCustomerClaimWinsOverSubject() {
        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), AUTH_UUID.toString());
        when(useCase.openDispute(any(), any(), any(), any(), any(), any())).thenReturn(disputeFixture());

        controller.openDispute(openRequest(), user);

        verify(useCase).openDispute(any(), eq(AUTH_UUID), any(), any(), any(), any());
    }

    @Test
    void openUserBlankClaimFallsToSubject() {
        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), " ");
        when(useCase.openDispute(any(), any(), any(), any(), any(), any())).thenReturn(disputeFixture());

        controller.openDispute(openRequest(), user);

        verify(useCase).openDispute(any(), eq(SUBJECT_UUID), any(), any(), any(), any());
    }

    @Test
    void openUserGarbageClaimWrapsAccessDeniedCauseIAE() {
        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), "garbage-not-uuid");

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.openDispute(openRequest(), user));
        assertEquals("Authenticated customer identity is invalid", thrown.getMessage());
        assertEquals(IllegalArgumentException.class, thrown.getCause().getClass());
        verifyNoInteractions(useCase);
    }

    @Test
    void openUserBothNullWrapsAccessDeniedCauseNPE() {
        Authentication user = userJwtAuth(null, null);

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.openDispute(openRequest(), user));
        assertEquals("Authenticated customer identity is invalid", thrown.getMessage());
        assertEquals(NullPointerException.class, thrown.getCause().getClass());
        verifyNoInteractions(useCase);
    }

    @Test
    void openNonJwtPrincipalNameUsedAndGarbageWrapped() {
        Authentication named = new UsernamePasswordAuthenticationToken(
                AUTH_UUID.toString(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        when(useCase.openDispute(any(), any(), any(), any(), any(), any())).thenReturn(disputeFixture());
        controller.openDispute(openRequest(), named);
        verify(useCase).openDispute(any(), eq(AUTH_UUID), any(), any(), any(), any());

        Authentication garbage = new UsernamePasswordAuthenticationToken(
                "not-a-uuid", null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        assertThrows(AccessDeniedException.class, () -> controller.openDispute(openRequest(), garbage));
    }

    @Test
    void openNullAuthenticationNpesInsideIsOperational() {
        assertThrows(NullPointerException.class, () -> controller.openDispute(openRequest(), null));
        verifyNoInteractions(useCase);
    }

    @Test
    void openCaptorSixArgsExact() {
        Authentication ops = operationalAuth("ROLE_BACKOFFICE", "ops-subject");
        when(useCase.openDispute(any(), any(), any(), any(), any(), any())).thenReturn(disputeFixture());

        controller.openDispute(openRequest(), ops);

        verify(useCase).openDispute(eq(TRANSACTION_ID), eq(REQUEST_CUSTOMER),
                eq(UUID.fromString("6f6f6f6f-6666-4abc-9def-0123456789ab")),
                eq(new BigDecimal("250000.00")), eq("IDR"), eq("double charged"));
    }

    // ---------- lifecycle captors ----------

    @Test
    void investigateCaptor() {
        StartInvestigationRequest request = new StartInvestigationRequest();
        request.setInvestigationId("inv-99");
        when(useCase.startInvestigation(DISPUTE_ID, "inv-99")).thenReturn(disputeFixture());

        ResponseEntity<DisputeResponse> r = controller.startInvestigation(DISPUTE_ID, request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertDisputeMapping(r.getBody());
        verify(useCase).startInvestigation(DISPUTE_ID, "inv-99");
    }

    @Test
    void resolveHappyCaptorEnumParsed() {
        ResolveDisputeRequest request = new ResolveDisputeRequest();
        request.setResolutionType("REFUND_CUSTOMER");
        request.setResolution("full refund issued");
        when(useCase.resolveDispute(DISPUTE_ID, DisputeResolutionType.REFUND_CUSTOMER, "full refund issued"))
                .thenReturn(disputeFixture());

        ResponseEntity<DisputeResponse> r = controller.resolveDispute(DISPUTE_ID, request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(useCase).resolveDispute(DISPUTE_ID, DisputeResolutionType.REFUND_CUSTOMER, "full refund issued");
    }

    @Test
    void resolveInvalidAndNullTypeFailBeforeUseCase() {
        ResolveDisputeRequest invalid = new ResolveDisputeRequest();
        invalid.setResolutionType("bogus");
        assertThrows(IllegalArgumentException.class, () -> controller.resolveDispute(DISPUTE_ID, invalid));

        ResolveDisputeRequest nullType = new ResolveDisputeRequest();
        nullType.setResolutionType(null);
        assertThrows(NullPointerException.class, () -> controller.resolveDispute(DISPUTE_ID, nullType));

        ResolveDisputeRequest lowercase = new ResolveDisputeRequest();
        lowercase.setResolutionType("refund_customer");
        assertThrows(IllegalArgumentException.class, () -> controller.resolveDispute(DISPUTE_ID, lowercase));

        verifyNoInteractions(useCase);
    }

    @Test
    void rejectAndEscalateCaptors() {
        RejectDisputeRequest reject = new RejectDisputeRequest();
        reject.setRejectionReason("insufficient evidence");
        when(useCase.rejectDispute(DISPUTE_ID, "insufficient evidence")).thenReturn(disputeFixture());
        controller.rejectDispute(DISPUTE_ID, reject);
        verify(useCase).rejectDispute(DISPUTE_ID, "insufficient evidence");

        EscalateDisputeRequest escalate = new EscalateDisputeRequest();
        escalate.setEscalationReason("complex case");
        when(useCase.escalateDispute(DISPUTE_ID, "complex case")).thenReturn(disputeFixture());
        controller.escalateDispute(DISPUTE_ID, escalate);
        verify(useCase).escalateDispute(DISPUTE_ID, "complex case");
    }

    // ---------- evidence ----------

    private AddEvidenceRequest evidenceRequest() {
        AddEvidenceRequest request = new AddEvidenceRequest();
        request.setFileName("receipt.pdf");
        request.setFileUrl("https://files.example/receipt.pdf");
        request.setUploadedBy("uploader-from-request");
        return request;
    }

    @Test
    void addEvidenceNonOpPresentProceedsUploadedByFromRequest() {
        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), AUTH_UUID.toString());
        when(useCase.getDisputeForCustomer(DISPUTE_ID, AUTH_UUID)).thenReturn(Optional.of(disputeFixture()));
        when(useCase.addEvidence(any(), any(), any(), any())).thenReturn(disputeFixture());

        ResponseEntity<DisputeResponse> r = controller.addEvidence(DISPUTE_ID, evidenceRequest(), user);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(useCase).addEvidence(DISPUTE_ID, "receipt.pdf",
                "https://files.example/receipt.pdf", "uploader-from-request");
    }

    @Test
    void addEvidenceNonOpEmptyRaw404AddNever() {
        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), AUTH_UUID.toString());
        when(useCase.getDisputeForCustomer(DISPUTE_ID, AUTH_UUID)).thenReturn(Optional.empty());

        ResponseEntity<DisputeResponse> r = controller.addEvidence(DISPUTE_ID, evidenceRequest(), user);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertNull(r.getBody());
        verify(useCase, never()).addEvidence(any(), any(), any(), any());
    }

    @Test
    void addEvidenceOperationalGarbageIdentitySkipsOwnershipFetch() {
        Authentication ops = operationalAuth("ROLE_DISPUTE_AGENT", "not-a-uuid");
        when(useCase.addEvidence(any(), any(), any(), any())).thenReturn(disputeFixture());

        controller.addEvidence(DISPUTE_ID, evidenceRequest(), ops);

        verify(useCase, never()).getDisputeForCustomer(any(), any());
        verify(useCase).addEvidence(eq(DISPUTE_ID), any(), any(), any());
    }

    // ---------- reads ----------

    @Test
    void getDisputeOperationalVsUserBranches() {
        Authentication ops = operationalAuth("ROLE_ADMIN", "ops");
        when(useCase.getDispute(DISPUTE_ID)).thenReturn(Optional.of(disputeFixture()));
        ResponseEntity<DisputeResponse> opsResp = controller.getDispute(DISPUTE_ID, ops);
        assertEquals(HttpStatus.OK, opsResp.getStatusCode());
        assertDisputeMapping(opsResp.getBody());
        verify(useCase).getDispute(DISPUTE_ID);
        verify(useCase, never()).getDisputeForCustomer(any(), any());

        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), AUTH_UUID.toString());
        when(useCase.getDisputeForCustomer(DISPUTE_ID, AUTH_UUID)).thenReturn(Optional.of(disputeFixture()));
        controller.getDispute(DISPUTE_ID, user);
        verify(useCase).getDisputeForCustomer(DISPUTE_ID, AUTH_UUID);
    }

    @Test
    void getDisputeEmptyRaw404NullBodyBothBranches() {
        Authentication ops = operationalAuth("ROLE_ADMIN", "ops");
        when(useCase.getDispute(DISPUTE_ID)).thenReturn(Optional.empty());
        ResponseEntity<DisputeResponse> opsResp = controller.getDispute(DISPUTE_ID, ops);
        assertEquals(HttpStatus.NOT_FOUND, opsResp.getStatusCode());
        assertNull(opsResp.getBody());

        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), AUTH_UUID.toString());
        when(useCase.getDisputeForCustomer(DISPUTE_ID, AUTH_UUID)).thenReturn(Optional.empty());
        ResponseEntity<DisputeResponse> userResp = controller.getDispute(DISPUTE_ID, user);
        assertEquals(HttpStatus.NOT_FOUND, userResp.getStatusCode());
        assertNull(userResp.getBody());
    }

    @Test
    void byTransactionOperationalVsCustomerBranches() {
        Authentication ops = operationalAuth("ROLE_BACKOFFICE", "ops");
        when(useCase.getDisputesByTransaction(TRANSACTION_ID)).thenReturn(List.of(disputeFixture()));
        ResponseEntity<DisputeListResponse> opsResp =
                controller.getDisputesByTransaction(TRANSACTION_ID, ops);
        assertEquals(1, opsResp.getBody().getTotal());
        verify(useCase).getDisputesByTransaction(TRANSACTION_ID);
        verify(useCase, never()).getDisputesByTransactionForCustomer(any(), any());

        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), AUTH_UUID.toString());
        when(useCase.getDisputesByTransactionForCustomer(TRANSACTION_ID, AUTH_UUID))
                .thenReturn(List.of(disputeFixture()));
        controller.getDisputesByTransaction(TRANSACTION_ID, user);
        verify(useCase).getDisputesByTransactionForCustomer(TRANSACTION_ID, AUTH_UUID);
    }

    @Test
    void byCustomerMismatch403RawEmptyUseCaseNever() {
        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), AUTH_UUID.toString());

        ResponseEntity<DisputeListResponse> r = controller.getDisputesByCustomer(REQUEST_CUSTOMER, user);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertNull(r.getBody());
        verify(useCase, never()).getDisputesByCustomer(any());
    }

    @Test
    void byCustomerEqualProceedsAndOperationalAnyCustomer() {
        Authentication user = userJwtAuth(SUBJECT_UUID.toString(), AUTH_UUID.toString());
        when(useCase.getDisputesByCustomer(AUTH_UUID)).thenReturn(List.of(disputeFixture()));
        controller.getDisputesByCustomer(AUTH_UUID, user);
        verify(useCase).getDisputesByCustomer(AUTH_UUID);

        Authentication ops = operationalAuth("ROLE_ADMIN", "ops");
        when(useCase.getDisputesByCustomer(REQUEST_CUSTOMER)).thenReturn(List.of());
        controller.getDisputesByCustomer(REQUEST_CUSTOMER, ops);
        verify(useCase).getDisputesByCustomer(REQUEST_CUSTOMER);
    }

    @Test
    void byMerchantAndByStatusVerbatimNoAuthParam() {
        when(useCase.getDisputesByMerchant(REQUEST_CUSTOMER)).thenReturn(List.of(disputeFixture()));
        controller.getDisputesByMerchant(REQUEST_CUSTOMER);
        verify(useCase).getDisputesByMerchant(REQUEST_CUSTOMER);

        when(useCase.getDisputesByStatus("bogus")).thenReturn(List.of());
        controller.getDisputesByStatus("bogus");
        verify(useCase).getDisputesByStatus("bogus");
    }

    @Test
    void listAllMappingTotalIsResponseSize() {
        when(useCase.getAllDisputes()).thenReturn(List.of(disputeFixture(), disputeFixture()));

        ResponseEntity<DisputeListResponse> r = controller.listDisputes();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().getTotal());
        assertEquals(2, r.getBody().getDisputes().size());
        assertDisputeMapping(r.getBody().getDisputes().get(0));
    }

    // ---------- mapper guards ----------

    @Test
    void mappingNullEvidenceListNpesViaSetterFixture() {
        Authentication ops = operationalAuth("ROLE_ADMIN", "ops");
        Dispute dispute = disputeFixture();
        dispute.setEvidenceList(null);
        when(useCase.getDispute(DISPUTE_ID)).thenReturn(Optional.of(dispute));

        assertThrows(NullPointerException.class, () -> controller.getDispute(DISPUTE_ID, ops));
    }

    @Test
    void mappingNullStatusNpesAtName() {
        Authentication ops = operationalAuth("ROLE_ADMIN", "ops");
        Dispute dispute = disputeFixture();
        dispute.setStatus(null);
        when(useCase.getDispute(DISPUTE_ID)).thenReturn(Optional.of(dispute));

        assertThrows(NullPointerException.class, () -> controller.getDispute(DISPUTE_ID, ops));
    }

    @Test
    void mappingNullResolutionTypeGuardedToNull() {
        Authentication ops = operationalAuth("ROLE_ADMIN", "ops");
        Dispute dispute = disputeFixture();
        dispute.setResolutionType(null);
        when(useCase.getDispute(DISPUTE_ID)).thenReturn(Optional.of(dispute));

        DisputeResponse body = controller.getDispute(DISPUTE_ID, ops).getBody();
        assertNull(body.getResolutionType());
        assertEquals("INVESTIGATING", body.getStatus());
    }

    @Test
    void useCaseExceptionPropagatesSameInstanceStartInvestigation() {
        RuntimeException boom = new RuntimeException("db down");
        StartInvestigationRequest request = new StartInvestigationRequest();
        request.setInvestigationId("inv-1");
        doThrow(boom).when(useCase).startInvestigation(any(), any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.startInvestigation(DISPUTE_ID, request));
        org.junit.jupiter.api.Assertions.assertSame(boom, thrown);
    }
}
