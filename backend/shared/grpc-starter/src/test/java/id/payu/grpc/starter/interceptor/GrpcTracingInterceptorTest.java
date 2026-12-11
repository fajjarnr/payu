package id.payu.grpc.starter.interceptor;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.MDC;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link GrpcTracingInterceptor} (loop 60): client
 * propagates MDC trace/span headers (+ always sampled=1); server propagates
 * incoming (or generated) ids to the handler via gRPC Context. The MDC
 * gap during callbacks is pinned as a deferred defect (GRPC-TRACING-MDC-001).
 */
class GrpcTracingInterceptorTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @SuppressWarnings("unchecked")
    private void startClient(Metadata headers) {
        ClientCall<Object, Object> delegate = mock(ClientCall.class);
        Channel channel = mock(Channel.class);
        when(channel.newCall(any(), any())).thenReturn(delegate);
        MethodDescriptor<Object, Object> method = mock(MethodDescriptor.class);
        when(method.getFullMethodName()).thenReturn("payu.wallet.WalletService/GetBalance");

        GrpcTracingInterceptor.ClientInterceptor interceptor =
                new GrpcTracingInterceptor.ClientInterceptor();
        ClientCall<Object, Object> call = interceptor.interceptCall(method, CallOptions.DEFAULT, channel);
        call.start(mock(ClientCall.Listener.class), headers);
    }

    @Test
    void clientPropagatesMdcTraceAndSpanHeaders() {
        MDC.put("traceId", "trace-123");
        MDC.put("spanId", "span-456");
        Metadata headers = new Metadata();
        startClient(headers);
        assertThat(headers.get(GrpcTracingInterceptor.TRACE_ID_KEY)).isEqualTo("trace-123");
        assertThat(headers.get(GrpcTracingInterceptor.SPAN_ID_KEY)).isEqualTo("span-456");
        assertThat(headers.get(GrpcTracingInterceptor.SAMPLED_KEY)).isEqualTo("1");
    }

    @Test
    void clientWithoutMdcOmitsTraceSpanButStillMarksSampled() {
        Metadata headers = new Metadata();
        startClient(headers);
        assertThat(headers.get(GrpcTracingInterceptor.TRACE_ID_KEY)).isNull();
        assertThat(headers.get(GrpcTracingInterceptor.SPAN_ID_KEY)).isNull();
        assertThat(headers.get(GrpcTracingInterceptor.SAMPLED_KEY)).isEqualTo("1");
    }

    /** Captures {MDC traceId, Context traceId} as seen by the downstream handler during onHalfClose. */
    @SuppressWarnings("unchecked")
    private AtomicReference<String[]> captureDuringHalfClose(Metadata headers) {
        AtomicReference<String[]> captured = new AtomicReference<>();
        ServerCall<Object, Object> call = mock(ServerCall.class);
        MethodDescriptor<Object, Object> method = mock(MethodDescriptor.class);
        when(method.getFullMethodName()).thenReturn("payu.wallet.WalletService/GetBalance");
        when(call.getMethodDescriptor()).thenReturn(method);
        ServerCallHandler<Object, Object> handler = mock(ServerCallHandler.class);
        ServerCall.Listener<Object> downstream = mock(ServerCall.Listener.class);
        Mockito.doAnswer(inv -> {
                    captured.set(new String[]{
                            MDC.get("traceId"),
                            GrpcTracingInterceptor.TRACE_ID_CONTEXT_KEY.get()});
                    return null;
                })
                .when(downstream).onHalfClose();
        when(handler.startCall(any(), any())).thenReturn(downstream);

        GrpcTracingInterceptor.ServerInterceptor interceptor =
                new GrpcTracingInterceptor.ServerInterceptor();
        ServerCall.Listener<Object> listener = interceptor.interceptCall(call, headers, handler);
        listener.onHalfClose();
        return captured;
    }

    @Test
    void serverPropagatesIncomingTraceIdViaContextToHandler() {
        Metadata headers = new Metadata();
        headers.put(GrpcTracingInterceptor.TRACE_ID_KEY, "trace-abc");
        headers.put(GrpcTracingInterceptor.SPAN_ID_KEY, "span-def");
        String[] seen = captureDuringHalfClose(headers).get();
        // Handler-visible contract: Contexts.interceptCall attaches the
        // modified context, so the downstream listener sees the ids.
        assertThat(seen[1]).isEqualTo("trace-abc");
        assertThat(MDC.get("traceId")).isNull();
    }

    @Test
    void serverGeneratesTraceIdWhenHeaderAbsent() {
        String[] seen = captureDuringHalfClose(new Metadata()).get();
        assertThat(seen[1]).isNotBlank();
    }

    @Test
    void mdcNotPopulatedDuringCallbackDeferredDefect() {
        // PINNED CURRENT BEHAVIOR (loop 60, GRPC-TRACING-MDC-001): the outer
        // wrapper reads TRACE_ID_CONTEXT_KEY from the caller's context, where
        // the interceptor's values are not yet attached (they are attached by
        // the inner Contexts listener), so setMdc() is a no-op and handler
        // logging runs without traceId in MDC. Fix: put the closure-captured
        // traceId/spanId in setMdc() instead of reading Context keys.
        Metadata headers = new Metadata();
        headers.put(GrpcTracingInterceptor.TRACE_ID_KEY, "trace-abc");
        String[] seen = captureDuringHalfClose(headers).get();
        assertThat(seen[0]).isNull();
        assertThat(seen[1]).isEqualTo("trace-abc");
    }
}
