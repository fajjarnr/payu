package id.payu.billing.adapter.client;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ADR-0057 governance: provider selected by explicit config.
 * Configured base-url -> real HTTP adapter; empty base-url -> fail-closed
 * Unavailable adapter (never a silent local/simulator fallback in prod path).
 */
class BillerProviderGovernanceTest {

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withBean(RestTemplate.class, RestTemplate::new)
                .withUserConfiguration(HttpBillerProviderAdapter.class, UnavailableBillerProviderAdapter.class)
                .withPropertyValues(
                        "payu.biller.provider.sign-key=test-sign-key",
                        "payu.biller.provider.timeout=3s");
    }

    @Test
    void emptyBaseUrlFailsClosedToUnavailable() {
        runner().withPropertyValues("payu.biller.provider.base-url=")
                .run(ctx -> assertThat(ctx)
                        .hasSingleBean(UnavailableBillerProviderAdapter.class)
                        .doesNotHaveBean(HttpBillerProviderAdapter.class));
    }

    @Test
    void configuredBaseUrlSelectsHttpAdapter() {
        runner().withPropertyValues("payu.biller.provider.base-url=http://biller-gateway.example:8080")
                .run(ctx -> assertThat(ctx)
                        .hasSingleBean(HttpBillerProviderAdapter.class)
                        .doesNotHaveBean(UnavailableBillerProviderAdapter.class));
    }

    @Test
    void unavailableAdapterThrowsExplicitly() {
        UnavailableBillerProviderAdapter a = new UnavailableBillerProviderAdapter();
        assertThatThrownBy(() -> a.inquiry("PLN", "123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No biller provider configured");
        assertThatThrownBy(() -> a.pay("PLN", "123", BigDecimal.TEN, "ref-1"))
                .isInstanceOf(IllegalStateException.class);
    }
}
