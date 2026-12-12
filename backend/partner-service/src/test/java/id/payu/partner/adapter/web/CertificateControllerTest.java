package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.partner.application.service.CertificateRotationService;
import id.payu.partner.application.service.CertificateService;
 import id.payu.partner.adapter.persistence.entity.PartnerCertificateEntity;
 import id.payu.partner.adapter.persistence.entity.PartnerEntity;
import id.payu.partner.interfaces.dto.PartnerCertificateDTO;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Characterization of CertificateController (partner certificates REST).
 *
 * <p>Plain-instantiation harness (manual mock(), no Spring context): the
 * class-level @PreAuthorize and @RequestParam defaults are container surface
 * and are NOT claimed here. Pinned quirks (gate loop 100):
 * <ul>
 *   <li>CERT-ROTATEALL-IAE-500-001 fixed (loop 146): rotateAllCertificates
 *       now catches IllegalArgumentException -> 404 like its siblings.</li>
 *   <li>addCertificate generic Exception -> 400 CERTIFICATE_INVALID, while
 *       generate/rotate generic -> 500 INTERNAL_ERROR (asymmetry pinned).</li>
 *   <li>2-arg notFound formats "%s with identifier '%s' not found", producing
 *       the double-"not found" message for active/valid lookups — pinned verbatim.</li>
 *   <li>Days clamps use >0 ternary because @Min(1) is inert without @Validated
 *       on the class: 0/negative fall back to 30/365/90 per endpoint.</li>
 * </ul>
 */
class CertificateControllerTest {

    private CertificateController controller;
    private CertificateService certificateService;
    private CertificateRotationService rotationService;

    @BeforeEach
    void setUp() {
        certificateService = mock(CertificateService.class);
        rotationService = mock(CertificateRotationService.class);
        controller = new CertificateController(certificateService, rotationService);
    }

    private PartnerCertificateEntity cert(long id, Long partnerId) {
        PartnerCertificateEntity cert = new PartnerCertificateEntity();
        cert.setId(id);
        if (partnerId != null) {
            PartnerEntity partner = new PartnerEntity();
            partner.setId(partnerId);
            cert.setPartner(partner);
        }
        cert.setPublicKeyFingerprint("fp-" + id);
        cert.setCertificateType("TLS");
        cert.setKeyAlgorithm("RSA");
        cert.setKeySize(2048);
        cert.setValidFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        cert.setValidTo(LocalDateTime.of(2027, 1, 1, 0, 0));
        cert.setActive(true);
        cert.setIssuer("Issuer-" + id);
        cert.setSubject("Subject-" + id);
        cert.setCreatedAt(LocalDateTime.of(2026, 1, 2, 3, 4));
        cert.setUpdatedAt(LocalDateTime.of(2026, 1, 3, 4, 5));
        return cert;
    }

