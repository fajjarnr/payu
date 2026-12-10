package id.payu.promotion.application.saga;

import id.payu.promotion.domain.model.Cashback;
import id.payu.promotion.interfaces.dto.CreateCashbackRequest;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Context object for cashback saga orchestration.
 * Holds all data needed during saga execution.
 */
public class CashbackSagaContext implements Serializable {

    private CreateCashbackRequest request;
    private Cashback cashback;
    private UUID cashbackId;
    private String accountId;
    private BigDecimal amount;
    private String transactionId;
    private boolean walletCredited;
    private boolean cashbackRecorded;
    private String errorMessage;

    public CashbackSagaContext() {
    }

    public CashbackSagaContext(CreateCashbackRequest request) {
        this.request = request;
        this.accountId = request.accountId();
        this.amount = calculateCashbackAmount(request);
        this.transactionId = request.transactionId();
        this.walletCredited = false;
        this.cashbackRecorded = false;
    }

    private BigDecimal calculateCashbackAmount(CreateCashbackRequest request) {
        // BUG-LOGIC-001 FIX: Use BigDecimal instead of double for financial calculations
        BigDecimal percentage = new BigDecimal("0.01");

        if (request.categoryCode() != null) {
            percentage = switch (request.categoryCode().toUpperCase()) {
                case "GROCERY" -> new BigDecimal("0.02");
                case "DINING" -> new BigDecimal("0.03");
                case "SHOPPING" -> new BigDecimal("0.015");
                default -> new BigDecimal("0.01");
            };
        }

        // Money standard DECIMAL(19,4): keep 4dp (HALF_EVEN); entity column is precision=19,scale=4.
        return request.transactionAmount().multiply(percentage)
            .setScale(4, java.math.RoundingMode.HALF_EVEN);
    }

    public CreateCashbackRequest getRequest() {
        return request;
    }

    public void setRequest(CreateCashbackRequest request) {
        this.request = request;
    }

    public Cashback getCashback() {
        return cashback;
    }

    public void setCashback(Cashback cashback) {
        this.cashback = cashback;
    }

    public UUID getCashbackId() {
        return cashbackId;
    }

    public void setCashbackId(UUID cashbackId) {
        this.cashbackId = cashbackId;
    }

    public String getAccountId() {
        return accountId;
    }

    public void setAccountId(String accountId) {
        this.accountId = accountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public boolean isWalletCredited() {
        return walletCredited;
    }

    public void setWalletCredited(boolean walletCredited) {
        this.walletCredited = walletCredited;
    }

    public boolean isCashbackRecorded() {
        return cashbackRecorded;
    }

    public void setCashbackRecorded(boolean cashbackRecorded) {
        this.cashbackRecorded = cashbackRecorded;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}
