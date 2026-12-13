package id.payu.grpc.starter.interceptor;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link GrpcRetryInterceptor} (loop 61, latch form —
 * no sleep/polling): idempotent methods retry on retryable statuses with
 * message replay on the new delegate; exhausted retries and non-retryable
 * statuses forward downstream; non-idempotent method types pass through
 * untouched. Delegates/listeners are created+stubbed inside the fake
 * Channel answer; completion latches fire on the last replay step
 * (halfClose) with store-before-countDown ordering.
 */
class GrpcRetryInterceptorTest {

    private static final int MAX_DELEGATES = 4;

    /** Fake channel handing out a fresh stubbed mock ClientCall per newCall. */
    private static final class FakeChannel {
        final Channel channel = mock(Channel.class);
        final List<ClientCall<Object, Object>> delegates = new CopyOnWriteArrayList<>();
        final List<ClientCall.Listener<Object>> listeners = new CopyOnWriteArrayList<>();
        final CountDownLatch[] startLatches = new CountDownLatch[MAX_DELEGATES];
        final CountDownLatch replayLatch = new CountDownLatch(1);

        @SuppressWarnings("unchecked")
        FakeChannel() {
            for (int i = 0; i < MAX_DELEGATES; i++) {
                startLatches[i] = new CountDownLatch(1);
            }
            when(channel.newCall(any(), any())).thenAnswer(inv -> {
                ClientCall<Object, Object> delegate = mock(ClientCall.class);
                int index = delegates.size();
                delegates.add(delegate);
                listeners.add(null);
                doAnswer(startInv -> {
                            listeners.set(index, startInv.getArgument(0));
                            if (index < MAX_DELEGATES) {
                                startLatches[index].countDown();
                            }
                            return null;
                        })
                        .when(delegate).start(any(), any());
                doAnswer(halfCloseInv -> {
                            replayLatch.countDown();
                            return null;
                        })
                        .when(delegate).halfClose();
                return delegate;
            });
        }

        boolean awaitStart(int index) throws InterruptedException {
            return startLatches[index].await(10, TimeUnit.SECONDS);
        }
    }

    @SuppressWarnings("unchecked")
    private MethodDescriptor<Object, Object> method(MethodDescriptor.MethodType type) {
        MethodDescriptor<Object, Object> method = mock(MethodDescriptor.class);
        when(method.getType()).thenReturn(type);
        when(method.getFullMethodName()).thenReturn("payu.wallet.WalletService/GetBalance");
        return method;
    }

    @SuppressWarnings("unchecked")
    @Test
    void retryableFailureRetriesWithReplayThenForwardsNonRetryable() throws Exception {
        FakeChannel fake = new FakeChannel();
        GrpcRetryInterceptor interceptor = new GrpcRetryInterceptor(3, 1, 10);
        ClientCall.Listener<Object> downstream = mock(ClientCall.Listener.class);
        ClientCall<Object, Object> call = interceptor.interceptCall(
                method(MethodDescriptor.MethodType.UNARY), CallOptions.DEFAULT, fake.channel);

        call.start(downstream, new Metadata());
        assertThat(fake.awaitStart(0)).isTrue();
        call.sendMessage("req");

        fake.listeners.get(0).onClose(Status.UNAVAILABLE.withDescription("down"), new Metadata());
        verify(downstream, never()).onClose(any(), any());

        assertThat(fake.awaitStart(1)).isTrue();
        assertThat(fake.replayLatch.await(10, TimeUnit.SECONDS)).isTrue();
        verify(fake.delegates.get(1)).sendMessage("req");
        verify(fake.delegates.get(1)).halfClose();

        fake.listeners.get(1).onClose(Status.INVALID_ARGUMENT.withDescription("bad"), new Metadata());
        verify(downstream).onClose(any(), any());
        org.mockito.ArgumentCaptor<Status> captor = org.mockito.ArgumentCaptor.forClass(Status.class);
        verify(downstream).onClose(captor.capture(), any());
        assertThat(captor.getValue().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void exhaustedRetriesForwardLastStatusWithoutThirdDelegate() throws Exception {
        FakeChannel fake = new FakeChannel();
        GrpcRetryInterceptor interceptor = new GrpcRetryInterceptor(1, 1, 10);
        @SuppressWarnings("unchecked")
        ClientCall.Listener<Object> downstream = mock(ClientCall.Listener.class);
        ClientCall<Object, Object> call = interceptor.interceptCall(
                method(MethodDescriptor.MethodType.UNARY), CallOptions.DEFAULT, fake.channel);

        call.start(downstream, new Metadata());
        assertThat(fake.awaitStart(0)).isTrue();

        fake.listeners.get(0).onClose(Status.UNAVAILABLE.withDescription("down"), new Metadata());
        assertThat(fake.awaitStart(1)).isTrue();
        // No message was sent, so the replay block (sendMessage+halfClose)
        // does not run on the retry delegate — nothing further to await.
        fake.listeners.get(1).onClose(Status.UNAVAILABLE.withDescription("still down"), new Metadata());
        verify(downstream).onClose(any(), any());
        org.mockito.ArgumentCaptor<Status> captor = org.mockito.ArgumentCaptor.forClass(Status.class);
        verify(downstream).onClose(captor.capture(), any());
        assertThat(captor.getValue().getCode()).isEqualTo(Status.Code.UNAVAILABLE);
        verify(fake.channel, times(2)).newCall(any(), any());
    }

    @SuppressWarnings("unchecked")
    @Test
    void serverStreamingPassesThroughUntouched() {
        // Wave-2 design finding: replaying a server stream after a
        // mid-stream failure re-delivers the already-forwarded prefix
        // (statement getHistory collects without reset/dedup), so
        // SERVER_STREAMING must not be retried.
        Channel channel = mock(Channel.class);
        ClientCall<Object, Object> direct = mock(ClientCall.class);
        when(channel.newCall(any(), any())).thenReturn(direct);
        GrpcRetryInterceptor interceptor = new GrpcRetryInterceptor(3, 1, 10);

        ClientCall<Object, Object> call = interceptor.interceptCall(
                method(MethodDescriptor.MethodType.SERVER_STREAMING), CallOptions.DEFAULT, channel);

        assertThat(call).isSameAs(direct);
        verify(channel, times(1)).newCall(any(), any());
    }

    @SuppressWarnings("unchecked")
    @Test
    void nonIdempotentMethodTypePassesThroughUntouched() {
        Channel channel = mock(Channel.class);
        ClientCall<Object, Object> direct = mock(ClientCall.class);
        when(channel.newCall(any(), any())).thenReturn(direct);
        GrpcRetryInterceptor interceptor = new GrpcRetryInterceptor(3, 1, 10);

        ClientCall<Object, Object> call = interceptor.interceptCall(
                method(MethodDescriptor.MethodType.CLIENT_STREAMING), CallOptions.DEFAULT, channel);

        assertThat(call).isSameAs(direct);
        verify(channel, times(1)).newCall(any(), any());
    }
}
