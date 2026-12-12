package id.payu.transaction.domain.model;

public enum TransactionArchiveStatus {
        PENDING,
        PROCESSING,
        COMPLETED,
        FAILED,
        CANCELLED,
        TIMEOUT,
        VALIDATING,
        PENDING_COMPLIANCE_REVIEW,
        PENDING_STEP_UP
    }
