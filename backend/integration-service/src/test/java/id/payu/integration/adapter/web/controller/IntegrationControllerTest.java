package id.payu.integration.adapter.web.controller;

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

 import id.payu.integration.application.port.in.IntegrationUseCase;
import id.payu.integration.application.service.MessageProcessingService;
import id.payu.integration.domain.model.IntegrationMessage;
import id.payu.integration.domain.model.MessageDirection;
import id.payu.integration.domain.model.MessageStatus;
import id.payu.integration.domain.model.MessageType;
import id.payu.integration.interfaces.dto.HttpRequest;
import id.payu.integration.interfaces.dto.IntegrationMessageResponse;
import id.payu.integration.interfaces.dto.OjkReportRequest;
import id.payu.integration.interfaces.dto.SoapRequest;
import id.payu.integration.interfaces.dto.SwiftMessageRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Characterization of IntegrationController (/api/v1/integration).
 *
 * <p>Raw ResponseEntity<Map> bodies (no ApiResponse envelope in this
 * controller). Bypassed container surface (not claimed): @PreAuthorize on
 * wholesome methods, @Valid bodies, @RequestParam enum conversion,
 * @PathVariable binding.
 *
 * <p>Pinned defects (gate loop 105):
 * <ul>
 *   <li>INTEGRATION-SOAPHTTP-NULL-RESPONSE-001: sendSoap/sendHttp build
 *       Map.of("response", response, ...) — a null use-case response (reachable:
 *       unchecked producerTemplate.requestBody cast in MessagePublisherAdapter)
 *       NPEs. Pinned type-only. SWIFT/OJK nulls are mock artifacts (builder
 *       UUID upstream) and from(null) is contract-unreachable — excluded.</li>
 *   <li>INTEGRATION-RETRY-CANCEL-404-001: retry/cancel not-found throws
 *       MessageProcessingService's nested MessageNotFoundException, which the
 *       RFC9457 handler does NOT register (it registers IntegrationService's) —
 *       documented 404s actually surface as 500. Pinned as propagation of the
 *       correct nested type; ticketed P2.</li>
 *   <li>Dropped DTO fields (declared excluded, set as sentinels so a future
 *       forwarding change breaks loudly): SwiftMessageRequest.correlationId,
 *       OjkReportRequest.institutionCode, SoapRequest.soapVersion/headers.</li>
 * </ul>
 */
class IntegrationControllerTest {

    private IntegrationController controller;
    private IntegrationUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = mock(IntegrationUseCase.class);
        controller = new IntegrationController(useCase);
    }

    private IntegrationMessage message(String messageId) {
        IntegrationMessage message = new IntegrationMessage();
        message.setMessageId(messageId);
        message.setType(MessageType.SWIFT_MT103);
        message.setDirection(MessageDirection.INBOUND);
        message.setSourceSystem("SRC-SYS");
        message.setTargetSystem("DST-SYS");
        message.setCorrelationId("corr-123");
        message.setBusinessReference("biz-ref-9");
        message.setRawPayload("RAW");
        message.setTransformedPayload("TRANSFORMED");
        message.setStatus(MessageStatus.FAILED);
        message.setErrorMessage("upstream timeout");
        message.setRetryCount(2);
        message.setMaxRetries(7);
        message.setCreatedAt(LocalDateTime.of(2026, 1, 1, 10, 0));
        message.setProcessedAt(LocalDateTime.of(2026, 1, 1, 10, 5));
        message.setLastRetryAt(LocalDateTime.of(2026, 1, 1, 10, 6));
        return message;
    }

    private void assertMessageResponse(IntegrationMessageResponse r, String messageId) {
        assertEquals(messageId, r.getMessageId());
        assertEquals(MessageType.SWIFT_MT103, r.getType());
        assertEquals(MessageDirection.INBOUND, r.getDirection());
        assertEquals("SRC-SYS", r.getSourceSystem());
        assertEquals("DST-SYS", r.getTargetSystem());
        assertEquals("corr-123", r.getCorrelationId());
        assertEquals("biz-ref-9", r.getBusinessReference());
        assertEquals(MessageStatus.FAILED, r.getStatus());
        assertEquals("upstream timeout", r.getErrorMessage());
        assertEquals(2, r.getRetryCount());
        assertEquals(7, r.getMaxRetries());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 0), r.getCreatedAt());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 5), r.getProcessedAt());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 6), r.getLastRetryAt());
    }

    // ---------- literal endpoints ----------

    @Test
    void infoLiteralMapNineEndpointsBracketedTimestamp() {
        Instant before = Instant.now();
        ResponseEntity<Map<String, Object>> r = controller.getIntegrationInfo();
        Instant after = Instant.now();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        Map<String, Object> body = r.getBody();
        assertEquals(5, body.size());
        assertEquals("UP", body.get("status"));
        assertEquals("integration-service", body.get("service"));
        assertEquals("1.8.0", body.get("version"));
        assertEquals(List.of(
                "POST /api/v1/integration/swift/process",
                "POST /api/v1/integration/ojk/generate-report",
                "POST /api/v1/integration/soap/send",
                "POST /api/v1/integration/http/send",
                "GET /api/v1/integration/status",
                "GET /api/v1/integration/messages/{messageId}/status",
                "GET /api/v1/integration/messages",
                "POST /api/v1/integration/messages/{messageId}/retry",
                "POST /api/v1/integration/messages/{messageId}/cancel"), body.get("endpoints"));
        Instant ts = Instant.parse(body.get("timestamp").toString());
        assertTrue(!ts.isBefore(before) && !ts.isAfter(after), ts.toString());
        verify(useCase, never()).processSwiftMessage(any(), any());
    }

    @Test
    void statusLiteralMapNoEndpointsKeyBracketed() {
        Instant before = Instant.now();
        ResponseEntity<Map<String, Object>> r = controller.getStatus();
        Instant after = Instant.now();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(4, r.getBody().size());
        assertFalse(r.getBody().containsKey("endpoints"));
        assertEquals("UP", r.getBody().get("status"));
        assertEquals("integration-service", r.getBody().get("service"));
        assertEquals("1.8.0", r.getBody().get("version"));
        Instant ts = Instant.parse(r.getBody().get("timestamp").toString());
        assertTrue(!ts.isBefore(before) && !ts.isAfter(after), ts.toString());
    }

    // ---------- send-style endpoints ----------

    @Test
    void processSwiftForwardsSwiftAndTypeOnlyCorrelationDropped() {
        SwiftMessageRequest request = SwiftMessageRequest.builder()
                .swiftMessage("{1:F20}RCVR")
                .messageType("MT103")
                .correlationId("corr-must-not-forward")
                .build();
        when(useCase.processSwiftMessage("{1:F20}RCVR", "MT103")).thenReturn("msg-1");

        ResponseEntity<Map<String, String>> r = controller.processSwift(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of(
                "messageId", "msg-1",
                "status", "PROCESSING",
                "message", "SWIFT message accepted for processing"), r.getBody());
    }

    @Test
    void generateOjkReportForwardsTypeAndDateOnly() {
        OjkReportRequest request = OjkReportRequest.builder()
                .reportType("DAILY")
                .reportDate(LocalDate.of(2026, 12, 11))
                .institutionCode("BANK")
                .build();
        when(useCase.generateOjkReport("DAILY", LocalDate.of(2026, 12, 11))).thenReturn("msg-2");

        ResponseEntity<Map<String, String>> r = controller.generateOjkReport(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of(
                "messageId", "msg-2",
                "status", "GENERATING",
                "message", "OJK report generation initiated"), r.getBody());
    }

    @Test
    void sendSoapForwardsEndpointOperationPayloadOnly() {
        SoapRequest request = SoapRequest.builder()
                .endpoint("https://legacy.bank/soap")
                .operation("GetBalance")
                .payload("<soap/>")
                .soapVersion("1.2")
                .headers(Map.of("X-Trace", "t-1"))
                .build();
        when(useCase.sendSoapRequest("https://legacy.bank/soap", "GetBalance", "<soap/>"))
                .thenReturn("<resp/>");

        ResponseEntity<Map<String, String>> r = controller.sendSoap(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("response", "<resp/>", "status", "SUCCESS"), r.getBody());
    }

    @Test
    void sendSoapNullResponseReturns200WithNullResponseValue() {
        // INTEGRATION-SOAPHTTP-NULL-RESPONSE-001 fixed: structured body
        // tolerates null response (key present, null value) instead of NPE.
        SoapRequest request = SoapRequest.builder()
                .endpoint("e").operation("op").payload("p").build();
        when(useCase.sendSoapRequest(any(), any(), any())).thenReturn(null);

        ResponseEntity<Map<String, String>> r = controller.sendSoap(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().containsKey("response"));
        assertNull(r.getBody().get("response"));
        assertEquals("SUCCESS", r.getBody().get("status"));
    }

    @Test
    void sendHttpForwardsAllFourArgsHeadersSameInstance() {
        Map<String, String> headers = Map.of("Authorization", "Bearer x");
        HttpRequest request = HttpRequest.builder()
                .url("https://partner.example/hook")
                .method("POST")
                .headers(headers)
                .body("{\"a\":1}")
                .build();
        when(useCase.sendHttpRequest("https://partner.example/hook", "POST", headers, "{\"a\":1}"))
                .thenReturn("ok-response");

        ResponseEntity<Map<String, String>> r = controller.sendHttp(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("response", "ok-response", "status", "SUCCESS"), r.getBody());
        verify(useCase).sendHttpRequest(eq("https://partner.example/hook"), eq("POST"),
                org.mockito.ArgumentMatchers.same(headers), eq("{\"a\":1}"));
    }

    @Test
    void sendHttpNullResponseReturns200WithNullResponseValue() {
        HttpRequest request = HttpRequest.builder().url("u").method("GET").build();
        when(useCase.sendHttpRequest(any(), any(), any(), any())).thenReturn(null);

        ResponseEntity<Map<String, String>> r = controller.sendHttp(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().containsKey("response"));
        assertNull(r.getBody().get("response"));
        assertEquals("SUCCESS", r.getBody().get("status"));
    }

    // ---------- message status / list ----------

    @Test
    void getMessageStatusMapsAllFourteenFields() {
        when(useCase.getMessageStatus("m-1")).thenReturn(message("m-1"));

        ResponseEntity<IntegrationMessageResponse> r = controller.getMessageStatus("m-1");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMessageResponse(r.getBody(), "m-1");
    }

    @Test
    void getMessageStatusServiceExceptionPropagatesSameInstance() {
        RuntimeException boom = new RuntimeException("not found-ish");
        when(useCase.getMessageStatus(any())).thenThrow(boom);

        assertSame(boom, assertThrows(RuntimeException.class, () -> controller.getMessageStatus("m-x")));
    }

    @Test
    void getMessagesByStatusMapsInOrderAndPassesEnum() {
        when(useCase.getMessagesByStatus(MessageStatus.FAILED))
                .thenReturn(List.of(message("m-a"), message("m-b")));

        ResponseEntity<List<IntegrationMessageResponse>> r = controller.getMessagesByStatus(MessageStatus.FAILED);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(List.of("m-a", "m-b"),
                r.getBody().stream().map(IntegrationMessageResponse::getMessageId).toList());
        assertMessageResponse(r.getBody().get(0), "m-a");
    }

    @Test
    void getMessagesByStatusEmptyList() {
        when(useCase.getMessagesByStatus(MessageStatus.RECEIVED)).thenReturn(List.of());

        ResponseEntity<List<IntegrationMessageResponse>> r =
                controller.getMessagesByStatus(MessageStatus.RECEIVED);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isEmpty());
    }

    // ---------- retry / cancel ----------

    @Test
    void retryQueued200ExactMap() {
        when(useCase.retryMessage("m-1")).thenReturn(true);

        ResponseEntity<Map<String, String>> r = controller.retryMessage("m-1");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of(
                "messageId", "m-1",
                "status", "RETRY_QUEUED",
                "message", "Message queued for retry"), r.getBody());
    }

    @Test
    void retryNotQueued400ExactMap() {
        when(useCase.retryMessage("m-1")).thenReturn(false);

        ResponseEntity<Map<String, String>> r = controller.retryMessage("m-1");

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertEquals(Map.of(
                "messageId", "m-1",
                "status", "CANNOT_RETRY",
                "message", "Message has exceeded maximum retry attempts"), r.getBody());
    }

    @Test
    void retryNotFoundPropagatesProcessingServiceNestedType() {
        MessageProcessingService.MessageNotFoundException boom =
                new MessageProcessingService.MessageNotFoundException("m-x");
        when(useCase.retryMessage("m-x")).thenThrow(boom);

        assertSame(boom, assertThrows(MessageProcessingService.MessageNotFoundException.class,
                () -> controller.retryMessage("m-x")));
    }

    @Test
    void cancelHappy200ExactMapAndDelegation() {
        ResponseEntity<Map<String, String>> r = controller.cancelMessage("m-1");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of(
                "messageId", "m-1",
                "status", "CANCELLED",
                "message", "Message processing cancelled"), r.getBody());
        verify(useCase).cancelMessage("m-1");
    }

    @Test
    void cancelNotFoundPropagatesProcessingServiceNestedType() {
        MessageProcessingService.MessageNotFoundException boom =
                new MessageProcessingService.MessageNotFoundException("m-x");
        org.mockito.Mockito.doThrow(boom).when(useCase).cancelMessage("m-x");

        assertSame(boom, assertThrows(MessageProcessingService.MessageNotFoundException.class,
                () -> controller.cancelMessage("m-x")));
    }

    @Test
    void cancelIllegalStatePropagates() {
        IllegalStateException boom = new IllegalStateException("already processed");
        org.mockito.Mockito.doThrow(boom).when(useCase).cancelMessage(any());

        assertSame(boom, assertThrows(IllegalStateException.class, () -> controller.cancelMessage("m-1")));
    }
}
