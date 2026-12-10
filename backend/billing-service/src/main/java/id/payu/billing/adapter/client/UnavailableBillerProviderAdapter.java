package id.payu.billing.adapter.client;

import id.payu.billing.domain.port.out.BillerPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Fail-closed ADR-0057 provider: active whenever no configured HTTP provider
 * bean ({@code billerProviderHttp}) exists. Throws explicitly — the payment
 * flow records the failure instead of silently using a simulator/local path.
 */
@Component("billerProviderUnavailable")
@ConditionalOnMissingBean(name = "billerProviderHttp")
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("!T(org.springframework.util.StringUtils).hasText('${spring.web.client.biller-service.base-url:}') && !T(org.springframework.util.StringUtils).hasText('${payu.biller.provider.base-url:}')")
public class UnavailableBillerProviderAdapter implements BillerPort {

    @Override
    public InquiryResult inquiry(String billerCode, String customerNumber) {
        throw unavailable();
    }

    @Override
    public PaymentResult pay(String billerCode, String customerNumber, BigDecimal amount, String referenceNumber) {
        throw unavailable();
    }

    private IllegalStateException unavailable() {
        return new IllegalStateException("No biller provider configured (payu.biller.provider.base-url empty) — fail-closed");
    }
}
