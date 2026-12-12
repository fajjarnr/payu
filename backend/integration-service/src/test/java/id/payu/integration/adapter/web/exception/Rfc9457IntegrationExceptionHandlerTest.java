package id.payu.integration.adapter.web.exception;

import id.payu.api.common.exception.problem.ProblemDetail;
import id.payu.integration.application.service.IntegrationService;
import id.payu.integration.application.service.MessageProcessingService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Plain-unit pins for {@link Rfc9457IntegrationExceptionHandler} (loop 154):
 * BOTH nested not-found types (IntegrationService's for getMessageStatus and
 * MessageProcessingService's for retry/cancel) must map to the same
 * 404/INT_404 problem shape (INTEGRATION-RETRY-CANCEL-404-001).
 */
class Rfc9457IntegrationExceptionHandlerTest {

    private Rfc9457IntegrationExceptionHandler handler;
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        handler = new Rfc9457IntegrationExceptionHandler();
        request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/messages/m-1/retry");
        when(request.getMethod()).thenReturn("POST");
    }

    @Test
    void integrationServiceNotFoundMapsTo404Int404() {
        ResponseEntity<ProblemDetail> r = handler.handleMessageNotFound(
                new IntegrationService.MessageNotFoundException("Message not found: m-1"), request);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("INT_404", r.getBody().getErrorCode());
        assertEquals("Message not found: m-1", r.getBody().getDetail());
    }

    @Test
    void messageProcessingServiceNotFoundMapsTo404Int404() {
        ResponseEntity<ProblemDetail> r = handler.handleMessageNotFound(
                new MessageProcessingService.MessageNotFoundException("Message not found: m-9"), request);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("INT_404", r.getBody().getErrorCode());
        assertEquals("Message not found: m-9", r.getBody().getDetail());
    }
}
