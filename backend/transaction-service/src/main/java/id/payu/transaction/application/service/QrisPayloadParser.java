package id.payu.transaction.application.service;

import id.payu.transaction.domain.model.QrisPayload;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure EMVCo TLV parser for QRIS payloads (ADR-0052) — no I/O, no credentials.
 * Mirrors the qris-simulator generator format (TLV ids 00/01/52/53/54/58/59/62,
 * CRC16-CCITT-X25 in tag 63). Structural errors throw IllegalArgumentException;
 * CRC mismatch only flips {@link QrisPayload#crcValid()}.
 */
public final class QrisPayloadParser {

    private QrisPayloadParser() {
    }

    public static boolean isEmvcoPayload(String text) {
        return text != null && text.startsWith("000201");
    }

    public static QrisPayload parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("QRIS payload is empty");
        }
        Map<String, String> tags = new LinkedHashMap<>();
        int i = 0;
        while (i < text.length()) {
            if (i + 4 > text.length()) {
                throw new IllegalArgumentException("Truncated EMVCo TLV at offset " + i);
            }
            String id = text.substring(i, i + 2);
            int len;
            try {
                len = Integer.parseInt(text.substring(i + 2, i + 4));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid TLV length at offset " + i, e);
            }
            if (i + 4 + len > text.length()) {
                throw new IllegalArgumentException("TLV " + id + " overruns payload");
            }
            tags.put(id, text.substring(i + 4, i + 4 + len));
            i += 4 + len;
        }
        String merchantName = tags.get("59");
        String reference = tags.get("62");
        BigDecimal amount = null;
        if (tags.containsKey("54") && !tags.get("54").isBlank()) {
            amount = new BigDecimal(tags.get("54"));
        }
        return new QrisPayload(
                tags.get("00"),
                tags.get("01"),
                tags.get("52"),
                tags.get("53"),
                amount,
                tags.get("58"),
                merchantName,
                reference,
                isValidCrc(text));
    }

    /** Validate tag-63 CRC16 (poly 0x1021, init 0xFFFF) — same algorithm as the simulator. */
    public static boolean isValidCrc(String qrContent) {
        if (qrContent == null || qrContent.length() < 8) return false;
        int idx = qrContent.lastIndexOf("6304");
        if (idx < 0 || idx + 8 != qrContent.length()) return false;
        String expected = crc16(qrContent.substring(0, idx + 4));
        return expected.equalsIgnoreCase(qrContent.substring(idx + 4));
    }

    static String crc16(String data) {
        int crc = 0xFFFF;
        for (byte b : data.getBytes(StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int k = 0; k < 8; k++) {
                crc = ((crc & 0x8000) != 0) ? ((crc << 1) ^ 0x1021) : (crc << 1);
                crc &= 0xFFFF;
            }
        }
        return String.format("%04X", crc);
    }
}