    private void assertDto(PartnerCertificateDTO dto, long id, Long partnerId) {
        assertEquals(id, dto.id);
        assertEquals(partnerId, dto.partnerId);
        assertEquals("fp-" + id, dto.publicKeyFingerprint);
        assertEquals("TLS", dto.certificateType);
        assertEquals("RSA", dto.keyAlgorithm);
        assertEquals(2048, dto.keySize);
        assertEquals(LocalDateTime.of(2026, 1, 1, 0, 0), dto.validFrom);
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 0), dto.validTo);
        assertTrue(dto.active);
        assertEquals("Issuer-" + id, dto.issuer);
        assertEquals("Subject-" + id, dto.subject);
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4), dto.createdAt);
        assertEquals(LocalDateTime.of(2026, 1, 3, 4, 5), dto.updatedAt);
    }

    // ---------- list / active / valid ----------

    @Test
    void listMapsEveryEntityFieldByField() {
        when(certificateService.getCertificatesByPartner(7L))
                .thenReturn(List.of(cert(1, 7L), cert(2, null)));

        ResponseEntity<ApiResponse<List<PartnerCertificateDTO>>> r = controller.getCertificatesByPartner(7L);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertNull(r.getBody().getError());
        List<PartnerCertificateDTO> dtos = r.getBody().getData();
        assertEquals(2, dtos.size());
        assertDto(dtos.get(0), 1, 7L);
        assertDto(dtos.get(1), 2, null);
    }

    @Test
    void activePresent200Absent404DoubleNotFoundMessage() {
        when(certificateService.getActiveCertificate(7L)).thenReturn(Optional.of(cert(3, 7L)));
        ResponseEntity<ApiResponse<PartnerCertificateDTO>> ok = controller.getActiveCertificate(7L);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertDto(ok.getBody().getData(), 3, 7L);

        when(certificateService.getActiveCertificate(9L)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<PartnerCertificateDTO>> missing = controller.getActiveCertificate(9L);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        assertFalse(missing.getBody().isSuccess());
        assertNull(missing.getBody().getData());
        assertEquals("Active certificate not found for partner with identifier '9' not found",
                missing.getBody().getError().getMessage());
    }

    @Test
    void validPresent200Absent404DoubleNotFoundMessage() {
        when(certificateService.getValidCertificate(7L)).thenReturn(Optional.of(cert(4, 7L)));
 ResponseEntity<ApiResponse<PartnerCertificateDTO>> ok = controller.getValidCertificate(7L);
 assertEquals(HttpStatus.OK, ok.getStatusCode());
 assertDto(ok.getBody().getData(), 4, 7L);

        when(certificateService.getValidCertificate(9L)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<PartnerCertificateDTO>> missing = controller.getValidCertificate(9L);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        assertEquals("Valid certificate not found for partner with identifier '9' not found",
                missing.getBody().getError().getMessage());
    }

    @Test
    void expiringDaysClampZeroAndNegativeTo30PositivePasses() {
        when(certificateService.getExpiringCertificates(eq(7L), any(Integer.class))).thenReturn(List.of());

 controller.getExpiringCertificates(7L, 0);
 controller.getExpiringCertificates(7L, -5);
 verify(certificateService, org.mockito.Mockito.times(2)).getExpiringCertificates(7L, 30);
        controller.getExpiringCertificates(7L, 1);
        verify(certificateService).getExpiringCertificates(7L, 1);
        controller.getExpiringCertificates(7L, 45);
        verify(certificateService).getExpiringCertificates(7L, 45);
    }

    // ---------- add / generate ----------

    @Test
    void addHappy201PassesPemFieldsVerbatim() {
        PartnerCertificateEntity created = cert(5, 7L);
        when(certificateService.addCertificate(7L, "PEM-CERT", "PEM-KEY")).thenReturn(created);
        var request = new id.payu.partner.interfaces.dto.CertificateRequest("PEM-CERT", "PEM-KEY");

        ResponseEntity<ApiResponse<PartnerCertificateDTO>> r = controller.addCertificate(7L, request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertDto(r.getBody().getData(), 5, 7L);
    }

    @Test
    void addIllegalArgument404GenericException400CertificateInvalid() {
        when(certificateService.addCertificate(any(), any(), any()))
                .thenThrow(new IllegalArgumentException("bad pem"));
        ResponseEntity<ApiResponse<PartnerCertificateDTO>> iae = controller.addCertificate(7L,
                new id.payu.partner.interfaces.dto.CertificateRequest("c", "k"));
        assertEquals(HttpStatus.NOT_FOUND, iae.getStatusCode());
        assertEquals("bad pem", iae.getBody().getError().getMessage());
 assertEquals("NOT_FOUND", iae.getBody().getError().getCode());

 org.mockito.Mockito.doThrow(new IllegalStateException("store down"))
 .when(certificateService).addCertificate(any(), any(), any());
        ResponseEntity<ApiResponse<PartnerCertificateDTO>> generic = controller.addCertificate(7L,
                new id.payu.partner.interfaces.dto.CertificateRequest("c", "k"));
        assertEquals(HttpStatus.BAD_REQUEST, generic.getStatusCode());
        assertEquals("CERTIFICATE_INVALID", generic.getBody().getError().getCode());
        assertEquals("store down", generic.getBody().getError().getMessage());
    }

    @Test
 void generateDaysClamp365AndErrorAsymmetry500() throws Exception {
        PartnerCertificateEntity created = cert(6, 7L);
        when(certificateService.generateKeyPairAndStore(7L, 365)).thenReturn(created);
 ResponseEntity<ApiResponse<PartnerCertificateDTO>> r = controller.generateCertificate(7L, 0);
 assertEquals(HttpStatus.CREATED, r.getStatusCode());
 controller.generateCertificate(7L, -1);
 verify(certificateService, org.mockito.Mockito.times(2)).generateKeyPairAndStore(7L, 365);

        when(certificateService.generateKeyPairAndStore(7L, 10)).thenReturn(created);
        controller.generateCertificate(7L, 10);
        verify(certificateService).generateKeyPairAndStore(7L, 10);

        when(certificateService.generateKeyPairAndStore(any(), any(Integer.class)))
                .thenThrow(new IllegalStateException("entropy gone"));
        ResponseEntity<ApiResponse<PartnerCertificateDTO>> generic = controller.generateCertificate(7L, 10);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, generic.getStatusCode());
        assertEquals("INTERNAL_ERROR", generic.getBody().getError().getCode());
        assertEquals("entropy gone", generic.getBody().getError().getMessage());
    }

    @Test
 void generateIllegalArgument404VerbatimMessage() throws Exception {
        when(certificateService.generateKeyPairAndStore(any(), any(Integer.class)))
                .thenThrow(new IllegalArgumentException("partner missing"));
        ResponseEntity<ApiResponse<PartnerCertificateDTO>> r = controller.generateCertificate(7L, 30);
        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("partner missing", r.getBody().getError().getMessage());
 assertEquals("NOT_FOUND", r.getBody().getError().getCode());
    }

    // ---------- validate / rotate ----------

    @Test
    void validateReturnsIdAndValidFlagMap() {
        when(certificateService.validateCertificate(11L)).thenReturn(true);
        ResponseEntity<ApiResponse<Map<String, Object>>> ok = controller.validateCertificate(11L);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals(Map.of("certificateId", 11L, "valid", true), ok.getBody().getData());

        when(certificateService.validateCertificate(12L)).thenReturn(false);
        assertEquals(Map.of("certificateId", 12L, "valid", false),
                controller.validateCertificate(12L).getBody().getData());
    }

    @Test
    void validateServiceExceptionPropagatesUncaught() {
        RuntimeException boom = new RuntimeException("parse fail");
        when(certificateService.validateCertificate(11L)).thenThrow(boom);
        assertSame(boom, assertThrows(RuntimeException.class, () -> controller.validateCertificate(11L)));
    }

    @Test
 void rotateDaysClamp90AndSuccessMap() throws Exception {
 ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.rotateCertificate(7L, 11L, 0);
 assertEquals(HttpStatus.OK, r.getStatusCode());
 assertEquals(Map.of("message", "Certificate rotated successfully", "validityDays", 90),
 r.getBody().getData());
 controller.rotateCertificate(7L, 11L, -3);
 verify(rotationService, org.mockito.Mockito.times(2)).rotateCertificate(11L, 90);

 controller.rotateCertificate(7L, 11L, 45);
 verify(rotationService).rotateCertificate(11L, 45);
    }

    @Test
 void rotateIllegalArgument404Generic500() throws Exception {
        org.mockito.Mockito.doThrow(new IllegalArgumentException("no cert"))
                .when(rotationService).rotateCertificate(any(), any(Integer.class));
        ResponseEntity<ApiResponse<Map<String, Object>>> iae = controller.rotateCertificate(7L, 11L, 90);
        assertEquals(HttpStatus.NOT_FOUND, iae.getStatusCode());
        assertEquals("no cert", iae.getBody().getError().getMessage());
 assertEquals("NOT_FOUND", iae.getBody().getError().getCode());

        org.mockito.Mockito.doThrow(new IllegalStateException("hsm down"))
                .when(rotationService).rotateCertificate(any(), any(Integer.class));
        ResponseEntity<ApiResponse<Map<String, Object>>> generic = controller.rotateCertificate(7L, 11L, 90);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, generic.getStatusCode());
        assertEquals("INTERNAL_ERROR", generic.getBody().getError().getCode());
    }

    @Test
 void rotateAllSuccessMapAndDaysClamp() throws Exception {
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.rotateAllCertificates(7L, -1);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("message", "All certificates rotated successfully for partner", "partnerId", 7L),
                r.getBody().getData());
        verify(rotationService).rotateCertificateForPartner(7L, 90);
 controller.rotateAllCertificates(7L, 45);
 verify(rotationService).rotateCertificateForPartner(7L, 45);
    }

    @Test
 void rotateAllIllegalArgument404LikeSiblingsGenericStill500() throws Exception {
        org.mockito.Mockito.doThrow(new IllegalArgumentException("partner missing"))
                .when(rotationService).rotateCertificateForPartner(any(), any(Integer.class));
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.rotateAllCertificates(7L, 90);
        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("NOT_FOUND", r.getBody().getError().getCode());
        assertEquals("partner missing", r.getBody().getError().getMessage());

        org.mockito.Mockito.doThrow(new IllegalStateException("hsm down"))
                .when(rotationService).rotateCertificateForPartner(any(), any(Integer.class));
        ResponseEntity<ApiResponse<Map<String, Object>>> generic = controller.rotateAllCertificates(7L, 90);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, generic.getStatusCode());
        assertEquals("INTERNAL_ERROR", generic.getBody().getError().getCode());
    }

    // ---------- delete / deactivate ----------

    @Test
    void deleteTrue204False404() {
        when(certificateService.deleteCertificate(5L)).thenReturn(true);
        ResponseEntity<Void> ok = controller.deleteCertificate(5L);
        assertEquals(HttpStatus.NO_CONTENT, ok.getStatusCode());
        assertNull(ok.getBody());

        when(certificateService.deleteCertificate(9L)).thenReturn(false);
        ResponseEntity<Void> missing = controller.deleteCertificate(9L);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
 ApiResponse<?> errBody = (ApiResponse<?>) (Object) missing.getBody();
 assertEquals("Certificate with identifier '9' not found", errBody.getError().getMessage());
 assertEquals("NOT_FOUND", errBody.getError().getCode());
    }

    @Test
    void deactivateTrue200MessageMapFalse404() {
        when(certificateService.deactivateCertificate(5L)).thenReturn(true);
        ResponseEntity<ApiResponse<Map<String, String>>> ok = controller.deactivateCertificate(5L);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals(Map.of("message", "Certificate deactivated successfully"), ok.getBody().getData());

        when(certificateService.deactivateCertificate(9L)).thenReturn(false);
        ResponseEntity<ApiResponse<Map<String, String>>> missing = controller.deactivateCertificate(9L);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        assertEquals("Certificate with identifier '9' not found", missing.getBody().getError().getMessage());
    }

    @Test
    void listCaptorPartnerIdPassthrough() {
        ArgumentCaptor<Long> captor = ArgumentCaptor.forClass(Long.class);
        when(certificateService.getCertificatesByPartner(any())).thenReturn(List.of());
        controller.getCertificatesByPartner(123L);
        verify(certificateService).getCertificatesByPartner(captor.capture());
        assertEquals(123L, captor.getValue());
    }
}
