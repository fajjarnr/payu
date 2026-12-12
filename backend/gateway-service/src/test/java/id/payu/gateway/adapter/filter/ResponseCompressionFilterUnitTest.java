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
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
 * (loop 90), fixed in loop 145: String entities encode with the
 * declared media-type charset (UTF-8 fallback, COMPRESS-CHARSET-001);
 * Accept-Encoding is token-parsed with q-values honored
 * (ACCEPT-ENCODING-SUBSTRING-001; "*" stays unsupported by design);
 * algorithms/level/mimeTypes config is wired (COMPRESSION-CONFIG-DEAD-001).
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
        when(compression.algorithms()).thenReturn(List.of("gzip", "br"));
        when(compression.level()).thenReturn(6);
        when(compression.mimeTypes()).thenReturn(List.of(
                "application/json", "application/xml", "text/html", "text/plain",
                "text/css", "text/javascript", "application/javascript"));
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
    void acceptEncodingIsTokenParsedNotSubstring() throws Exception {
        // ACCEPT-ENCODING-SUBSTRING-001 fixed: token match, case-insensitive,
        // q=0 refused, "*" deliberately unsupported (conscious deferral).
        String payload = "a".repeat(500);

        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response(payload,
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced);
        filter.filter(request(null), response);
        assertNull(replaced.get());
        filter.filter(request("br"), response);
        assertNull(replaced.get());
        // Substring trap: "xgzip" is not the gzip token.
        filter.filter(request("xgzip"), response);
        assertNull(replaced.get());
        // Explicit refusal q=0.
        filter.filter(request("gzip;q=0"), response);
        assertNull(replaced.get());
        // Wildcard-only: deferred by design (no token semantics).
        filter.filter(request("*"), response);
        assertNull(replaced.get());

        // Case-insensitive exact token proceeds.
        AtomicReference<Object> upperReplaced = new AtomicReference<>();
        filter.filter(request("GZIP"), response(payload,
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), upperReplaced));
        assertNotNull(upperReplaced.get());

        // Multi-token with q parameter proceeds.
        AtomicReference<Object> multiReplaced = new AtomicReference<>();
        filter.filter(request("br, gzip;q=0.5"), response(payload,
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), multiReplaced));
        assertNotNull(multiReplaced.get());
    }

    @Test
    void stringEntityUsesDeclaredMediaTypeCharset() throws Exception {
        // COMPRESS-CHARSET-001 fixed: declared charset wins (ISO-8859-1 here,
        // discriminating even though Java 25 platform charset is UTF-8);
        // UTF-8 remains the fallback when undeclared (existing roundtrip).
        String original = "café-payu-".repeat(100);
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response(original,
                MediaType.APPLICATION_JSON_TYPE.withCharset("ISO-8859-1"),
                new MultivaluedHashMap<>(), replaced);

        filter.filter(request("gzip"), response);

        assertArrayEquals(original.getBytes(Charset.forName("ISO-8859-1")),
                gunzip((byte[]) replaced.get()));
    }

    @Test
    void nullAlgorithmsAndMimeTypesFallBackToDefaults() throws Exception {
        // Back-compat branches: absent config lists behave as before
        // (gzip allowed, hardcoded compressible types).
        when(compression.algorithms()).thenReturn(null);
        when(compression.mimeTypes()).thenReturn(null);
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response("a".repeat(500),
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced);

        filter.filter(request("gzip"), response);

        assertNotNull(replaced.get());
    }

    @Test
    void algorithmsWithoutGzipSkipsCompression() throws Exception {
        when(compression.algorithms()).thenReturn(List.of("br"));
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response("a".repeat(500),
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced);

        filter.filter(request("gzip"), response);

        assertNull(replaced.get());
    }

    @Test
    void mimeTypesExcludingJsonSkipsCompression() throws Exception {
        when(compression.mimeTypes()).thenReturn(List.of("text/plain"));
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response("a".repeat(500),
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced);

        filter.filter(request("gzip"), response);

        assertNull(replaced.get());
    }

    @Test
    void blankMimeTypeEntriesDoNotMatchEverything() throws Exception {
        // Auditor must-fix: a blank configured entry trims to "" and
        // startsWith("") matches every media type — blank-only config must
        // fail closed (no compression), never widen the allowlist.
        when(compression.mimeTypes()).thenReturn(List.of("", "  "));
        AtomicReference<Object> replaced = new AtomicReference<>();
        ContainerResponseContext response = response("a".repeat(500),
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), replaced);

        filter.filter(request("gzip"), response);

        assertNull(replaced.get());
    }

    @Test
    void higherLevelProducesNoLargerOutputOnRepetitivePayload() throws Exception {
        // Multi-KB repetitive fixture: level monotonicity is deterministic here;
        // roundtrip equality remains the primary correctness check.
        String payload = "payu-gateway-".repeat(800);

        when(compression.level()).thenReturn(1);
        AtomicReference<Object> level1Replaced = new AtomicReference<>();
        filter.filter(request("gzip"), response(payload,
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), level1Replaced));
        byte[] level1 = (byte[]) level1Replaced.get();
        assertArrayEquals(payload.getBytes(StandardCharsets.UTF_8), gunzip(level1));

        when(compression.level()).thenReturn(9);
        AtomicReference<Object> level9Replaced = new AtomicReference<>();
        filter.filter(request("gzip"), response(payload,
                MediaType.APPLICATION_JSON_TYPE, new MultivaluedHashMap<>(), level9Replaced));
        byte[] level9 = (byte[]) level9Replaced.get();
        assertArrayEquals(payload.getBytes(StandardCharsets.UTF_8), gunzip(level9));

        assertNotNull(level1);
        assertNotNull(level9);
        assertEquals(true, level9.length <= level1.length);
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
