package id.payu.quarkus.commons.filter;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link SecurityHeadersFilter} (loop 78) with
 * java.lang.reflect.Proxy context fakes (this module has no Mockito):
 * the response context returns a real MultivaluedHashMap from the
 * jakarta.ws.rs-api jar, so assertions are on final header state.
 */
class SecurityHeadersFilterTest {

    private final SecurityHeadersFilter filter = new SecurityHeadersFilter();

    private ContainerRequestContext requestContext(String authorization) {
        return (ContainerRequestContext) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ContainerRequestContext.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getHeaderString" -> "Authorization".equals(args[0]) ? authorization : null;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private ContainerResponseContext responseContext(MultivaluedMap<String, Object> headers) {
        return (ContainerResponseContext) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ContainerResponseContext.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getHeaders" -> headers;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private MultivaluedMap<String, Object> run(String authorization) throws Exception {
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        filter.filter(requestContext(authorization), responseContext(headers));
        return headers;
    }

    private void assertAlwaysOnHeaders(MultivaluedMap<String, Object> headers) {
        assertThat(headers.getFirst("Strict-Transport-Security"))
                .isEqualTo("max-age=31536000; includeSubDomains");
        assertThat(headers.getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(headers.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(headers.getFirst("Content-Security-Policy"))
                .isEqualTo("default-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'");
        assertThat(headers.getFirst("X-XSS-Protection")).isEqualTo("1; mode=block");
        assertThat(headers.getFirst("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(headers.getFirst("Permissions-Policy"))
                .isEqualTo("geolocation=(), microphone=(), camera=(), payment=(), usb=()");
    }

    @Test
    void withoutAuthorizationSetsSevenSecurityHeadersOnly() throws Exception {
        MultivaluedMap<String, Object> headers = run(null);

        assertAlwaysOnHeaders(headers);
        assertThat(headers.keySet()).containsExactlyInAnyOrder(
                "Strict-Transport-Security", "X-Frame-Options", "X-Content-Type-Options",
                "Content-Security-Policy", "X-XSS-Protection", "Referrer-Policy", "Permissions-Policy");
        assertThat(headers.getFirst("Cache-Control")).isNull();
    }

    @Test
    void withAuthorizationAddsNoStoreCacheHeaders() throws Exception {
        MultivaluedMap<String, Object> headers = run("Bearer abc123");

        assertAlwaysOnHeaders(headers);
        assertThat(headers.getFirst("Cache-Control"))
                .isEqualTo("no-store, no-cache, must-revalidate, private");
        assertThat(headers.getFirst("Pragma")).isEqualTo("no-cache");
        assertThat(headers.getFirst("Expires")).isEqualTo("0");
        assertThat(headers.keySet()).hasSize(10);
    }

    @Test
    void headersUsePutSingleSemantics() throws Exception {
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        headers.putSingle("X-Frame-Options", "SAMEORIGIN");
        filter.filter(requestContext(null), responseContext(headers));

        // putSingle replaces: seeded SAMEORIGIN is gone, exactly one DENY remains.
        assertThat(headers.get("X-Frame-Options")).isEqualTo(List.of("DENY"));
    }
}
