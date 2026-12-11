package id.payu.gateway.adapter.filter;

import id.payu.gateway.config.GatewayConfig;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain-unit characterization of {@link ResponseCompressionFilter}
 * (loop 90). String-entity success cases are ASCII-only and compared
 * against same-JVM getBytes() (platform charset at :70 is ticketed
 * COMPRESS-CHARSET-001, not pinned beyond ASCII). Accept-Encoding
 * matching is substring-based ("xgzip" compresses) —
 * ACCEPT-ENCODING-SUBSTRING-001. Dead config note: algorithms/level/
 * mimeTypes in CompressionConfig are never read by this filter
 * (COMPRESSION-CONFIG-DEAD-001); only enabled/minSize are stubbed.
 */
class ResponseCompressionFilterUnitTest {

    private GatewayConfig.CompressionConfig compression;
    private ResponseCompressionFilter filter;

    @BeforeEach
    void setUp() {
        GatewayConfig config = mock(GatewayConfig.class);
        compression = mock(GatewayConfig.CompressionConfig.class);
        when(config.compression()).thenReturn(compression);
        when(compression.enabled()).thenReturn(true);
        when(compression.minSize()).thenReturn(100);
        filter = new ResponseCompressionFilter();
        filter.config = config;
    }

    private ContainerRequestContext request(String acceptEncoding) {
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        when(request.getHeaderString(any(String.class))).thenAnswer(inv ->
                "Accept-Encoding".equals(inv.getArgument(0)) ? acceptEncoding : null);
        return request;
    }

    private ContainerResponseContext response(Object entity, MediaType mediaType,
                                              MultivaluedMap<String, Object> headers,
                                              AtomicReference<Object> replaced) {
        ContainerResponseContext response = mock(ContainerResponseContext.class);
        when(response.getHeaders()).thenReturn(headers);
        when(response.getEntity()).thenReturn(entity);
        when(response.getMediaType()).thenReturn(mediaType);
        doAnswer(inv -> {
            replaced.set(inv.getArgument(0));
            return null;
        }).when(response).setEntity(any());
        return response;
    }

    private byte[] gunzip(byte[] compressed) throws Exception {
        return new GZIPInputStream(new ByteArrayInputStream(compressed)).readAllBytes();
    }

    @Test
    void disabledSkips() throws Exception {
        when(compression.enabled()).thenReturn(false);
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response("a".repeat(500),
                MediaType.APPLICATION_JSON_TYPE, headers, replaced);

        filter.filter(request("gzip"), response);

        assertNull(replaced.get());
    }

    @Test
    void alreadyEncodedSkips() throws Exception {
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        headers.putSingle("Content-Encoding", "br");
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response("a".repeat(500),
                MediaType.APPLICATION_JSON_TYPE, headers, replaced);

        filter.filter(request("gzip"), response);

        assertNull(replaced.get());
        assertEquals("br", headers.getFirst("Content-Encoding"));
    }

    @Test
    void missingGzipAcceptEncodingSkipsAndSubstringQuirkProceeds() throws Exception {
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response("a".repeat(500),
                MediaType.APPLICATION_JSON_TYPE, headers, replaced);

        filter.filter(request(null), response);
        assertNull(replaced.get());
        filter.filter(request("br"), response);
        assertNull(replaced.get());

        // Substring match: "xgzip" contains "gzip" (ACCEPT-ENCODING-SUBSTRING-001).
        filter.filter(request("xgzip"), response);
        assertNotNull(replaced.get());
    }

    @Test
    void nonCompressibleAndNullMediaTypeSkip() throws Exception {
        AtomicReference<Object> replaced = new AtomicReference<>();

        filter.filter(request("gzip"), response("a".repeat(500),
                MediaType.valueOf("image/png"), new MultivaluedHashMap<>(), replaced));
        assertNull(replaced.get());

        filter.filter(request("gzip"), response("a".repeat(500),
                null, new MultivaluedHashMap<>(), replaced));
        assertNull(replaced.get());
    }

    @Test
    void nullAndUnsupportedEntityTypesSkip() throws Exception {
        AtomicReference<Object> replaced = new AtomicReference<>();

        filter.filter(request("gzip"), response(null,
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced));
        assertNull(replaced.get());

        filter.filter(request("gzip"), response(42,
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced));
        assertNull(replaced.get());
    }

    @Test
    void belowMinSizeSkipsExactMinSizeProceeds() throws Exception {
        AtomicReference<Object> replaced = new AtomicReference<>();

        filter.filter(request("gzip"), response("a".repeat(99),
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced));
        assertNull(replaced.get());

        filter.filter(request("gzip"), response("a".repeat(100),
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced));
        assertNotNull(replaced.get());
    }

    @Test
    void compressesStringEntityWithCharsetParamMediaTypeAndRoundtrips() throws Exception {
        String original = "hello-payu-".repeat(50);
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response(original,
                MediaType.APPLICATION_JSON_TYPE.withCharset("UTF-8"), headers, replaced);

        filter.filter(request("gzip"), response);

        byte[] compressed = (byte[]) replaced.get();
        assertArrayEquals(original.getBytes(StandardCharsets.UTF_8), gunzip(compressed));
        assertEquals("gzip", headers.getFirst("Content-Encoding"));
        assertEquals(compressed.length, headers.getFirst("Content-Length"));
    }

    @Test
    void compressesByteArrayEntity() throws Exception {
        byte[] original = "binary-".repeat(200).getBytes(StandardCharsets.UTF_8);
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response(original,
                MediaType.APPLICATION_JSON_TYPE, headers, replaced);

        filter.filter(request("gzip"), response);

        assertArrayEquals(original, gunzip((byte[]) replaced.get()));
    }

    @Test
    void incompressiblePayloadLeftUntouched() throws Exception {
        byte[] random = new byte[2048];
        new Random(42).nextBytes(random);
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response(random,
                MediaType.APPLICATION_JSON_TYPE, headers, replaced);

        filter.filter(request("gzip"), response);

        assertNull(replaced.get());
        assertNull(headers.getFirst("Content-Encoding"));
    }

    @Test
    void setEntityFailureIsSwallowed() throws Exception {
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        ContainerResponseContext response = mock(ContainerResponseContext.class);
        when(response.getHeaders()).thenReturn(headers);
        when(response.getEntity()).thenReturn("a".repeat(500));
        when(response.getMediaType()).thenReturn(MediaType.APPLICATION_JSON_TYPE);
        doThrow(new RuntimeException("boom")).when(response).setEntity(any());

        assertDoesNotThrow(() -> filter.filter(request("gzip"), response));
        verify(response).setEntity(any());
    }
}
