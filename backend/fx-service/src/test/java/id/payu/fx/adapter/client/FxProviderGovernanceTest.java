package id.payu.fx.adapter.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.convert.ConversionService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Governance guard: exactly one FxRateProviderPort per environment.
 * Stub must never be selected outside the local profile; an empty
 * provider URL must fail closed to Unavailable.
 */
class FxProviderGovernanceTest {

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(ConversionService.class, ApplicationConversionService::getSharedInstance)
                .withUserConfiguration(
                        HttpFxRateProviderAdapter.class,
                        StubFxRateProviderAdapter.class,
                        UnavailableFxRateProviderAdapter.class);
    }

    @Test
    void containerProfileEmptyUrlNeverSelectsStub() {
        runner()
                .withPropertyValues(
                        "spring.profiles.active=container",
                        "fx.provider.url=",
                        "fx.provider.timeout=3s",
                        "fx.provider.max-age=15m")
                .run(context -> assertThat(context)
                        .doesNotHaveBean(StubFxRateProviderAdapter.class)
                        .hasSingleBean(UnavailableFxRateProviderAdapter.class)
                        .doesNotHaveBean(HttpFxRateProviderAdapter.class));
    }

    @Test
    void defaultProfileEmptyUrlNeverSelectsStub() {
        runner()
                .withPropertyValues(
                        "spring.profiles.active=dev",
                        "fx.provider.url=",
                        "fx.provider.timeout=3s",
                        "fx.provider.max-age=15m")
                .run(context -> assertThat(context)
                        .doesNotHaveBean(StubFxRateProviderAdapter.class)
                        .hasSingleBean(UnavailableFxRateProviderAdapter.class));
    }

    @Test
    void localProfileSelectsStubOnly() {
        runner()
                .withPropertyValues(
                        "spring.profiles.active=local",
                        "fx.provider.url=",
                        "fx.provider.timeout=3s",
                        "fx.provider.max-age=15m")
                .run(context -> assertThat(context)
                        .hasSingleBean(StubFxRateProviderAdapter.class)
                        .doesNotHaveBean(UnavailableFxRateProviderAdapter.class)
                        .doesNotHaveBean(HttpFxRateProviderAdapter.class));
    }
    @Test
    void combinedContainerAndLocalNeverSelectsStub() {
        // Runtime images use SPRING_PROFILES_ACTIVE=container; even if a deployment
        // mistakenly also activates local, the stub must stay excluded because
        // its profile is now "local & !container". With no URL configured the
        // fail-closed Unavailable provider is selected instead.
        runner()
                .withPropertyValues(
                        "spring.profiles.active=container,local",
                        "fx.provider.url=",
                        "fx.provider.timeout=3s",
                        "fx.provider.max-age=15m")
                .run(context -> assertThat(context)
                        .doesNotHaveBean(StubFxRateProviderAdapter.class)
                        .hasSingleBean(UnavailableFxRateProviderAdapter.class)
                        .doesNotHaveBean(HttpFxRateProviderAdapter.class));
    }
}
