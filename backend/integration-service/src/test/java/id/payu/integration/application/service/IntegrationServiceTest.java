package id.payu.integration.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.integration.application.port.out.MessagePublisherPort;
import id.payu.integration.domain.model.IntegrationMessage;
import id.payu.integration.domain.model.MessageDirection;
import id.payu.integration.domain.model.MessageStatus;
import id.payu.integration.domain.model.MessageType;
import jakarta.validation.ConstraintViolationException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;

/**
 * Plain-instantiation characterization of IntegrationService
 * (integration-service). IntegrationControllerTest mocks the use-case port,
 * so service logic itself was untested — this is true delta, not re-pin.
 *
 * <p>Manual mocks only. @CircuitBreaker/@Retry/@Transactional are BYPASSED
 * by direct calls (invocation counts here are direct-call counts, not
 * production retry counts; fallback methods are invoked reflectively and
 * real Resilience4j invocation is NOT claimed). Null-endpoint/operation and
 * null-headers cells are FAILURE paths: Map.of argument evaluation NPEs
 * inside the try before routeInternal, surfacing as IntegrationException
 * after markFailed. Service-returned null responses pass verbatim (the
 * controller-level Map.of NPE for null responses is already pinned by
 * INTEGRATION-SOAPHTTP-NULL-RESPONSE-001's controller tests).
 */
class IntegrationServiceTest {

    private IntegrationService service;
    private MessageProcessingService mps;
    private MessagePublisherPort publisher;
    private EndpointAllowlist allowlist;

    @BeforeEach
    void setUp() {
        mps = mock(MessageProcessingService.class);
        publisher = mock(MessagePublisherPort.class);
        allowlist = mock(EndpointAllowlist.class);
        service = new IntegrationService(mps, publisher, allowlist);
    }

    private IntegrationMessage messageFixture() {
        return IntegrationMessage.builder().messageId("msg-1").build();
    }

    private IntegrationMessage stubCreate() {
        IntegrationMessage msg = messageFixture();
        when(mps.createMessage(any(), any(), any(), any(), any(), any(), any())).thenReturn(msg);
        return msg;
    }

    // ---------- processSwiftMessage ----------

    @Test
    void swiftHappyCaptor7RouteAndReturnIgnored() {
        IntegrationMessage msg = stubCreate();
        when(publisher.routeInternal(eq("direct:swift-inbound"), eq(msg), eq(Map.of())))
                .thenReturn("IGNORED-RETURN");

        String swift = "ABCDEFGHIJ!@#$%^&*()KLMNOP";
        String result = service.processSwiftMessage(swift, "MT103");

        assertEquals("msg-1", result);
        ArgumentCaptor<MessageType> type = ArgumentCaptor.forClass(MessageType.class);
        ArgumentCaptor<MessageDirection> dir = ArgumentCaptor.forClass(MessageDirection.class);
        ArgumentCaptor<String> source = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> target = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> corr = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> bizRef = ArgumentCaptor.forClass(String.class);
        verify(mps).createMessage(type.capture(), dir.capture(), source.capture(), target.capture(),
                payload.capture(), corr.capture(), bizRef.capture());
        assertEquals(MessageType.SWIFT_MT103, type.getValue());
        assertEquals(MessageDirection.INBOUND, dir.getValue());
        assertEquals("SWIFT_NETWORK", source.getValue());
        assertEquals("PAYU_CORE", target.getValue());
        assertSame(swift, payload.getValue());
        assertEquals(UUID.fromString(corr.getValue()).toString(), corr.getValue());
        // first 20 chars "ABCDEFGHIJ!@#$%^&*()" sanitized: each symbol -> _
        assertEquals("SWIFT_ABCDEFGHIJ__________", bizRef.getValue());
        verify(publisher).routeInternal(eq("direct:swift-inbound"), eq(msg), eq(Map.of()));
        verify(mps, never()).markSent(any());
    }

