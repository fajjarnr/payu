package id.payu.grpc.starter.interceptor;

import io.grpc.Context;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.Authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link GrpcCaller} (loop 60): fail-closed guard for
 * handlers disclosing account/user/transaction data — 15 live
 * {@code denyIfAnonymous} call sites across account/transaction/wallet
 * services previously had zero coverage.
 */
class GrpcCallerTest {

    private Authentication authentication(boolean authenticated) {
        Authentication auth = mock(Authentication.class);
        when(auth.isAuthenticated()).thenReturn(authenticated);
        return auth;
    }

    @SuppressWarnings("unchecked")
    private StreamObserver<Object> observer() {
        return mock(StreamObserver.class);
    }

    @Test
    void requireAuthenticatedThrowsWhenContextEmpty() {
        assertThatThrownBy(GrpcCaller::requireAuthenticated)
                .isInstanceOf(StatusRuntimeException.class)
                .satisfies(e -> assertThat(((StatusRuntimeException) e).getStatus().getCode())
                        .isEqualTo(Status.Code.UNAUTHENTICATED));
    }

    @Test
    void requireAuthenticatedThrowsWhenAuthenticationNotAuthenticated() {
        Context ctx = Context.current().withValue(
                GrpcAuthInterceptor.AUTH_CONTEXT_KEY, authentication(false));
        assertThatThrownBy(() -> ctx.run(GrpcCaller::requireAuthenticated))
                .isInstanceOf(StatusRuntimeException.class)
                .satisfies(e -> assertThat(((StatusRuntimeException) e).getStatus().getCode())
                        .isEqualTo(Status.Code.UNAUTHENTICATED));
    }

    @Test
    void requireAuthenticatedReturnsAuthenticatedCaller() {
        Authentication auth = authentication(true);
        Context ctx = Context.current().withValue(GrpcAuthInterceptor.AUTH_CONTEXT_KEY, auth);
        Context.CancellableContext cancellable = ctx.withCancellation();
        Context previous = cancellable.attach();
        try {
            assertThat(GrpcCaller.requireAuthenticated()).isSameAs(auth);
        } finally {
            cancellable.detach(previous);
            cancellable.cancel(null);
        }
    }

    @Test
    void denyIfAnonymousRepliesUnauthenticatedAndReturnsTrueWhenEmpty() {
        StreamObserver<Object> observer = observer();
        assertThat(GrpcCaller.denyIfAnonymous(observer)).isTrue();
        ArgumentCaptor<Throwable> captor = ArgumentCaptor.forClass(Throwable.class);
        verify(observer).onError(captor.capture());
        assertThat(captor.getValue()).isInstanceOf(StatusRuntimeException.class);
        assertThat(((StatusRuntimeException) captor.getValue()).getStatus().getCode())
                .isEqualTo(Status.Code.UNAUTHENTICATED);
    }

    @Test
    void denyIfAnonymousRepliesUnauthenticatedWhenNotAuthenticated() {
        StreamObserver<Object> observer = observer();
        Context ctx = Context.current().withValue(
                GrpcAuthInterceptor.AUTH_CONTEXT_KEY, authentication(false));
        boolean[] denied = new boolean[1];
        ctx.run(() -> denied[0] = GrpcCaller.denyIfAnonymous(observer));
        assertThat(denied[0]).isTrue();
        verify(observer).onError(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void denyIfAnonymousPassesThroughWhenAuthenticated() {
        StreamObserver<Object> observer = observer();
        Context ctx = Context.current().withValue(
                GrpcAuthInterceptor.AUTH_CONTEXT_KEY, authentication(true));
        boolean[] denied = new boolean[1];
        ctx.run(() -> denied[0] = GrpcCaller.denyIfAnonymous(observer));
        assertThat(denied[0]).isFalse();
        verifyNoInteractions(observer);
    }
}
