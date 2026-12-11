package id.payu.gateway.adapter.filter;

import id.payu.gateway.config.GatewayConfig;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain-unit characterization of the branches of {@link RequestSigningFilter}
 * not covered by the existing @QuarkusTest IT (loop 88), mirroring the
 * IdempotencyFilterUnitTest harness (manual mocks, direct field assign,
 * abortWith capture, JUnit assertions — this module has no AssertJ).
 * Prod dormancy note: application.yaml sets required-paths to a
 * never-matching pattern deliberately (PARTNER-001/006); these pins
 * characterize the filter mechanism, not prod exposure.
 */
class RequestSigningFilterUnitTest {

    private static final String SECRET_B64 = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private static final String PATH = "/v1/partner/payments";

    private GatewayConfig.RequestSigningConfig signing;
    private RequestSigningFilter filter;
    private AtomicReference<Response> aborted;
    private Map<String, String> headers;
    private byte[] body;
    private boolean hasEntity;

    @BeforeEach
    void setUp() {
        GatewayConfig config = mock(GatewayConfig.class);
        signing = mock(GatewayConfig.RequestSigningConfig.class);
        when(config.requestSigning()).thenReturn(signing);
        when(signing.enabled()).thenReturn(true);
        when(signing.requiredPaths()).thenReturn(List.of("/v1/partner/*"));
        when(signing.toleranceSeconds()).thenReturn(300L);
        when(signing.headerName()).thenReturn("X-Signature");
        when(signing.timestampHeader()).thenReturn("X-Timestamp");
        when(signing.algorithm()).thenReturn("HmacSHA256");
        when(signing.partnerKeys()).thenReturn(Map.of("partner-1", SECRET_B64));
        filter = new RequestSigningFilter();
        filter.config = config;
        headers = new HashMap<>();
        body = null;
        hasEntity = false;
    }

    private ContainerRequestContext request(String path) {
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        UriInfo uriInfo = mock(UriInfo.class);
        when(request.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getPath()).thenReturn(path);
        when(uriInfo.getRequestUri()).thenReturn(URI.create(path.startsWith("/") ? path : "/" + path));
        when(request.getMethod()).thenReturn("POST");
        when(request.getHeaderString(any(String.class))).thenAnswer(inv -> headers.get(inv.getArgument(0)));
        when(request.hasEntity()).thenReturn(hasEntity);
        if (hasEntity) {
            when(request.getEntityStream()).thenReturn(new ByteArrayInputStream(body));
        }
        aborted = new AtomicReference<>();
        doAnswer(inv -> {
            aborted.set(inv.getArgument(0));
            return null;
        }).when(request).abortWith(any(Response.class));
        return request;
    }