    @Test
    void swiftLowercaseTypeProceeds() {
        stubCreate();
        when(publisher.routeInternal(any(), any(), any())).thenReturn("x");

        service.processSwiftMessage("short", "mt202");

        ArgumentCaptor<MessageType> type = ArgumentCaptor.forClass(MessageType.class);
        verify(mps).createMessage(type.capture(), any(), any(), any(), any(), any(), any());
        assertEquals(MessageType.SWIFT_MT202, type.getValue());
    }

    @Test
    void swiftUnknownTypeIAEExactMessageBeforeCreate() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.processSwiftMessage("whatever", "MT999"));

        assertEquals("Unsupported SWIFT message type: MT999", ex.getMessage());
        verifyNoInteractions(mps, publisher);
    }

    @Test
    void swiftNullTypeNpeBeforeCreate() {
        assertThrows(NullPointerException.class,
                () -> service.processSwiftMessage("whatever", null));
        verifyNoInteractions(mps, publisher);
    }

    @Test
    void swiftBusinessRefExactly20RandomBranch() {
        stubCreate();
        when(publisher.routeInternal(any(), any(), any())).thenReturn("x");
        ArgumentCaptor<String> bizRef = ArgumentCaptor.forClass(String.class);

        service.processSwiftMessage("12345678901234567890", "MT940");

        verify(mps).createMessage(any(), any(), any(), any(), any(), any(), bizRef.capture());
        assertTrue(bizRef.getValue().matches("SWIFT_[0-9a-f]{8}"), bizRef.getValue());
        assertEquals(14, bizRef.getValue().length());
    }

    @Test
    void swiftNullMessageRandomBranchNullPayload() {
        stubCreate();
        when(publisher.routeInternal(any(), any(), any())).thenReturn("x");
        ArgumentCaptor<String> bizRef = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);

        service.processSwiftMessage(null, "MT103");

        verify(mps).createMessage(any(), any(), any(), any(), payload.capture(), any(), bizRef.capture());
        assertNull(payload.getValue());
        assertTrue(bizRef.getValue().matches("SWIFT_[0-9a-f]{8}"), bizRef.getValue());
    }

    @Test
    void swiftPublisherThrowsMarkFailedAndWrapCause() {
        IntegrationMessage msg = stubCreate();
        RuntimeException boom = new RuntimeException("broker down");
        doThrow(boom).when(publisher).routeInternal(any(), any(), any());

        IntegrationService.IntegrationException ex = assertThrows(IntegrationService.IntegrationException.class,
                () -> service.processSwiftMessage("ABCDEFGHIJKLMNOPQRSTU", "MT103"));

        assertEquals("SWIFT processing failed: broker down", ex.getMessage());
        assertSame(boom, ex.getCause());
        verify(mps).markFailed("msg-1", "broker down");
        verify(mps, never()).markSent(any());
        ArgumentCaptor<String> bizRef = ArgumentCaptor.forClass(String.class);
        verify(mps).createMessage(any(), any(), any(), any(), any(), any(), bizRef.capture());
        assertEquals("SWIFT_ABCDEFGHIJKLMNOPQRST", bizRef.getValue());
    }

    // ---------- generateOjkReport ----------

    @Test
    void ojkXmlContainsDiscriminatorContentRefRouteHeaders() {
        IntegrationMessage msg = stubCreate();
        when(publisher.routeInternal(eq("direct:ojk-xml-report"), eq(msg),
                eq(Map.of("reportDate", "2026-03-05")))).thenReturn("IGNORED");

        String result = service.generateOjkReport("DAILY_XML_V2", LocalDate.of(2026, 3, 5));

        assertEquals("msg-1", result);
        ArgumentCaptor<MessageType> type = ArgumentCaptor.forClass(MessageType.class);
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> bizRef = ArgumentCaptor.forClass(String.class);
        verify(mps).createMessage(type.capture(), eq(MessageDirection.OUTBOUND), eq("PAYU_CORE"),
                eq("OJK_REPORTING"), payload.capture(), any(), bizRef.capture());
        assertEquals(MessageType.OJK_XML, type.getValue());
        assertEquals("Report Type: DAILY_XML_V2, Date: 2026-03-05", payload.getValue());
        assertEquals("OJK_DAILY_XML_V2_20260305", bizRef.getValue());
        verify(publisher).routeInternal(eq("direct:ojk-xml-report"), eq(msg),
                eq(Map.of("reportDate", "2026-03-05")));
    }

    @Test
    void ojkCsvDefaultRoute() {
        IntegrationMessage msg = stubCreate();
        when(publisher.routeInternal(eq("direct:ojk-csv-report"), eq(msg), any())).thenReturn("x");

        service.generateOjkReport("DAILY", LocalDate.of(2026, 3, 5));

        ArgumentCaptor<MessageType> type = ArgumentCaptor.forClass(MessageType.class);
        verify(mps).createMessage(type.capture(), any(), any(), any(), any(), any(), any());
        assertEquals(MessageType.OJK_CSV, type.getValue());
        verify(publisher).routeInternal(eq("direct:ojk-csv-report"), eq(msg),
                eq(Map.of("reportDate", "2026-03-05")));
    }

    @Test
    void ojkNullReportTypeNpeBeforeCreate() {
        assertThrows(NullPointerException.class,
                () -> service.generateOjkReport(null, LocalDate.of(2026, 3, 5)));
        verifyNoInteractions(mps, publisher);
    }

    @Test
    void ojkNullDateNpeBeforeCreate() {
        assertThrows(NullPointerException.class,
                () -> service.generateOjkReport("DAILY", null));
        verifyNoInteractions(mps, publisher);
    }

    @Test
    void ojkPublisherThrowsMarkFailedAndWrap() {
        stubCreate();
        RuntimeException boom = new RuntimeException("route missing");
        doThrow(boom).when(publisher).routeInternal(any(), any(), any());

        IntegrationService.IntegrationException ex = assertThrows(IntegrationService.IntegrationException.class,
                () -> service.generateOjkReport("DAILY", LocalDate.of(2026, 3, 5)));

        assertEquals("OJK report generation failed: route missing", ex.getMessage());
        assertSame(boom, ex.getCause());
        verify(mps).markFailed("msg-1", "route missing");
    }

    // ---------- sendSoapRequest ----------

    @Test
    void soapAllowlistThrowsBeforeCreateOrder() {
        RuntimeException denied = new RuntimeException("not allowlisted");
        doThrow(denied).when(allowlist).requireAllowed("https://evil.example.com/x");

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> service.sendSoapRequest("https://evil.example.com/x", "Op", "<xml/>"));

        assertSame(denied, thrown);
        verifyNoInteractions(mps, publisher);
    }

    @Test
    void soapHappyCaptorHostHeadersMarkSentVerbatimReturn() {
        IntegrationMessage msg = stubCreate();
        when(publisher.routeInternal(eq("direct:soap-request"), eq(msg), any())).thenReturn("soap-response-x");

        String result = service.sendSoapRequest("https://biller.example.com/soap", "GetBill", "<xml/>");

        assertEquals("soap-response-x", result);
        ArgumentCaptor<MessageType> type = ArgumentCaptor.forClass(MessageType.class);
        ArgumentCaptor<String> target = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> bizRef = ArgumentCaptor.forClass(String.class);
        verify(mps).createMessage(type.capture(), eq(MessageDirection.OUTBOUND), eq("PAYU_CORE"),
                target.capture(), eq("<xml/>"), any(), bizRef.capture());
        assertEquals(MessageType.SOAP, type.getValue());
        assertEquals("biller.example.com", target.getValue());
        assertEquals("GetBill", bizRef.getValue());
        ArgumentCaptor<Map<String, Object>> headers = ArgumentCaptor.forClass(Map.class);
        verify(publisher).routeInternal(eq("direct:soap-request"), eq(msg), headers.capture());
        assertEquals(Map.of("SoapEndpoint", "https://biller.example.com/soap",
                "SoapOperation", "GetBill", "MessageId", "msg-1"), headers.getValue());
        verify(mps).markSent("msg-1");
        verify(allowlist).requireAllowed("https://biller.example.com/soap");
    }

    @Test
    void soapMalformedEndpointHostUnknown() {
        stubCreate();
        when(publisher.routeInternal(any(), any(), any())).thenReturn("ok");
        ArgumentCaptor<String> target = ArgumentCaptor.forClass(String.class);

        service.sendSoapRequest("not-a-url", "Op", "<xml/>");

        verify(mps).createMessage(any(), any(), any(), target.capture(), any(), any(), any());
        assertEquals("UNKNOWN", target.getValue());
    }

    @Test
    void soapNullOperationMapOfNpeFailurePath() {
        IntegrationMessage msg = stubCreate();

        IntegrationService.IntegrationException ex = assertThrows(IntegrationService.IntegrationException.class,
                () -> service.sendSoapRequest("https://biller.example.com/soap", null, "<xml/>"));

        assertEquals(NullPointerException.class, ex.getCause().getClass());
        verify(mps).markFailed(eq("msg-1"), any());
        verify(publisher, never()).routeInternal(any(), any(), any());
        verify(mps, never()).markSent(any());
    }

    @Test
    void soapNullPublisherResponseVerbatimMarkSentStillCalled() {
        stubCreate();
        when(publisher.routeInternal(any(), any(), any())).thenReturn(null);

        String result = service.sendSoapRequest("https://biller.example.com/soap", "Op", "<xml/>");

        assertNull(result);
        verify(mps).markSent("msg-1");
    }

    // ---------- sendHttpRequest ----------

    @Test
    void httpHappyCaptorRefHeadersMarkSentVerbatim() {
        IntegrationMessage msg = stubCreate();
        Map<String, String> headersIn = Map.of("X-App", "payu");
        when(publisher.routeInternal(eq("direct:http-request"), eq(msg), any())).thenReturn("http-ok");

        String result = service.sendHttpRequest("https://api.example.com/pay?x=1", "POST", headersIn, "{}");

        assertEquals("http-ok", result);
        ArgumentCaptor<String> bizRef = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Map<String, Object>> headers = ArgumentCaptor.forClass(Map.class);
        verify(mps).createMessage(eq(MessageType.HTTP_JSON), eq(MessageDirection.OUTBOUND), eq("PAYU_CORE"),
                eq("api.example.com"), eq("{}"), any(), bizRef.capture());
        assertEquals("POST_https://api.example.com/pay?x=1", bizRef.getValue());
        verify(publisher).routeInternal(eq("direct:http-request"), eq(msg), headers.capture());
        assertEquals(Map.of("HttpUrl", "https://api.example.com/pay?x=1", "HttpMethod", "POST",
                "HttpHeaders", headersIn, "MessageId", "msg-1"), headers.getValue());
        verify(mps).markSent("msg-1");
    }

    @Test
    void httpNullHeadersMapOfNpeFailurePath() {
        stubCreate();

        IntegrationService.IntegrationException ex = assertThrows(IntegrationService.IntegrationException.class,
                () -> service.sendHttpRequest("https://api.example.com/pay", "GET", null, null));

        assertEquals(NullPointerException.class, ex.getCause().getClass());
        assertTrue(ex.getMessage().startsWith("HTTP request failed: "));
        verify(mps).markFailed(eq("msg-1"), any());
        verify(publisher, never()).routeInternal(any(), any(), any());
    }

    @Test
    void httpAllowlistThrowsBeforeCreateOrder() {
        RuntimeException denied = new RuntimeException("blocked");
        doThrow(denied).when(allowlist).requireAllowed("https://evil.example.com");

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> service.sendHttpRequest("https://evil.example.com", "GET", Map.of(), null));

        assertSame(denied, thrown);
        verifyNoInteractions(mps, publisher);
    }

    // ---------- delegations ----------

    @Test
    void getMessageStatusPresentAssertSame() {
        IntegrationMessage msg = messageFixture();
        when(mps.getMessage("msg-1")).thenReturn(Optional.of(msg));

        assertSame(msg, service.getMessageStatus("msg-1"));
    }

    @Test
    void getMessageStatusAbsentExactNestedTypeAndMessage() {
        when(mps.getMessage("msg-404")).thenReturn(Optional.empty());

        IntegrationService.MessageNotFoundException ex = assertThrows(
                IntegrationService.MessageNotFoundException.class,
                () -> service.getMessageStatus("msg-404"));

        assertEquals(IntegrationService.MessageNotFoundException.class, ex.getClass());
        assertEquals("Message not found: msg-404", ex.getMessage());
    }

    @Test
    void retryDelegationBothBooleans() {
        when(mps.retryMessage("m1")).thenReturn(true);
        when(mps.retryMessage("m2")).thenReturn(false);

        assertEquals(true, service.retryMessage("m1"));
        assertEquals(false, service.retryMessage("m2"));
        verify(mps).retryMessage("m1");
        verify(mps).retryMessage("m2");
    }

    @Test
    void getByStatusAssertSameListAndCancelVerify() {
        List<IntegrationMessage> list = List.of(messageFixture());
        when(mps.getMessagesByStatus(MessageStatus.SENT)).thenReturn(list);

        assertSame(list, service.getMessagesByStatus(MessageStatus.SENT));

        service.cancelMessage("msg-1");
        verify(mps).cancelMessage("msg-1");
    }

    // ---------- fallbacks (reflective; Resilience4j invocation not claimed) ----------

    @Test
    void fallbacksAllFiveCopiesWhitelistRethrowGenericWrap() throws Exception {
        Object[][] copies = {
                {"processSwiftMessageFallback", new Class<?>[]{String.class, String.class, Exception.class},
                        new Object[]{"swift", "MT103", null}},
                {"generateOjkReportFallback", new Class<?>[]{String.class, LocalDate.class, Exception.class},
                        new Object[]{"DAILY", LocalDate.of(2026, 3, 5), null}},
                {"sendSoapRequestFallback", new Class<?>[]{String.class, String.class, String.class, Exception.class},
                        new Object[]{"https://h/x", "Op", "<x/>", null}},
                {"sendHttpRequestFallback", new Class<?>[]{String.class, String.class, Map.class, String.class, Exception.class},
                        new Object[]{"https://h/x", "GET", Map.of(), null, null}},
                {"retryMessageFallback", new Class<?>[]{String.class, Exception.class},
                        new Object[]{"msg-1", null}},
        };

        List<RuntimeException> whitelist = List.of(
                new DataIntegrityViolationException("db"),
                new IllegalArgumentException("bad arg"),
                new ConstraintViolationException("cv", Set.of()),
                new HttpMessageNotReadableException("unreadable", mock(HttpInputMessage.class)),
                new AccessDeniedException("denied"),
                // INTEGRATION-RETRY-CANCEL-404-001 (loop 154): MPS nested type
                // must rethrow same-instance in ALL five copies (uniformity).
                new MessageProcessingService.MessageNotFoundException("Message not found: m-1"));

        for (Object[] copy : copies) {
            String name = (String) copy[0];
            @SuppressWarnings("unchecked")
            Class<?>[] sig = (Class<?>[]) copy[1];
            Object[] args = (Object[]) copy[2];
            Method method = IntegrationService.class.getDeclaredMethod(name, sig);
            method.setAccessible(true);

            for (RuntimeException sentinel : whitelist) {
                args[args.length - 1] = sentinel;
                InvocationTargetException wrapped = assertThrows(InvocationTargetException.class,
                        () -> method.invoke(service, args), name);
                assertSame(sentinel, wrapped.getCause(), name);
            }

            RuntimeException generic = new RuntimeException("boom");
            args[args.length - 1] = generic;
            InvocationTargetException wrapped = assertThrows(InvocationTargetException.class,
                    () -> method.invoke(service, args), name);
            assertEquals(RuntimeException.class, wrapped.getCause().getClass(), name);
            assertEquals("Integration service temporarily unavailable",
                    wrapped.getCause().getMessage(), name);
            assertSame(generic, wrapped.getCause().getCause(), name);
        }
    }
}
