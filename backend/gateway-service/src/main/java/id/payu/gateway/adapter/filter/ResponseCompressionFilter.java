package id.payu.gateway.adapter.filter;

import id.payu.gateway.config.GatewayConfig;
import io.quarkus.logging.Log;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.ext.Provider;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Filter to compress response bodies using gzip.
 * Checks client's Accept-Encoding header and compresses if supported.
 */
@Provider
@ApplicationScoped
@Priority(Priorities.ENTITY_CODER)
public class ResponseCompressionFilter implements ContainerResponseFilter {

    private static final String GZIP = "gzip";
    private static final Set<String> COMPRESSIBLE_TYPES = Set.of(
        "application/json",
        "application/xml",
        "text/html",
        "text/plain",
        "text/css",
        "text/javascript",
        "application/javascript"
    );

    @Inject
    GatewayConfig config;

    @Override
    public void filter(ContainerRequestContext requestContext, ContainerResponseContext responseContext) throws IOException {
        if (!config.compression().enabled()) {
            return;
        }

        if (responseContext.getHeaders().containsKey(HttpHeaders.CONTENT_ENCODING)) {
            return;
        }

        // COMPRESSION-CONFIG-DEAD-001: honor configured algorithms. Only gzip
        // is implemented; advertising other algorithms (e.g. "br" in yaml)
        // must not pretend they are applied. Null list = back-compat proceed.
        List<String> algorithms = config.compression().algorithms();
        if (algorithms != null && algorithms.stream()
                .noneMatch(a -> a != null && GZIP.equalsIgnoreCase(a.trim()))) {
            return;
        }

        String acceptEncoding = requestContext.getHeaderString(HttpHeaders.ACCEPT_ENCODING);
        if (!acceptsGzip(acceptEncoding)) {
            return;
        }

        jakarta.ws.rs.core.MediaType mediaType = responseContext.getMediaType();
        String contentType = mediaType != null ? mediaType.toString() : "";
        if (!isCompressibleType(contentType)) {
            return;
        }

        Object entity = responseContext.getEntity();
        if (entity == null) {
            return;
        }

        byte[] responseBytes;
        if (entity instanceof String) {
            // COMPRESS-CHARSET-001: encode with the declared media-type
            // charset (UTF-8 fallback), never the platform charset.
            responseBytes = ((String) entity).getBytes(charsetOf(mediaType));
        } else if (entity instanceof byte[]) {
            responseBytes = (byte[]) entity;
        } else {
            return;
        }

        if (responseBytes.length < config.compression().minSize()) {
            return;
        }

        int level = Math.max(0, Math.min(9, config.compression().level()));
        try {
            byte[] compressedBytes = gzipCompress(responseBytes, level);

            if (compressedBytes.length < responseBytes.length) {
                responseContext.setEntity(compressedBytes);
                responseContext.getHeaders().putSingle(HttpHeaders.CONTENT_ENCODING, GZIP);
                responseContext.getHeaders().putSingle(HttpHeaders.CONTENT_LENGTH, compressedBytes.length);

                double reduction = (1 - (double) compressedBytes.length / responseBytes.length) * 100;
                Log.debug(String.format("Compressed response: %d -> %d bytes (%.1f%% reduction)",
                    responseBytes.length, compressedBytes.length, reduction));
            }
        } catch (Exception e) {
            Log.warnf(e, "Compression failed, sending uncompressed response");
        }
    }

    private boolean isCompressibleType(String contentType) {
        // COMPRESSION-CONFIG-DEAD-001: configured mime-types drive the check;
        // null/empty falls back to the historical hardcoded set.
        List<String> configured = config.compression().mimeTypes();
        String lowered = contentType.toLowerCase(Locale.ROOT);
        if (configured == null || configured.isEmpty()) {
            return COMPRESSIBLE_TYPES.stream().anyMatch(lowered::startsWith);
        }
        return configured.stream()
            .filter(java.util.Objects::nonNull)
            .map(t -> t.trim().toLowerCase(Locale.ROOT))
            .filter(t -> !t.isEmpty())
            .anyMatch(lowered::startsWith);
    }

    // ACCEPT-ENCODING-SUBSTRING-001: token-parse Accept-Encoding (comma
    // separated, case-insensitive, parameters stripped). A gzip token with
    // q=0 is an explicit refusal and does not count. "*" stays unsupported
    // by design (conscious deferral, pinned in tests).
    private boolean acceptsGzip(String acceptEncoding) {
        if (acceptEncoding == null) {
            return false;
        }
        for (String part : acceptEncoding.split(",")) {
            String[] segments = part.split(";");
            if (!GZIP.equalsIgnoreCase(segments[0].trim())) {
                continue;
            }
            boolean refused = false;
            for (int i = 1; i < segments.length; i++) {
                String param = segments[i].trim();
                if (param.toLowerCase(Locale.ROOT).startsWith("q=")) {
                    try {
                        if (Double.parseDouble(param.substring(2).trim()) == 0.0) {
                            refused = true;
                        }
                    } catch (NumberFormatException ignored) {
                        // Malformed qvalue: treat token as acceptable.
                    }
                }
            }
            if (!refused) {
                return true;
            }
        }
        return false;
    }

    private static Charset charsetOf(jakarta.ws.rs.core.MediaType mediaType) {
        // jakarta.ws.rs.core.MediaType exposes parameters, not a charset
        // accessor; the "charset" parameter wins over the UTF-8 fallback.
        if (mediaType == null) {
            return StandardCharsets.UTF_8;
        }
        String charset = mediaType.getParameters().get("charset");
        if (charset == null || charset.isBlank()) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName(charset.trim());
        } catch (RuntimeException e) {
            return StandardCharsets.UTF_8;
        }
    }

    // GZIPOutputStream offers no compression-level API (verified via javap:
    // constructors are (Out), (Out,int bufferSize), (Out,boolean) only), so
    // level wiring needs manual gzip framing around a raw Deflater:
    // 10-byte header + raw deflate stream + CRC32/ISIZE trailer (RFC 1952).
    // Roundtrip correctness is pinned by tests via GZIPInputStream.
    private static byte[] gzipCompress(byte[] input, int level) throws IOException {
        CRC32 crc = new CRC32();
        crc.update(input);
        Deflater deflater = new Deflater(level, true);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            out.write(new byte[] {
                    0x1f, (byte) 0x8b, 0x08, 0x00, 0, 0, 0, 0, 0, (byte) 0xff });
            deflater.setInput(input);
            deflater.finish();
            byte[] buffer = new byte[512];
            while (!deflater.finished()) {
                int produced = deflater.deflate(buffer);
                out.write(buffer, 0, produced);
            }
            writeIntLE(out, (int) crc.getValue());
            writeIntLE(out, input.length);
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static void writeIntLE(ByteArrayOutputStream out, int value) {
        out.write(value & 0xff);
        out.write((value >>> 8) & 0xff);
        out.write((value >>> 16) & 0xff);
        out.write((value >>> 24) & 0xff);
    }
}
