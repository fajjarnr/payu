package id.payu.investment.adapter.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.grpc.common.ErrorDetail;
import id.payu.grpc.common.Money;
import id.payu.wallet.grpc.BalanceResponse;
import id.payu.wallet.grpc.CommitReservationRequest;
import id.payu.wallet.grpc.CreditRequest;
import id.payu.wallet.grpc.GetBalanceRequest;
import id.payu.wallet.grpc.ReservationResponse;
import id.payu.wallet.grpc.ReserveBalanceRequest;
import id.payu.wallet.grpc.TransactionResponse;
import id.payu.wallet.grpc.WalletServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Characterization of WalletGrpcAdapter (investment-service).
 *
 * <p>Plain instantiation with the generated blocking stub mocked directly
 * (Mockito inline handles the final stub class) and injected by reflection.
 * Bypassed container surface (not claimed): @CircuitBreaker/@Retry (AOP),
 * @PostConstruct init/@PreDestroy destroy, channel creation.
 *
 * <p>Pinned semantics: every RPC goes through stubWithDeadline() =
 * withDeadlineAfter(30, SECONDS) literal — deduct success path is exactly 2
 * deadline applications (reserve+commit), single-RPC paths exactly 1.
 * Failure branching: reserve/commit !success -> RuntimeException with the
 * ErrorDetail message and NO wrapping; StatusRuntimeException ->
 * RuntimeException("... via gRPC: &lt;status&gt;", cause=same SRE instance).
 * hasSufficientBalance swallows SRE to false but lets NumberFormatException
 * from a corrupt balance string propagate (SRE-only catch). Proto3 getters
 * never return null, so the adapter's null-available arm is unreachable with
 * real fixtures; unset available_balance yields Money amount "" -> false.
 * Excluded as caller-contract: hasSufficientBalance null amount argument.
 */
@ExtendWith(MockitoExtension.class)
class WalletGrpcAdapterTest {

    private WalletGrpcAdapter adapter;
    private WalletServiceGrpc.WalletServiceBlockingStub stub;

    private static final String USER = "user-42";
    private static final BigDecimal AMOUNT = new BigDecimal("250.00");
    private static final String REF = "ref-109";

    @BeforeEach
    void setUp() throws Exception {
        stub = mock(WalletServiceGrpc.WalletServiceBlockingStub.class);
        lenient().when(stub.withDeadlineAfter(anyLong(), any())).thenReturn(stub);
        adapter = new WalletGrpcAdapter();
        Field field = WalletGrpcAdapter.class.getDeclaredField("walletStub");
        field.setAccessible(true);
        field.set(adapter, stub);
    }

    private ReservationResponse reserveOk(String reservationId) {
        return ReservationResponse.newBuilder()
                .setSuccess(true)
                .setReservationId(reservationId)
                .build();
    }

    private ReservationResponse reserveFail(String message) {
        return ReservationResponse.newBuilder()
                .setSuccess(false)
                .setError(ErrorDetail.newBuilder().setMessage(message).build())
                .build();
    }

    private TransactionResponse txOk() {
        return TransactionResponse.newBuilder().setSuccess(true).setTransactionId("tx-1").build();
    }

    private TransactionResponse txFail(String message) {
        return TransactionResponse.newBuilder()
                .setSuccess(false)
                .setError(ErrorDetail.newBuilder().setMessage(message).build())
                .build();
    }

    private void verifyDeadline(int times) {
        verify(stub, times(times)).withDeadlineAfter(30L, TimeUnit.SECONDS);
    }

    // ---------- deductBalance ----------

    @Test
    void deductHappyTwoPhaseCaptorsAndDeadlineTwice() {
        when(stub.reserveBalance(any(ReserveBalanceRequest.class))).thenReturn(reserveOk("res-9"));
        when(stub.commitReservation(any(CommitReservationRequest.class))).thenReturn(txOk());

        adapter.deductBalance(USER, AMOUNT, REF);

        ArgumentCaptor<ReserveBalanceRequest> reserveCaptor =
                ArgumentCaptor.forClass(ReserveBalanceRequest.class);
        verify(stub).reserveBalance(reserveCaptor.capture());
        ReserveBalanceRequest reserve = reserveCaptor.getValue();
        assertEquals(USER, reserve.getWalletId());
        assertEquals(USER, reserve.getAccountId());
        assertEquals("IDR", reserve.getAmount().getCurrency());
        assertEquals("250.00", reserve.getAmount().getAmount());
        assertEquals(REF, reserve.getReferenceId());
        assertEquals("Investment purchase deduction", reserve.getDescription());

        ArgumentCaptor<CommitReservationRequest> commitCaptor =
                ArgumentCaptor.forClass(CommitReservationRequest.class);
        verify(stub).commitReservation(commitCaptor.capture());
        assertEquals("res-9", commitCaptor.getValue().getReservationId());
        verifyDeadline(2);
    }

    @Test
    void deductReserveFailureRuntimeExactAndCommitNever() {
        when(stub.reserveBalance(any(ReserveBalanceRequest.class)))
                .thenReturn(reserveFail("insufficient funds"));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.deductBalance(USER, AMOUNT, REF));