    private String signature(String method, String uriPath, String timestamp, byte[] rawBody) throws Exception {
        StringBuilder payload = new StringBuilder()
                .append(method).append("\n").append(uriPath).append("\n").append(timestamp).append("\n");
        if (rawBody != null) {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(rawBody);
            payload.append(Base64.getEncoder().encodeToString(hash));
        }
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(SECRET_B64), "HmacSHA256"));
        return Base64.getEncoder().encodeToString(
                mac.doFinal(payload.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> abortEntity() {
        assertNotNull(aborted.get());
        return (Map<String, Object>) aborted.get().getEntity();
    }

    private void validSignedHeaders(String path, byte[] rawBody) throws Exception {
        String ts = String.valueOf(Instant.now().getEpochSecond());
        headers.put("X-Signature", signature("POST", path, ts, rawBody));
        headers.put("X-Timestamp", ts);
        headers.put("X-Partner-Id", "partner-1");
    }

    @Test
    void disabledPassesEvenOnRequiredPathWithoutHeaders() {
        when(signing.enabled()).thenReturn(false);

        filter.filter(request(PATH));

        assertNull(aborted.get());
    }

    @Test
    void nonMatchingPathPassesWithoutHeaders() {
        filter.filter(request("/v1/public/info"));

        assertNull(aborted.get());
    }

    @Test
    void missingSignatureAborts401() {
        filter.filter(request(PATH));

        assertEquals(401, aborted.get().getStatus());
        assertEquals("MISSING_SIGNATURE", abortEntity().get("error"));
    }

    @Test
    void missingTimestampAborts401() {
        headers.put("X-Signature", "sig");

        filter.filter(request(PATH));

        assertEquals(401, aborted.get().getStatus());
        assertEquals("MISSING_TIMESTAMP", abortEntity().get("error"));
    }

    @Test
    void malformedTimestampAborts400() {
        headers.put("X-Signature", "sig");
        headers.put("X-Timestamp", "not-a-number");

        filter.filter(request(PATH));

        assertEquals(400, aborted.get().getStatus());
        assertEquals("INVALID_TIMESTAMP_FORMAT", abortEntity().get("error"));
    }

    @Test
    void staleTimestampAborts401WithToleranceInEntity() {
        headers.put("X-Signature", "sig");
        headers.put("X-Timestamp", String.valueOf(Instant.now().getEpochSecond() - 301));

        filter.filter(request(PATH));

        assertEquals(401, aborted.get().getStatus());
        assertEquals("INVALID_TIMESTAMP", abortEntity().get("error"));
        assertEquals(300L, abortEntity().get("toleranceSeconds"));
    }

    @Test
    void missingPartnerAborts401() {
        headers.put("X-Signature", "sig");
        headers.put("X-Timestamp", String.valueOf(Instant.now().getEpochSecond()));

        filter.filter(request(PATH));

        assertEquals(401, aborted.get().getStatus());
        assertEquals("MISSING_PARTNER_ID", abortEntity().get("error"));
    }

    @Test
    void unknownPartnerAborts401() {
        headers.put("X-Signature", "sig");
        headers.put("X-Timestamp", String.valueOf(Instant.now().getEpochSecond()));
        headers.put("X-Partner-Id", "ghost");

        filter.filter(request(PATH));

        assertEquals(401, aborted.get().getStatus());
        assertEquals("UNKNOWN_PARTNER", abortEntity().get("error"));
    }

    @Test
    void badBase64SecretAborts500() {
        when(signing.partnerKeys()).thenReturn(Map.of("partner-1", "!!!not-base64!!!"));
        headers.put("X-Signature", "sig");
        headers.put("X-Timestamp", String.valueOf(Instant.now().getEpochSecond()));
        headers.put("X-Partner-Id", "partner-1");

        filter.filter(request(PATH));

        assertEquals(500, aborted.get().getStatus());
        assertEquals("SIGNATURE_ERROR", abortEntity().get("error"));
    }

    @Test
    void wrongSignatureAborts401() {
        headers.put("X-Signature", "wrong");
        headers.put("X-Timestamp", String.valueOf(Instant.now().getEpochSecond()));
        headers.put("X-Partner-Id", "partner-1");

        filter.filter(request(PATH));

        assertEquals(401, aborted.get().getStatus());
        assertEquals("INVALID_SIGNATURE", abortEntity().get("error"));
    }

    @Test
    void validSignatureWithBodyPassesAndResetsEntityStream() throws Exception {
        hasEntity = true;
        body = "{\"amount\":100}".getBytes(StandardCharsets.UTF_8);
        validSignedHeaders(PATH, body);
        ContainerRequestContext request = request(PATH);

        filter.filter(request);

        assertNull(aborted.get());
        org.mockito.ArgumentCaptor<InputStream> stream = org.mockito.ArgumentCaptor.forClass(InputStream.class);
        verify(request).setEntityStream(stream.capture());
        assertArrayEquals(body, stream.getValue().readAllBytes());
    }

    @Test
    void validSignatureWithoutEntityPasses() throws Exception {
        validSignedHeaders(PATH, null);

        filter.filter(request(PATH));

        assertNull(aborted.get());
    }

    @Test
    void patternDotIsUnescapedRegexQuirk() {
        when(signing.requiredPaths()).thenReturn(List.of("/v1.0/*"));

        // "/v1x0/..." matches regex /v1.0/.* because '.' is unescaped.
        filter.filter(request("/v1x0/anything"));

        assertNotNull(aborted.get());
        assertEquals("MISSING_SIGNATURE", abortEntity().get("error"));
    }

    @Test
    void slashLessPathDoesNotMatchLeadingSlashPattern() {
        when(signing.requiredPaths()).thenReturn(List.of("/api/v1/partners/*"));

        filter.filter(request("api/v1/partners/test"));

        assertNull(aborted.get());
    }
}
