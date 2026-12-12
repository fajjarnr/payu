package id.payu.auth.adapter.security;

import id.payu.auth.application.metrics.BusinessMetrics;
import id.payu.auth.config.DPoPProperties;
import id.payu.cache.service.DistributedCache;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Branch characterization of {@link DPoPFilter} (loop 88) via direct
 * doFilterInternal calls with mock validator/cache/metrics and a real
 * DPoPProperties. Bound tokens are hand-built unsigned JWTs
 * (base64url segments suffice for SignedJWT.parse payload reads).
 *
 * <p>Pinned quirk (ticketed DPOP-OPPORTUNISTIC-GENERIC-001): in the
 * opportunistic branch only DPoPValidationException is caught — a raw
 * RuntimeException from the validator propagates unwrapped.
 */
class DPoPFilterTest {

    private static final String THUMB = "thumb123456789";

    private DPoPProofValidator validator;
    private DistributedCache cache;
    private BusinessMetrics metrics;
    private DPoPProperties props;
    private DPoPFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        validator = mock(DPoPProofValidator.class);
        cache = mock(DistributedCache.class);
        metrics = mock(BusinessMetrics.class);
        props = new DPoPProperties();
        props.setNonceTtlSeconds(42L);
        filter = new DPoPFilter(validator, props, cache, metrics);
        request = new MockHttpServletRequest("GET", "/api/v1/wallets");
        response = new MockHttpServletResponse();
        chain = mock(FilterChain.class);
        when(validator.validate(anyString(), anyString(), anyString(), any()))
                .thenReturn(THUMB);
    }

    private static String jwt(String payloadJson) {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String header = enc.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}"
                .getBytes(StandardCharsets.UTF_8));
        String payload = enc.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".sig";
    }

    private static String boundToken() {
        return jwt("{\"sub\":\"u1\",\"cnf\":{\"jkt\":\"" + THUMB + "\"}}");
    }

    private static String unboundToken() {
        return jwt("{\"sub\":\"u1\"}");
    }

    private void assertNonceEmitted() {
        String nonce = response.getHeader("DPoP-Nonce");
        assertThat(nonce).isNotNull();
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Object> value = ArgumentCaptor.forClass(Object.class);
        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);
        verify(cache).put(key.capture(), value.capture(), ttl.capture());
        assertThat(key.getValue()).isEqualTo("dpop:nonce:" + nonce);
        assertThat(value.getValue()).isEqualTo("1");
        assertThat(ttl.getValue()).isEqualTo(Duration.ofSeconds(42));
        verify(metrics).recordDpopNonceRetry();
    }

    @Test
    void disabledPassesThroughUntouched() throws Exception {
        props.setEnabled(false);
        request.addHeader("Authorization", "DPoP whatever");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(validator);
    }

    @Test
    void noAuthHeadersPassesThrough() throws Exception {
        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(validator);
    }

    @Test
    void bearerUnboundWithoutProofPassesThrough() throws Exception {
        request.addHeader("Authorization", "Bearer " + unboundToken());

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(validator);
    }

    @Test
    void bearerUnboundWithInvalidProofRejectedSanitizedWithNonce() throws Exception {
        request.addHeader("Authorization", "Bearer " + unboundToken());
        request.addHeader("DPoP", "proof");
        when(validator.validate(eq("proof"), anyString(), anyString(), any()))
                .thenThrow(new DPoPProofValidator.DPoPValidationException("bad \"proof\"\nline\rx"));

        filter.doFilterInternal(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate"))
                .isEqualTo("DPoP error=\"invalid_dpop_proof\", error_description=\"bad 'proof' line x\"");
        assertNonceEmitted();
        verify(metrics).recordDpopInvalid();
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void opportunisticGenericExceptionPlain401WithoutNonce() throws Exception {
        // DPOP-OPPORTUNISTIC-GENERIC-001 fixed: generic validator exceptions in
        // the opportunistic branch mirror the required branch exactly — plain
        // 401 (no description), no nonce, metric once, chain never called.
        request.addHeader("Authorization", "Bearer " + unboundToken());
        request.addHeader("DPoP", "proof");
        when(validator.validate(anyString(), anyString(), anyString(), any()))
                .thenThrow(new RuntimeException("boom"));

        filter.doFilterInternal(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate"))
                .isEqualTo("DPoP error=\"invalid_dpop_proof\"");
        assertThat(response.getHeader("DPoP-Nonce")).isNull();
        verify(cache, never()).put(anyString(), any(), any(java.time.Duration.class));
        verify(metrics).recordDpopInvalid();
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void dpopSchemeWithoutProofRejectedWithNonce() throws Exception {
        request.addHeader("Authorization", "DPoP " + unboundToken());

        filter.doFilterInternal(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate"))
                .isEqualTo("DPoP error=\"invalid_dpop_proof\", error_description=\"DPoP proof required\"");
        assertNonceEmitted();
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void requiredBranchGenericExceptionPlain401WithoutNonce() throws Exception {
        request.addHeader("Authorization", "DPoP " + unboundToken());
        request.addHeader("DPoP", "proof");
        when(validator.validate(anyString(), anyString(), anyString(), any()))
                .thenThrow(new IllegalStateException("parse fail"));

        filter.doFilterInternal(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate"))
                .isEqualTo("DPoP error=\"invalid_dpop_proof\"");
        assertThat(response.getHeader("DPoP-Nonce")).isNull();
        verify(cache, never()).put(anyString(), any(), any(Duration.class));
    }

    @Test
    void boundTokenValidProofMatchingJktPasses() throws Exception {
        request.addHeader("Authorization", "Bearer " + boundToken());
        request.addHeader("DPoP", "proof");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void boundTokenJktMismatchRejectedWithoutNonce() throws Exception {
        request.addHeader("Authorization", "Bearer " + boundToken());
        request.addHeader("DPoP", "proof");
        when(validator.validate(anyString(), anyString(), anyString(), any()))
                .thenReturn("other-thumb");

        filter.doFilterInternal(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate"))
                .isEqualTo("DPoP error=\"invalid_dpop_proof\", error_description=\"cnf mismatch\"");
        assertThat(response.getHeader("DPoP-Nonce")).isNull();
        verify(cache, never()).put(anyString(), any(), any(Duration.class));
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void boundTokenNotRequiredWhenPropertyDisabled() throws Exception {
        props.setRequireForBoundTokens(false);
        request.addHeader("Authorization", "Bearer " + boundToken());

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(validator);
    }

    @Test
    void noTokenRefreshPathInvalidProofIs400WithNonce() throws Exception {
        request.setRequestURI("/api/auth/refresh");
        request.addHeader("DPoP", "proof");
        when(validator.validate(eq("proof"), anyString(), anyString(), eq(null)))
                .thenThrow(new DPoPProofValidator.DPoPValidationException("stale"));

        filter.doFilterInternal(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("WWW-Authenticate"))
                .isEqualTo("DPoP error=\"invalid_dpop_proof\", error_description=\"stale\"");
        assertNonceEmitted();
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void noTokenNonRefreshPathProofIgnored() throws Exception {
        request.addHeader("DPoP", "proof");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(validator);
    }

    @Test
    void lowercaseSchemeAndBareDpopWordLeaveTokenNull() throws Exception {
        request.addHeader("Authorization", "dpop abc");
        filter.doFilterInternal(request, response, chain);
        verify(chain).doFilter(request, response);
        verifyNoInteractions(validator);
    }

    @Test
    void dpopSchemeEmptyTokenValidatesWithEmptyString() throws Exception {
        request.addHeader("Authorization", "DPoP ");
        request.addHeader("DPoP", "proof");

        filter.doFilterInternal(request, response, chain);

        verify(validator).validate("proof", "GET",
                "http://localhost/api/v1/wallets", "");
        verify(chain).doFilter(request, response);
    }
}