        assertEquals("Failed to reserve balance: insufficient funds", thrown.getMessage());
        verify(stub, never()).commitReservation(any());
        verifyDeadline(1);
    }

    @Test
    void deductCommitFailureRuntimeExact() {
        when(stub.reserveBalance(any(ReserveBalanceRequest.class))).thenReturn(reserveOk("res-9"));
        when(stub.commitReservation(any(CommitReservationRequest.class)))
                .thenReturn(txFail("commit boom"));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.deductBalance(USER, AMOUNT, REF));

        assertEquals("Failed to commit reservation: commit boom", thrown.getMessage());
        verifyDeadline(2);
    }

    @Test
    void deductReserveStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.UNAVAILABLE.withDescription("wallet down"));
        when(stub.reserveBalance(any(ReserveBalanceRequest.class))).thenThrow(sre);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.deductBalance(USER, AMOUNT, REF));

        assertEquals("Failed to deduct wallet balance via gRPC: Status{code=UNAVAILABLE, description=wallet down, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verify(stub, never()).commitReservation(any());
        verifyDeadline(1);
    }

    @Test
    void deductCommitStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.DEADLINE_EXCEEDED.withDescription("slow wallet"));
        when(stub.reserveBalance(any(ReserveBalanceRequest.class))).thenReturn(reserveOk("res-9"));
        when(stub.commitReservation(any(CommitReservationRequest.class))).thenThrow(sre);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.deductBalance(USER, AMOUNT, REF));

        assertEquals("Failed to deduct wallet balance via gRPC: Status{code=DEADLINE_EXCEEDED, description=slow wallet, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline(2);
    }

    @Test
    void deductNullAmountNpesBeforeAnyStubCall() {
        assertThrows(NullPointerException.class, () -> adapter.deductBalance(USER, null, REF));

        verifyNoInteractions(stub);
    }

    // ---------- creditBalance ----------

    @Test
    void creditHappyCaptorAndDeadlineOnce() {
        when(stub.credit(any(CreditRequest.class))).thenReturn(txOk());

        adapter.creditBalance(USER, AMOUNT, REF);

        ArgumentCaptor<CreditRequest> captor = ArgumentCaptor.forClass(CreditRequest.class);
        verify(stub).credit(captor.capture());
        CreditRequest request = captor.getValue();
        assertEquals(USER, request.getWalletId());
        assertEquals(USER, request.getAccountId());
        assertEquals("IDR", request.getAmount().getCurrency());
        assertEquals("250.00", request.getAmount().getAmount());
        assertEquals(REF, request.getReferenceId());
        assertEquals("Investment redemption credit", request.getDescription());
        verifyDeadline(1);
    }

    @Test
    void creditFailureRuntimeExact() {
        when(stub.credit(any(CreditRequest.class))).thenReturn(txFail("account frozen"));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.creditBalance(USER, AMOUNT, REF));

        assertEquals("Failed to credit wallet balance: account frozen", thrown.getMessage());
        verifyDeadline(1);
    }

    @Test
    void creditStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.UNAVAILABLE.withDescription("wallet down"));
        when(stub.credit(any(CreditRequest.class))).thenThrow(sre);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.creditBalance(USER, AMOUNT, REF));

        assertEquals("Failed to credit wallet balance via gRPC: Status{code=UNAVAILABLE, description=wallet down, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline(1);
    }

    // ---------- hasSufficientBalance ----------

    private BalanceResponse balance(String amount) {
        return BalanceResponse.newBuilder()
                .setAvailableBalance(Money.newBuilder().setCurrency("IDR").setAmount(amount).build())
                .build();
    }

    @Test
    void sufficientComparisonsEqualGreaterLess() {
        when(stub.getAvailableBalance(any(GetBalanceRequest.class))).thenReturn(balance("250.00"));
        assertTrue(adapter.hasSufficientBalance(USER, AMOUNT));

        // re-stub: Mockito strict-stubs needs per-test stubbing of reached calls only
        when(stub.getAvailableBalance(any(GetBalanceRequest.class))).thenReturn(balance("250.01"));
        assertTrue(adapter.hasSufficientBalance(USER, AMOUNT));

        when(stub.getAvailableBalance(any(GetBalanceRequest.class))).thenReturn(balance("249.99"));
        assertFalse(adapter.hasSufficientBalance(USER, AMOUNT));

        ArgumentCaptor<GetBalanceRequest> captor = ArgumentCaptor.forClass(GetBalanceRequest.class);
        verify(stub, times(3)).getAvailableBalance(captor.capture());
        captor.getAllValues().forEach(req -> {
            assertEquals(USER, req.getWalletId());
            assertEquals(USER, req.getAccountId());
        });
        verifyDeadline(3);
    }

    @Test
    void sufficientEmptyAvailableAmountFalse() {
        // unset available_balance -> default Money with amount "" (proto3 never null)
        when(stub.getAvailableBalance(any(GetBalanceRequest.class)))
                .thenReturn(BalanceResponse.newBuilder().build());

        assertFalse(adapter.hasSufficientBalance(USER, AMOUNT));
        verifyDeadline(1);
    }

    @Test
    void sufficientStatusRuntimeSwallowedToFalse() {
        when(stub.getAvailableBalance(any(GetBalanceRequest.class)))
                .thenThrow(new StatusRuntimeException(Status.UNAVAILABLE));

        assertFalse(adapter.hasSufficientBalance(USER, AMOUNT));
        verifyDeadline(1);
    }

    @Test
    void sufficientGarbageBalanceStringPropagatesNumberFormat() {
        when(stub.getAvailableBalance(any(GetBalanceRequest.class)))
                .thenReturn(balance("not-a-number"));

        assertThrows(NumberFormatException.class,
                () -> adapter.hasSufficientBalance(USER, AMOUNT));
        verifyDeadline(1);
    }
}
