package id.payu.transaction.domain;

import id.payu.transaction.application.service.QrisPayloadParser;
import id.payu.transaction.domain.model.QrisPayload;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ADR-0052: EMVCo QRIS payload parsing is a pure function (no credentials).
 * Payload shape mirrors the qris-simulator generator (TLV + CRC16-X25).
 */
class QrisPayloadParserTest {

    private static String crc16(String data) {
        int crc = 0xFFFF;
        for (byte b : data.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                crc = ((crc & 0x8000) != 0) ? ((crc << 1) ^ 0x1021) : (crc << 1);
                crc &= 0xFFFF;
            }
        }
        return String.format("%04X", crc);
    }

    private static String payload(String amount, String merchantName, String reference) {
        StringBuilder sb = new StringBuilder("000201010212520400005303360");
        if (amount != null) sb.append("54").append(String.format("%02d", amount.length())).append(amount);
        sb.append("5802ID");
        sb.append("59").append(String.format("%02d", merchantName.length())).append(merchantName);
        sb.append("62").append(String.format("%02d", reference.length())).append(reference);
        String pre = sb + "6304";
        return pre + crc16(pre);
    }

    @Test
    void parsesStaticPayloadFields() {
        QrisPayload p = QrisPayloadParser.parse(payload("50000", "Test Merchant", "INV-001"));
        assertThat(p.payloadFormatIndicator()).isEqualTo("01");
        assertThat(p.pointOfInitiation()).isEqualTo("12");
        assertThat(p.currencyCode()).isEqualTo("360");
        assertThat(p.countryCode()).isEqualTo("ID");
        assertThat(p.amount()).isEqualByComparingTo(new BigDecimal("50000"));
        assertThat(p.merchantName()).isEqualTo("Test Merchant");
        assertThat(p.reference()).isEqualTo("INV-001");
        assertThat(p.crcValid()).isTrue();
    }

    @Test
    void tamperedPayloadFailsCrc() {
        String good = payload("50000", "Test Merchant", "INV-001");
        String tampered = good.substring(0, good.length() - 1) + (good.endsWith("0") ? "1" : "0");
        QrisPayload p = QrisPayloadParser.parse(tampered);
        assertThat(p.crcValid()).isFalse();
    }

    @Test
    void truncatedPayloadThrows() {
        assertThatThrownBy(() -> QrisPayloadParser.parse("0002010102"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> QrisPayloadParser.parse(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void digitCodeIsNotPayloadButStillAcceptedAsReference() {
        // Legacy ProcessQrisPaymentCommand carries a numeric qrisCode, not EMVCo text.
        assertThat(QrisPayloadParser.isEmvcoPayload("0002010102125204000053033605802ID6304ABCD")).isTrue();
        assertThat(QrisPayloadParser.isEmvcoPayload("123456789012")).isFalse();
    }
}
