package id.payu.transaction.adapter.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.grpc.common.ErrorDetail;
import id.payu.transaction.interfaces.dto.ReserveBalanceResponse;
import id.payu.wallet.grpc.CommitReservationRequest;
import id.payu.wallet.grpc.CreditRequest;
import id.payu.wallet.grpc.ReleaseReservationRequest;
import id.payu.wallet.grpc.ReservationResponse;
import id.payu.wallet.grpc.ReserveBalanceRequest;
import id.payu.wallet.grpc.TransactionResponse;
import id.payu.wallet.grpc.TransferRequest;
import id.payu.wallet.grpc.WalletServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Characterization of transaction-service WalletGrpcAdapter.
 *
 * <p>Plain instantiation with the final blocking stub mocked and injected by
 * reflection. Bypassed: @CircuitBreaker/@Retry AOP, @PostConstruct init /
 * @PreDestroy destroy, channel creation.
 *
 * <p>Pinned semantics: requests are built as locals BEFORE stubWithDeadline()
 * (literal 30s), so null accountId/amount NPEs precede any stub interaction.
 * reserveBalance is the divergent branch: a wallet rejection RETURNS a
 * FAILED ReserveBalanceResponse instead of throwing (investment/lending
 * adapters throw). commit/release with a null reservationId return early
 * without touching the stub; an empty-string reservationId is NOT skipped.
 * Money currency is the literal "IDR" (DEFAULT_CURRENCY).
 */
@ExtendWith(MockitoExtension.class)
class WalletGrpcAdapterTest {

    private WalletGrpcAdapter adapter;
    private WalletServiceGrpc.WalletServiceBlockingStub stub;

    private static final UUID ACCOUNT = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final BigDecimal AMOUNT = new BigDecimal("750000.00");

    @BeforeEach
    void setUp() throws Exception {
        stub = mock(WalletServiceGrpc.WalletServiceBlockingStub.class);
        lenient().when(stub.withDeadlineAfter(anyLong(), any())).thenReturn(stub);
        adapter = new WalletGrpcAdapter();
        Field field = WalletGrpcAdapter.class.getDeclaredField("walletStub");
        field.setAccessible(true);
        field.set(adapter, stub);
    }

    private TransactionResponse txOk(String txId) {
        return TransactionResponse.newBuilder().setSuccess(true).setTransactionId(txId).build();
    }

    private TransactionResponse txFail(String message) {
        return TransactionResponse.newBuilder()
                .setSuccess(false)
                .setError(ErrorDetail.newBuilder().setMessage(message).build())
                .build();
    }

    private void verifyDeadline() {
        verify(stub).withDeadlineAfter(30L, TimeUnit.SECONDS);
    }

    // ---------- reserveBalance ----------

    @Test
    void reserveHappyCaptorAndReservedDto() {
        when(stub.reserveBalance(any(ReserveBalanceRequest.class)))
                .thenReturn(ReservationResponse.newBuilder().setSuccess(true).setReservationId("res-1").build());

        ReserveBalanceResponse r = adapter.reserveBalance(ACCOUNT, "tx-1", AMOUNT);

        assertEquals("RESERVED", r.getStatus());
        assertEquals("res-1", r.getReservationId());
        assertEquals(ACCOUNT.toString(), r.getAccountId());
        assertEquals("tx-1", r.getReferenceId());
        ArgumentCaptor<ReserveBalanceRequest> captor = ArgumentCaptor.forClass(ReserveBalanceRequest.class);
        verify(stub).reserveBalance(captor.capture());
        ReserveBalanceRequest request = captor.getValue();
        assertEquals(ACCOUNT.toString(), request.getWalletId());
        assertEquals(ACCOUNT.toString(), request.getAccountId());
        assertEquals("IDR", request.getAmount().getCurrency());
        assertEquals("750000.00", request.getAmount().getAmount());
        assertEquals("tx-1", request.getReferenceId());
        assertEquals("TransactionEntity reserve", request.getDescription());
        verifyDeadline();
    }

