package id.payu.billing.adapter.client;

import id.payu.billing.domain.port.out.BillerPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * ADR-0057 generic HTTP biller provider adapter (SNAP-style inquiry/pay).
 * Selected ONLY when {@code payu.biller.provider.base-url} is configured;
 * otherwise {@link UnavailableBillerProviderAdapter} fails closed.
 * The legacy simulator-bound {@link BillerAdapter} remains for the simulator
 * path — this adapter is the production-provider seam (config-driven).
 */
@Slf4j
@Component("billerProviderHttp")
@ConditionalOnProperty(name = "payu.biller.provider.base-url")
@ConditionalOnExpression("T(org.springframework.util.StringUtils).hasText('${payu.biller.provider.base-url:}')")
public class HttpBillerProviderAdapter implements BillerPort {

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final String signKey;

    public HttpBillerProviderAdapter(RestTemplate restTemplate,
                                     @Value("${payu.biller.provider.base-url}") String baseUrl,
                                     @Value("${payu.biller.provider.sign-key:}") String signKey) {
        this.restTemplate = restTemplate;
        this.baseUrl = StringUtils.trimTrailingCharacter(baseUrl, '/');
        this.signKey = signKey;
    }

    @Override
    public InquiryResult inquiry(String billerCode, String customerNumber) {
        try {
            BillerClient.InquiryResponse resp = restTemplate.postForObject(
                    baseUrl + "/api/v1/biller/inquiry",
                    new BillerClient.InquiryRequest(billerCode, customerNumber),
                    BillerClient.InquiryResponse.class);
            if (resp == null) {
                return new InquiryResult("96", "SYSTEM_ERROR: empty provider response", null, null);
            }
            return new InquiryResult(resp.responseCode(), resp.responseMessage(), resp.customerName(), resp.outstandingAmount());
        } catch (Exception e) {
            log.error("Biller provider inquiry failed: biller={}, customer={}, error={}", billerCode, customerNumber, e.getMessage());
            return new InquiryResult("96", "SYSTEM_ERROR: " + e.getMessage(), null, null);
        }
    }

    @Override
    public PaymentResult pay(String billerCode, String customerNumber, BigDecimal amount, String referenceNumber) {
        try {
            BillerClient.PaymentResponse resp = restTemplate.postForObject(
                    baseUrl + "/api/v1/biller/pay",
                    new BillerClient.PaymentRequest(billerCode, customerNumber, amount, referenceNumber),
                    BillerClient.PaymentResponse.class);
            if (resp == null) {
                return new PaymentResult("96", "SYSTEM_ERROR: empty provider response", null, "FAILED", null);
            }
            Instant completedAt = resp.completedAt() != null ? Instant.parse(resp.completedAt()) : null;
            return new PaymentResult(resp.responseCode(), resp.responseMessage(), resp.billerTransactionId(), resp.status(), completedAt);
        } catch (Exception e) {
            log.error("Biller provider pay failed: biller={}, customer={}, ref={}, error={}", billerCode, customerNumber, referenceNumber, e.getMessage());
            return new PaymentResult("96", "SYSTEM_ERROR: " + e.getMessage(), null, "FAILED", null);
        }
    }
}
