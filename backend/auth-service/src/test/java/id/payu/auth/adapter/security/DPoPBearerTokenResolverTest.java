package id.payu.auth.adapter.security;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization tests for DPoPBearerTokenResolver (ADR-0062): Spring's
 * DefaultBearerTokenResolver only handles the Bearer scheme, so DPoP tokens
 * would otherwise be treated as anonymous. Plain instantiation, HttpServletRequest
 * is the only mock (input port); no Spring context.
 */
class DPoPBearerTokenResolverTest {

    private final DPoPBearerTokenResolver resolver = new DPoPBearerTokenResolver();

    private HttpServletRequest requestWithAuthorization(String headerValue) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn(headerValue);
        return request;
    }

    @Test
    void dpopScheme_returnsTrimmedToken() {
        assertEquals("abc", resolver.resolve(requestWithAuthorization("DPoP abc")));
        assertEquals("abc", resolver.resolve(requestWithAuthorization("DPoP  abc ")));
    }

    @Test
    void bearerScheme_returnsTrimmedToken() {
        assertEquals("xyz", resolver.resolve(requestWithAuthorization("Bearer xyz")));
        assertEquals("xyz", resolver.resolve(requestWithAuthorization("Bearer  xyz ")));
    }

    @Test
    void missingHeader_delegatesAndReturnsNull() {
        assertNull(resolver.resolve(requestWithAuthorization(null)));
    }

    @Test
    void nonBearerNonDpopScheme_delegatesAndReturnsNull() {
        assertNull(resolver.resolve(requestWithAuthorization("Basic xyz")));
    }

    @Test
    void dpopWithoutTrailingSpace_fallsThroughToDelegate() {
        assertNull(resolver.resolve(requestWithAuthorization("DPoP")));
    }

    @Test
    void dpopSchemeWithEmptyToken_returnsEmptyString() {
        assertEquals("", resolver.resolve(requestWithAuthorization("DPoP ")));
    }
}