    @Test
    void reserveRejectedReturnsFailedDtoWithoutThrowing() {
        when(stub.reserveBalance(any(ReserveBalanceRequest.class)))
                .thenReturn(ReservationResponse.newBuilder().setSuccess(false)
                        .setError(ErrorDetail.newBuilder().setMessage("insufficient").build()).build());

        ReserveBalanceResponse r = adapter.reserveBalance(ACCOUNT, "tx-1", AMOUNT);

        assertEquals("FAILED", r.getStatus());
        assertEquals("tx-1", r.getReferenceId());
        assertNull(r.getReservationId());
        assertNull(r.getAccountId());
        verifyDeadline();
    }

    @Test
    void reserveStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.UNAVAILABLE.withDescription("wallet down"));
        when(stub.reserveBalance(any(ReserveBalanceRequest.class))).thenThrow(sre);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.reserveBalance(ACCOUNT, "tx-1", AMOUNT));

        assertEquals("Failed to reserve balance via gRPC: Status{code=UNAVAILABLE, description=wallet down, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline();
    }

    @Test
    void reserveNullAmountNpesBeforeAnyStubInteraction() {
        assertThrows(NullPointerException.class, () -> adapter.reserveBalance(ACCOUNT, "tx-1", null));
        verifyNoInteractions(stub);
    }

    @Test
    void reserveNullAccountNpesBeforeAnyStubInteraction() {
        assertThrows(NullPointerException.class, () -> adapter.reserveBalance(null, "tx-1", AMOUNT));
        verifyNoInteractions(stub);
    }

    // ---------- commitBalance ----------

    @Test
    void commitHappyCaptor() {
        when(stub.commitReservation(any(CommitReservationRequest.class))).thenReturn(txOk("tx-c"));

        adapter.commitBalance(ACCOUNT, "tx-1", "res-1", AMOUNT);

        ArgumentCaptor<CommitReservationRequest> captor = ArgumentCaptor.forClass(CommitReservationRequest.class);
        verify(stub).commitReservation(captor.capture());
        assertEquals("res-1", captor.getValue().getReservationId());
        verifyDeadline();
    }

    @Test
    void commitNullReservationSkipsWithoutStubInteraction() {
        adapter.commitBalance(ACCOUNT, "tx-1", null, AMOUNT);
        verifyNoInteractions(stub);
    }

    @Test
    void commitEmptyReservationIdIsNotSkipped() {
        when(stub.commitReservation(any(CommitReservationRequest.class))).thenReturn(txOk("tx-c"));

        adapter.commitBalance(ACCOUNT, "tx-1", "", AMOUNT);

        verify(stub).commitReservation(any());
        verifyDeadline();
    }

    @Test
    void commitRejectedRuntimeExact() {
        when(stub.commitReservation(any(CommitReservationRequest.class))).thenReturn(txFail("already committed"));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.commitBalance(ACCOUNT, "tx-1", "res-1", AMOUNT));

        assertEquals("Failed to commit reservation: already committed", thrown.getMessage());
        verifyDeadline();
    }

    @Test
    void commitStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.DEADLINE_EXCEEDED.withDescription("slow wallet"));
        when(stub.commitReservation(any(CommitReservationRequest.class))).thenThrow(sre);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.commitBalance(ACCOUNT, "tx-1", "res-1", AMOUNT));

        assertEquals("Failed to commit reservation via gRPC: Status{code=DEADLINE_EXCEEDED, description=slow wallet, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline();
    }

    // ---------- releaseBalance ----------

    @Test
    void releaseHappyCaptor() {
        when(stub.releaseReservation(any(ReleaseReservationRequest.class))).thenReturn(txOk("tx-r"));

        adapter.releaseBalance(ACCOUNT, "tx-1", "res-1", AMOUNT);

        ArgumentCaptor<ReleaseReservationRequest> captor = ArgumentCaptor.forClass(ReleaseReservationRequest.class);
        verify(stub).releaseReservation(captor.capture());
        assertEquals("res-1", captor.getValue().getReservationId());
        verifyDeadline();
    }

    @Test
    void releaseNullReservationSkipsWithoutStubInteraction() {
        adapter.releaseBalance(ACCOUNT, "tx-1", null, AMOUNT);
        verifyNoInteractions(stub);
    }

    @Test
    void releaseEmptyReservationIdIsNotSkipped() {
        when(stub.releaseReservation(any(ReleaseReservationRequest.class))).thenReturn(txOk("tx-r"));

        adapter.releaseBalance(ACCOUNT, "tx-1", "", AMOUNT);

        verify(stub).releaseReservation(any());
        verifyDeadline();
    }

    @Test
    void releaseRejectedRuntimeExact() {
        when(stub.releaseReservation(any(ReleaseReservationRequest.class))).thenReturn(txFail("not found"));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.releaseBalance(ACCOUNT, "tx-1", "res-1", AMOUNT));

        assertEquals("Failed to release reservation: not found", thrown.getMessage());
        verifyDeadline();
    }

    @Test
    void releaseStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.UNAVAILABLE.withDescription("wallet down"));
        when(stub.releaseReservation(any(ReleaseReservationRequest.class))).thenThrow(sre);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.releaseBalance(ACCOUNT, "tx-1", "res-1", AMOUNT));

        assertEquals("Failed to release reservation via gRPC: Status{code=UNAVAILABLE, description=wallet down, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline();
    }

    // ---------- transferBalance ----------

    @Test
    void transferHappyCaptorReturnsTxId() {
        when(stub.transfer(any(TransferRequest.class))).thenReturn(txOk("tx-t"));

        String txId = adapter.transferBalance("sender-1", "recipient-2", AMOUNT, "ref-t");

        assertEquals("tx-t", txId);
        ArgumentCaptor<TransferRequest> captor = ArgumentCaptor.forClass(TransferRequest.class);
        verify(stub).transfer(captor.capture());
        TransferRequest request = captor.getValue();
        assertEquals("sender-1", request.getFromAccountId());
        assertEquals("recipient-2", request.getToAccountId());
        assertEquals("IDR", request.getAmount().getCurrency());
        assertEquals("750000.00", request.getAmount().getAmount());
        assertEquals("ref-t", request.getReferenceId());
        assertEquals("Atomic internal transfer", request.getDescription());
        verifyDeadline();
    }

    @Test
    void transferRejectedRuntimeExact() {
        when(stub.transfer(any(TransferRequest.class))).thenReturn(txFail("limit exceeded"));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.transferBalance("sender-1", "recipient-2", AMOUNT, "ref-t"));

        assertEquals("Failed to transfer balance: limit exceeded", thrown.getMessage());
        verifyDeadline();
    }

    @Test
    void transferStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.UNAVAILABLE.withDescription("wallet down"));
        when(stub.transfer(any(TransferRequest.class))).thenThrow(sre);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.transferBalance("sender-1", "recipient-2", AMOUNT, "ref-t"));

        assertEquals("Failed to transfer balance via gRPC: Status{code=UNAVAILABLE, description=wallet down, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline();
    }

    // ---------- creditBalance ----------

    @Test
    void creditHappyCaptor() {
        when(stub.credit(any(CreditRequest.class))).thenReturn(txOk("tx-cr"));

        adapter.creditBalance("acc-1", "tx-1", AMOUNT);

        ArgumentCaptor<CreditRequest> captor = ArgumentCaptor.forClass(CreditRequest.class);
        verify(stub).credit(captor.capture());
        CreditRequest request = captor.getValue();
        assertEquals("acc-1", request.getWalletId());
        assertEquals("acc-1", request.getAccountId());
        assertEquals("IDR", request.getAmount().getCurrency());
        assertEquals("750000.00", request.getAmount().getAmount());
        assertEquals("tx-1", request.getReferenceId());
        assertEquals("Internal transfer credit", request.getDescription());
        verifyDeadline();
    }

    @Test
    void creditRejectedRuntimeExact() {
        when(stub.credit(any(CreditRequest.class))).thenReturn(txFail("frozen"));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.creditBalance("acc-1", "tx-1", AMOUNT));

        assertEquals("Failed to credit balance: frozen", thrown.getMessage());
        verifyDeadline();
    }

    @Test
    void creditStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.UNAVAILABLE.withDescription("wallet down"));
        when(stub.credit(any(CreditRequest.class))).thenThrow(sre);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.creditBalance("acc-1", "tx-1", AMOUNT));

        assertEquals("Failed to credit balance via gRPC: Status{code=UNAVAILABLE, description=wallet down, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline();
    }
}
