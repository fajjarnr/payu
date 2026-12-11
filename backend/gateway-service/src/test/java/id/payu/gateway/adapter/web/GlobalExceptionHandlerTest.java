package id.payu.gateway.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Characterization of GlobalExceptionHandler (RFC9457-ish problem detail).
 *
 * <p>Pinned actuals: catastrophic failures return type APPLICATION_JSON
 * (not application/problem+json as the javadoc claims), and the entity is a
 * LinkedHashMap with a fixed key insertion order.
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void webApplicationExceptionForwardedVerbatimSameResponse() {
        Response upstream = Response.status(418).entity("teapot").type("text/plain").build();
        WebApplicationException wae = new WebApplicationException(upstream);

        Response r = handler.toResponse(wae);

        assertSame(upstream, r);
        assertEquals(418, r.getStatus());
        assertEquals("teapot", r.getEntity());
    }

    @Test
    void webApplicationExceptionDefaultResponseForwarded() {
        Response upstream = Response.status(404).build();
        WebApplicationException wae = new WebApplicationException("missing", 404);

        Response r = handler.toResponse(wae);

        assertSame(wae.getResponse(), r);
        assertEquals(404, r.getStatus());
    }

    @Test
    @SuppressWarnings("unchecked")
    void runtimeExceptionMapsTo500ProblemDetailExact() {
        Instant before = Instant.now();
        Response r = handler.toResponse(new IllegalStateException("boom"));
        Instant after = Instant.now();

        assertEquals(500, r.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, r.getMediaType());
        Object entity = r.getEntity();
        assertTrue(entity instanceof Map, String.valueOf(entity));
        Map<String, Object> body = (Map<String, Object>) entity;
        assertEquals(List.of("type", "title", "status", "detail", "error_code", "timestamp"),
                List.copyOf(body.keySet()));
        assertEquals("about:blank", body.get("type"));
        assertEquals("Internal server error", body.get("title"));
        assertEquals(500, body.get("status"));
        assertEquals("An unexpected error occurred. Please try again later.", body.get("detail"));
        assertEquals("INTERNAL_ERROR", body.get("error_code"));
        Instant ts = Instant.parse(body.get("timestamp").toString());
        assertTrue(!ts.isBefore(before) && !ts.isAfter(after), ts.toString());
        assertEquals(6, body.size());
    }

    @Test
    void plainThrowableAlsoMapsTo500() {
        Response r = handler.toResponse(new Throwable("raw"));

        assertEquals(500, r.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, r.getMediaType());
    }

    @Test
    void exceptionMessageNeverLeaksIntoProblemDetail() {
        Response r = handler.toResponse(new RuntimeException("secret-db-password-hunter2"));

        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) r.getEntity();
        assertTrue(!body.toString().contains("hunter2"), body.toString());
        assertTrue(!body.toString().contains("RuntimeException"), body.toString());
    }
}
