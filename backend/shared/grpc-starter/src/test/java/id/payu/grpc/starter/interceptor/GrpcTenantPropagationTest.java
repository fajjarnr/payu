package id.payu.grpc.starter.interceptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import id.payu.security.multitenancy.TenantContext;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * GRPC-TENANT-PROPAGATION-001: the server interceptor must bind the
 * caller's tenant into {@link TenantContext} for the handler (and clear
 * it afterwards), and the client interceptor must forward an explicitly
 * set tenant. Mandates from design review: SYSTEM is never propagated
 * or accepted (RLS bypass), and the header is honored only on
 * authenticated calls.
 */
class GrpcTenantPropagationTest {

    @AfterEach
    void clearContexts() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private static Jwt jwt(String subject) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject(subject)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
    }

    private JwtDecoder decoder() {
        JwtDecoder decoder = mock(JwtDecoder.class);
        when(decoder.decode("test-token")).thenReturn(jwt("user-1"));
        return decoder;
    }

    @SuppressWarnings("unchecked")
    private ServerCall<Object, Object> call() {
        ServerCall<Object, Object> call = mock(ServerCall.class);
        MethodDescriptor<Object, Object> method = mock(MethodDescriptor.class);
        when(method.getFullMethodName()).thenReturn("payu.transaction.TransactionService/GetByReference");
        when(call.getMethodDescriptor()).thenReturn(method);
        return call;
    }

    /** Handler whose listener records the tenant visible during onHalfClose. */
    @SuppressWarnings("unchecked")
    private ServerCallHandler<Object, Object> recordingHandler(AtomicReference<String> seenTenant,
                                                               AtomicReference<Boolean> seenExplicit) {
        ServerCall.Listener<Object> delegate = mock(ServerCall.Listener.class);
        doAnswer(inv -> {
            seenTenant.set(TenantContext.getTenantId());
            seenExplicit.set(TenantContext.isExplicitlySet());
            return null;
        }).when(delegate).onHalfClose();
        ServerCallHandler<Object, Object> handler = mock(ServerCallHandler.class);
        when(handler.startCall(any(), any())).thenReturn(delegate);
        return handler;
    }

    private Metadata authenticatedHeaders(String tenant) {
        Metadata headers = new Metadata();
        headers.put(GrpcAuthInterceptor.AUTHORIZATION_KEY, "Bearer test-token");
        if (tenant != null) {
            headers.put(GrpcAuthInterceptor.TENANT_ID_KEY, tenant);
        }
        return headers;
    }

    @Test
    void serverBindsTenantDuringHandlerAndClearsAfter() {
        var interceptor = new GrpcAuthInterceptor.ServerInterceptor(decoder(), false);
        AtomicReference<String> seen = new AtomicReference<>();
        AtomicReference<Boolean> seenExplicit = new AtomicReference<>();

        var listener = interceptor.interceptCall(
                call(), authenticatedHeaders("partner-tx"), recordingHandler(seen, seenExplicit));
        listener.onHalfClose();

        assertThat(seen.get()).isEqualTo("partner-tx");
        assertThat(seenExplicit.get()).isTrue();
        // Cleared on the pooled thread after the callback: no leak.
        assertThat(TenantContext.isSet()).isFalse();
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void serverSecondCallWithoutHeaderSeesUnsetTenant() {
        var interceptor = new GrpcAuthInterceptor.ServerInterceptor(decoder(), false);
        AtomicReference<String> seen = new AtomicReference<>();
        AtomicReference<Boolean> seenExplicit = new AtomicReference<>();

        interceptor.interceptCall(call(), authenticatedHeaders("partner-tx"), recordingHandler(seen, seenExplicit))
                .onHalfClose();
        assertThat(seen.get()).isEqualTo("partner-tx");

        seen.set(null);
        interceptor.interceptCall(call(), authenticatedHeaders(null), recordingHandler(seen, seenExplicit))
                .onHalfClose();
        assertThat(seen.get()).isEqualTo("default");
        assertThat(seenExplicit.get()).isFalse();
    }

    @Test
    void serverRejectsSystemTenantHeader() {
        var interceptor = new GrpcAuthInterceptor.ServerInterceptor(decoder(), false);
        AtomicReference<String> seen = new AtomicReference<>();
        AtomicReference<Boolean> seenExplicit = new AtomicReference<>();

        // Padded variant: gate must compare the trimmed value (the store
        // trims in TenantContext.setTenantId).
        interceptor.interceptCall(call(), authenticatedHeaders(" SYSTEM "), recordingHandler(seen, seenExplicit))
                .onHalfClose();

        assertThat(seen.get()).isEqualTo("default");
        assertThat(seenExplicit.get()).isFalse();
    }

    @Test
    void serverIgnoresTenantHeaderOnAnonymousCall() {
        var interceptor = new GrpcAuthInterceptor.ServerInterceptor(decoder(), false);
        AtomicReference<String> seen = new AtomicReference<>();
        AtomicReference<Boolean> seenExplicit = new AtomicReference<>();
        Metadata headers = new Metadata();
        headers.put(GrpcAuthInterceptor.TENANT_ID_KEY, "partner-tx");

        interceptor.interceptCall(call(), headers, recordingHandler(seen, seenExplicit)).onHalfClose();

        assertThat(seen.get()).isEqualTo("default");
        assertThat(seenExplicit.get()).isFalse();
    }

    @SuppressWarnings("unchecked")
    private Metadata outboundHeaders() {
        AtomicReference<Metadata> captured = new AtomicReference<>(new Metadata());
        ClientCall<Object, Object> delegate = mock(ClientCall.class);
        doAnswer(invocation -> {
            captured.set(invocation.getArgument(1));
            return null;
        }).when(delegate).start(any(), any());
        Channel channel = mock(Channel.class);
        when(channel.newCall(any(MethodDescriptor.class), any(CallOptions.class))).thenReturn(delegate);
        MethodDescriptor<Object, Object> method = mock(MethodDescriptor.class);
        new GrpcAuthInterceptor.ClientInterceptor()
                .interceptCall(method, CallOptions.DEFAULT, channel)
                .start(mock(ClientCall.Listener.class), new Metadata());
        return captured.get();
    }

    @Test
    void clientSendsExplicitTenantOnly() {
        TenantContext.setTenantId("partner-tx");
        assertThat(outboundHeaders().get(GrpcAuthInterceptor.TENANT_ID_KEY)).isEqualTo("partner-tx");

        TenantContext.clear();
        assertThat(outboundHeaders().get(GrpcAuthInterceptor.TENANT_ID_KEY)).isNull();

        TenantContext.setTenantId("SYSTEM");
        assertThat(outboundHeaders().get(GrpcAuthInterceptor.TENANT_ID_KEY)).isNull();
    }
}
