package id.payu.lending.adapter.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.grpc.common.ErrorDetail;
import id.payu.wallet.grpc.CreditRequest;
import id.payu.wallet.grpc.LoanRepaymentRequest;
import id.payu.wallet.grpc.TransactionResponse;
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
 * Characterization of WalletGrpcPaymentAdapter (lending-service).
 *
 * <p>Plain instantiation with the final generated blocking stub mocked and
 * injected by reflection; init()/destroy() never called (init would build a
 * real channel via a static factory). Bypassed: @CircuitBreaker/@Retry AOP.
 *
 * <p>Pinned semantics: EVERY call applies a literal 3-second deadline
 * (withDeadlineAfter(3L, SECONDS)) — this adapter's deadline is 3s, unlike
 * investment-service's 30s. The request is built as the argument AFTER the
 * deadline receiver, so null userId/loanId/amount NPEs happen after exactly
 * one deadline application with the RPC never invoked (inverse of loop 109).
 * Business rejections (!success) throw IllegalStateException with a fixed
 * message that EXCLUDES the wallet ErrorDetail; transport failures wrap the
 * StatusRuntimeException with cause preserved and the Status{} string form.
 */
@ExtendWith(MockitoExtension.class)
class WalletGrpcPaymentAdapterTest {

    private WalletGrpcPaymentAdapter adapter;
    private WalletServiceGrpc.WalletServiceBlockingStub stub;

    private static final UUID LOAN_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID USER_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final BigDecimal AMOUNT = new BigDecimal("150000.00");

    @BeforeEach
    void setUp() throws Exception {
        stub = mock(WalletServiceGrpc.WalletServiceBlockingStub.class);
        lenient().when(stub.withDeadlineAfter(anyLong(), any())).thenReturn(stub);
        adapter = new WalletGrpcPaymentAdapter();
        Field field = WalletGrpcPaymentAdapter.class.getDeclaredField("walletStub");
        field.setAccessible(true);
        field.set(adapter, stub);
    }

    private TransactionResponse txOk(String txId) {
        return TransactionResponse.newBuilder().setSuccess(true).setTransactionId(txId).build();
    }

    private TransactionResponse txFail() {
        return TransactionResponse.newBuilder()
                .setSuccess(false)
                .setError(ErrorDetail.newBuilder().setMessage("sentinel-detail").build())
                .build();
    }

    private void verifyDeadline() {
        verify(stub).withDeadlineAfter(3L, TimeUnit.SECONDS);
    }

    // ---------- collectRepayment ----------

    @Test
    void collectHappyCaptorAndReturnsTxId() {
        when(stub.repayLoan(any(LoanRepaymentRequest.class))).thenReturn(txOk("tx-repay-1"));

        String txId = adapter.collectRepayment(LOAN_ID, USER_ID, AMOUNT, "IDR", "ref-1", "monthly");

        assertEquals("tx-repay-1", txId);
        ArgumentCaptor<LoanRepaymentRequest> captor = ArgumentCaptor.forClass(LoanRepaymentRequest.class);
        verify(stub).repayLoan(captor.capture());
        LoanRepaymentRequest request = captor.getValue();
        assertEquals(USER_ID.toString(), request.getWalletId());
        assertEquals(USER_ID.toString(), request.getAccountId());
        assertEquals("IDR", request.getAmount().getCurrency());
        assertEquals("150000.00", request.getAmount().getAmount());
        assertEquals("ref-1", request.getReferenceId());
        assertEquals(LOAN_ID.toString(), request.getLoanId());
        assertEquals("monthly", request.getDescription());
        verifyDeadline();
    }

    @Test
    void collectRejectedIllegalStateExactDetailExcluded() {
        when(stub.repayLoan(any(LoanRepaymentRequest.class))).thenReturn(txFail());

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> adapter.collectRepayment(LOAN_ID, USER_ID, AMOUNT, "IDR", "ref-1", "monthly"));

        assertEquals("Wallet rejected loan repayment", thrown.getMessage());
        verifyDeadline();
    }

    @Test
    void collectStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.UNAVAILABLE.withDescription("wallet down"));
        when(stub.repayLoan(any(LoanRepaymentRequest.class))).thenThrow(sre);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> adapter.collectRepayment(LOAN_ID, USER_ID, AMOUNT, "IDR", "ref-1", "monthly"));

        assertEquals("Wallet repayment call failed: Status{code=UNAVAILABLE, description=wallet down, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline();
    }

    @Test
    void collectNullUserNpesAfterDeadlineRpcNever() {
        assertThrows(NullPointerException.class,
                () -> adapter.collectRepayment(LOAN_ID, null, AMOUNT, "IDR", "ref-1", "monthly"));

        verifyDeadline();
        verify(stub, never()).repayLoan(any());
    }

    @Test
    void collectNullAmountNpesAfterDeadlineRpcNever() {
        assertThrows(NullPointerException.class,
                () -> adapter.collectRepayment(LOAN_ID, USER_ID, null, "IDR", "ref-1", "monthly"));

        verifyDeadline();
        verify(stub, never()).repayLoan(any());
    }

    // ---------- creditAccount ----------

    @Test
    void creditHappyCaptorAndReturnsTxId() {
        when(stub.credit(any(CreditRequest.class))).thenReturn(txOk("tx-credit-1"));

        String txId = adapter.creditAccount("acc-9", AMOUNT, "IDR", "ref-2", "disbursement");

        assertEquals("tx-credit-1", txId);
        ArgumentCaptor<CreditRequest> captor = ArgumentCaptor.forClass(CreditRequest.class);
        verify(stub).credit(captor.capture());
        CreditRequest request = captor.getValue();
        assertEquals("acc-9", request.getWalletId());
        assertEquals("acc-9", request.getAccountId());
        assertEquals("IDR", request.getAmount().getCurrency());
        assertEquals("150000.00", request.getAmount().getAmount());
        assertEquals("ref-2", request.getReferenceId());
        assertEquals("disbursement", request.getDescription());
        verifyDeadline();
    }

    @Test
    void creditRejectedIllegalStateExact() {
        when(stub.credit(any(CreditRequest.class))).thenReturn(txFail());

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> adapter.creditAccount("acc-9", AMOUNT, "IDR", "ref-2", "disbursement"));

        assertEquals("Wallet rejected PayLater credit", thrown.getMessage());
        verifyDeadline();
    }

    @Test
    void creditStatusRuntimeWrappedExactWithCause() {
        StatusRuntimeException sre = new StatusRuntimeException(
                Status.DEADLINE_EXCEEDED.withDescription("slow wallet"));
        when(stub.credit(any(CreditRequest.class))).thenThrow(sre);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> adapter.creditAccount("acc-9", AMOUNT, "IDR", "ref-2", "disbursement"));

        assertEquals("Wallet credit call failed: Status{code=DEADLINE_EXCEEDED, description=slow wallet, cause=null}",
                thrown.getMessage());
        assertSame(sre, thrown.getCause());
        verifyDeadline();
    }

    @Test
    void creditNullAmountNpesAfterDeadlineRpcNever() {
        assertThrows(NullPointerException.class,
                () -> adapter.creditAccount("acc-9", null, "IDR", "ref-2", "disbursement"));

        verifyDeadline();
        verify(stub, never()).credit(any());
    }
}
