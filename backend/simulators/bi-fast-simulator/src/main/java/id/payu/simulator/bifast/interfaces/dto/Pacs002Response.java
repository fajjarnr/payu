package id.payu.simulator.bifast.interfaces.dto;

import id.payu.simulator.bifast.entity.Transfer;

import java.time.LocalDateTime;

/**
 * ISO 20022 pacs.002 (FIToFIPaymentStatusReport) subset rendered as JSON by the
 * clearing simulator: original reference (= pacs.008 UETR), status code
 * ACCP/ACSC/RJCT, and optional reason (AM04 for insufficient funds).
 */
public record Pacs002Response(
        String originalReference,
        String statusCode,
        String reasonCode,
        LocalDateTime createdAt
) {
    public static Pacs002Response fromTransfer(Transfer transfer, String simulateMode) {
        return switch (transfer.status) {
            case COMPLETED -> new Pacs002Response(
                    transfer.referenceNumber, "ACSC", null, LocalDateTime.now());
            case PENDING, PROCESSING -> new Pacs002Response(
                    transfer.referenceNumber, "ACCP", null, LocalDateTime.now());
            case FAILED -> new Pacs002Response(
                    transfer.referenceNumber, "RJCT",
                    "reject".equalsIgnoreCase(simulateMode) ? "AM04" : transfer.failureReason,
                    LocalDateTime.now());
            case TIMEOUT -> new Pacs002Response(
                    transfer.referenceNumber, "RJCT", "TIMEOUT", LocalDateTime.now());
        };
    }
}
