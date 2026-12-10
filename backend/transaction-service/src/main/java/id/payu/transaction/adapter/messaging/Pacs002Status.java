package id.payu.transaction.adapter.messaging;

/**
 * ISO 20022 pacs.002 (FIToFIPaymentStatusReport) subset used by the interbank
 * clearing simulator: original transaction reference (= our referenceNumber/UETR),
 * status code (ACCP/ACSC/RJCT) and optional reason code (e.g. AM04).
 */
public record Pacs002Status(String originalReference, String statusCode, String reasonCode) {
}
