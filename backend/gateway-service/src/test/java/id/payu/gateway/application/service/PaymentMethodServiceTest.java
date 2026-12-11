package id.payu.gateway.application.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Amount/KYC matrix characterization of {@link PaymentMethodService}
 * (loop 92). Boundary literals are scale-2 to pin compareTo-based
 * inclusion at all three guard sites. Currency/userId/partnerId in
 * the context are never read by production (ticketed
 * PAYMETHOD-CONTEXT-IGNORED-001).
 */
class PaymentMethodServiceTest {

    private final PaymentMethodService service = new PaymentMethodService();

    private List<String> codes(BigDecimal amount, String kycStatus) {
        return service.getAvailableMethods(
                        new PaymentMethodService.PaymentContext(amount, "IDR", kycStatus, "user-1", "partner-1"))
                .stream().map(PaymentMethodService.PaymentMethodInfo::code).toList();
    }

    private PaymentMethodService.PaymentMethodInfo byCode(
            List<PaymentMethodService.PaymentMethodInfo> methods, String code) {
        return methods.stream().filter(m -> m.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void nullAmountIncludesVaAndQrisButNotPaylater() {
        assertEquals(List.of("WALLET", "VA_BCA", "VA_BNI", "VA_MANDIRI", "VA_PERMATA", "QRIS", "BANK_TRANSFER"),
                codes(null, null));
    }

    @Test
    void amountBelowVaThresholdExcludesVa() {
        assertEquals(List.of("WALLET", "QRIS", "BANK_TRANSFER"),
                codes(new BigDecimal("9999"), null));
    }

    @Test
    void vaBoundaryAtExactly10000ScaledIncluded() {
        assertEquals(List.of("WALLET", "VA_BCA", "VA_BNI", "VA_MANDIRI", "VA_PERMATA", "QRIS", "BANK_TRANSFER"),
                codes(new BigDecimal("10000.00"), null));
    }

    @Test
    void qrisBoundaryAtExactlyTenMillionScaledIncludedAboveExcluded() {
        assertTrue(codes(new BigDecimal("10000000.00"), null).contains("QRIS"));
        assertEquals(List.of("WALLET", "VA_BCA", "VA_BNI", "VA_MANDIRI", "VA_PERMATA", "PAYLATER", "BANK_TRANSFER"),
                codes(new BigDecimal("10000001"), "VERIFIED"));
    }

    @Test
    void paylaterBoundaryAtExactly100000ScaledIncluded() {
        assertTrue(codes(new BigDecimal("100000.00"), "VERIFIED").contains("PAYLATER"));
        assertFalse(codes(new BigDecimal("99999.99"), "VERIFIED").contains("PAYLATER"));
    }

    @Test
    void paylaterEligibilityAndDescriptionFollowKycCaseInsensitive() {
        for (String status : List.of("VERIFIED", "verified", "Verified")) {
            var methods = service.getAvailableMethods(new PaymentMethodService.PaymentContext(
                    new BigDecimal("500000"), "IDR", status, "u", "p"));
            var paylater = byCode(methods, "PAYLATER");
            assertTrue(paylater.eligible(), status);
            assertEquals("Pay later in 3x, 6x, or 12x installments", paylater.description());
            assertEquals("true", paylater.metadata().get("kycRequired"));
        }

        for (String status : new String[] {null, "PENDING", ""}) {
            var methods = service.getAvailableMethods(new PaymentMethodService.PaymentContext(
                    new BigDecimal("500000"), "IDR", status, "u", "p"));
            var paylater = byCode(methods, "PAYLATER");
            assertFalse(paylater.eligible(), String.valueOf(status));
            assertEquals("KYC verification required to use PayLater", paylater.description());
            assertEquals("true", paylater.metadata().get("kycRequired"));
        }
    }

    @Test
    void feesAndMetadataSpotPins() {
        var methods = service.getAvailableMethods(
                new PaymentMethodService.PaymentContext(null, "IDR", null, "u", "p"));

        assertEquals(0, byCode(methods, "WALLET").fee().compareTo(BigDecimal.ZERO));
        assertEquals(Map.of("minAmount", "100", "maxAmount", "50000000"),
                byCode(methods, "WALLET").metadata());
        assertEquals(0, byCode(methods, "VA_BCA").fee().compareTo(new BigDecimal("4000")));
        assertEquals(0, byCode(methods, "VA_BNI").fee().compareTo(new BigDecimal("4000")));
        assertEquals(0, byCode(methods, "VA_MANDIRI").fee().compareTo(new BigDecimal("4000")));
        assertEquals(0, byCode(methods, "VA_PERMATA").fee().compareTo(new BigDecimal("3500")));
        assertEquals("10000000", byCode(methods, "QRIS").metadata().get("maxAmount"));
    }

    @Test
    void currencyContextIgnoredFeesStayIdr() {
        var methods = service.getAvailableMethods(new PaymentMethodService.PaymentContext(
                new BigDecimal("50000"), "USD", null, "u", "p"));

        assertEquals(List.of("WALLET", "VA_BCA", "VA_BNI", "VA_MANDIRI", "VA_PERMATA", "QRIS", "BANK_TRANSFER"),
                methods.stream().map(PaymentMethodService.PaymentMethodInfo::code).toList());
        for (var method : methods) {
            assertEquals("IDR", method.feeCurrency(), method.code());
        }
    }
}
