package id.payu.transaction.domain.model;

import java.math.BigDecimal;

/**
 * Parsed EMVCo QRIS payload fields (ADR-0052). {@code amount} is null for
 * static payloads without tag 54; {@code crcValid} reports tag-63 CRC16 check
 * (parse succeeds structurally even when CRC mismatches — caller decides).
 */
public record QrisPayload(
        String payloadFormatIndicator,
        String pointOfInitiation,
        String merchantCategoryCode,
        String currencyCode,
        BigDecimal amount,
        String countryCode,
        String merchantName,
        String reference,
        boolean crcValid
) {
}
