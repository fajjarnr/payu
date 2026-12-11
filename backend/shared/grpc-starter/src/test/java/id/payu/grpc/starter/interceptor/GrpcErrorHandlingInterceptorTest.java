package id.payu.grpc.starter.interceptor;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link GrpcErrorHandlingInterceptor} (loop 60):
 * server exception-to-status mapping (with error-code/error-message
 * trailers) and the StatusRuntimeException passthrough contract that
 * {@link GrpcCaller} guard rejections rely on; client swallow-and-forward
 * (BUG-SHARED-021: mapped exception logged, never thrown inside onClose).
 */
class GrpcErrorHandlingInterceptorTest {

    @SuppressWarnings("unchecked")
    private ServerCall<Object, Object> call() {
        ServerCall<Object, Object> call = mock(ServerCall.class);
        MethodDescriptor<Object, Object> method = mock(MethodDescriptor.class);
        when(method.getFullMethodName()).thenReturn("payu.wallet.WalletService/GetBalance");
        when(call.getMethodDescriptor()).thenReturn(method);
        return call;
    }

    @SuppressWarnings("unchecked")
    private ServerCallHandler<Object, Object> handlerThrowing(RuntimeException failure) {
        ServerCallHandler<Object, Object> handler = mock(ServerCallHandler.class);
        ServerCall.Listener<Object> listener = mock(ServerCall.Listener.class);
        doThrow(failure).when(listener).onHalfClose();
        when(handler.startCall(any(), any())).thenReturn(listener);
        return handler;
    }

    @Test
    void illegalArgumentMapsToInvalidArgumentWithTrailers() {
        ServerCall<Object, Object> call = call();
        GrpcErrorHandlingInterceptor.ServerInterceptor interceptor =
                new GrpcErrorHandlingInterceptor.ServerInterceptor();
        ServerCall.Listener<Object> listener = interceptor.interceptCall(
                call, new Metadata(), handlerThrowing(new IllegalArgumentException("bad amount")));

        listener.onHalfClose();

        ArgumentCaptor<Status> statusCaptor = ArgumentCaptor.forClass(Status.class);
        ArgumentCaptor<Metadata> trailersCaptor = ArgumentCaptor.forClass(Metadata.class);
        verify(call).close(statusCaptor.capture(), trailersCaptor.capture());
        assertThat(statusCaptor.getValue().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
        assertThat(statusCaptor.getValue().getDescription()).isEqualTo("bad amount");
        assertThat(trailersCaptor.getValue().get(
                Metadata.Key.of("error-code", Metadata.ASCII_STRING_MARSHALLER)))
                .isEqualTo("INVALID_ARGUMENT");
        assertThat(trailersCaptor.getValue().get(
                Metadata.Key.of("error-message", Metadata.ASCII_STRING_MARSHALLER)))
                .isEqualTo("bad amount");
    }

    @Test
    void unexpectedExceptionMapsToInternal() {
        ServerCall<Object, Object> call = call();
        GrpcErrorHandlingInterceptor.ServerInterceptor interceptor =
                new GrpcErrorHandlingInterceptor.ServerInterceptor();
        ServerCall.Listener<Object> listener = interceptor.interceptCall(
                call, new Metadata(), handlerThrowing(new RuntimeException("boom")));

        listener.onHalfClose();

        ArgumentCaptor<Status> statusCaptor = ArgumentCaptor.forClass(Status.class);
        verify(call).close(statusCaptor.capture(), any());
        assertThat(statusCaptor.getValue().getCode()).isEqualTo(Status.Code.INTERNAL);
    }

    @Test
    void statusRuntimeExceptionPassesThroughUntouched() {
        ServerCall<Object, Object> call = call();
        GrpcErrorHandlingInterceptor.ServerInterceptor interceptor =
                new GrpcErrorHandlingInterceptor.ServerInterceptor();
        StatusRuntimeException guard = Status.UNAUTHENTICATED
                .withDescription("Authentication required").asRuntimeException();
        ServerCall.Listener<Object> listener = interceptor.interceptCall(
                call, new Metadata(), handlerThrowing(guard));

        assertThatThrownBy(listener::onHalfClose)
                .isSameAs(guard);
        verify(call, never()).close(any(), any());
    }

    @SuppressWarnings("unchecked")
    @Test
    void clientOnCloseSwallowsMappingAndForwardsStatus() {
        ClientCall<Object, Object> delegate = mock(ClientCall.class);
        AtomicReference<ClientCall.Listener<Object>> captured = new AtomicReference<>();
        doAnswer(inv -> {
                    captured.set(inv.getArgument(0));
                    return null;
                })
                .when(delegate).start(any(), any());
        Channel channel = mock(Channel.class);
        when(channel.newCall(any(), any())).thenReturn(delegate);
        MethodDescriptor<Object, Object> method = mock(MethodDescriptor.class);
        when(method.getFullMethodName()).thenReturn("payu.wallet.WalletService/GetBalance");

        GrpcErrorHandlingInterceptor.ClientInterceptor interceptor =
                new GrpcErrorHandlingInterceptor.ClientInterceptor();
        ClientCall<Object, Object> call = interceptor.interceptCall(method, CallOptions.DEFAULT, channel);
        ClientCall.Listener<Object> downstream = mock(ClientCall.Listener.class);
        call.start(downstream, new Metadata());

        Status failure = Status.INVALID_ARGUMENT.withDescription("bad amount");
        assertThatCode(() -> captured.get().onClose(failure, new Metadata()))
                .doesNotThrowAnyException();
        verify(downstream).onClose(eq(failure), any());
    }
}
