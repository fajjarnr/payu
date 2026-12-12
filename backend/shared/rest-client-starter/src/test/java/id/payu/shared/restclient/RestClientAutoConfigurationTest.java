package id.payu.shared.restclient;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link RestClientAutoConfiguration} (loop 66) —
 * completes rest-client-starter coverage (5/5 classes).
 *
 * <p>Fixed (loop 152, RESTCLIENT-BEAN-NAME-001): the back-off condition now
 * matches the bean name {@code payuDefaultRestClient} and the wrapper
 * injection is explicitly `@Qualifier`-ed — a legacy bean named
 * {@code payuRestClient} no longer suppresses the default (pinned regression).
 *
 * <p>Resilience4j 2.4.0 accessors: retry exceptions have no getters —
 * asserted through {@code getExceptionPredicate()} (retry set AND NOT
 * ignore set; load-bearing because the client exception extends
 * IOException). Circuit-breaker wait duration surfaces as a constant
 * interval function.
 */
class RestClientAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RestClientAutoConfiguration.class));

    private static RestClientErrorHandler.ExternalServiceClientException clientError() {
        return new RestClientErrorHandler.ExternalServiceClientException("EXT_CLIENT_ERROR", "bad request");
    }

    private static RestClientErrorHandler.ExternalServiceUnavailableException unavailableError() {
        return new RestClientErrorHandler.ExternalServiceUnavailableException("EXT_SERVER_ERROR", "downstream down");
    }

    @Test
    void defaultsRegisterAllBeansWithPropertyDrivenRegistryConfigs() {
        runner.run(context -> {
            assertThat(context).hasBean("payuRestClientBuilder");
            assertThat(context).hasBean("payuDefaultRestClient");
            assertThat(context).doesNotHaveBean("payuRestClient");
            assertThat(context).hasSingleBean(RestClient.Builder.class);
            assertThat(context).hasSingleBean(RestClient.class);
            assertThat(context).hasBean("restClientCircuitBreakerRegistry");
            assertThat(context).hasBean("restClientRetryRegistry");
            assertThat(context).hasBean("payuRestClientWrapper");
            assertThat(context).hasSingleBean(PayuRestClient.class);
            assertThat(context).hasBean("restTemplate");
            assertThat(context).hasSingleBean(RestTemplate.class);

            CircuitBreakerConfig cb = context.getBean("restClientCircuitBreakerRegistry", CircuitBreakerRegistry.class)
                    .getConfiguration("default").orElseThrow();
            assertThat(cb.getFailureRateThreshold()).isEqualTo(50f);
            assertThat(cb.getSlidingWindowSize()).isEqualTo(20);
            assertThat(cb.getMinimumNumberOfCalls()).isEqualTo(5);
            assertThat(cb.getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(3);
            assertThat(cb.getSlidingWindowType()).isEqualTo(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED);
            assertThat(cb.isAutomaticTransitionFromOpenToHalfOpenEnabled()).isTrue();
            assertThat(cb.getWaitIntervalFunctionInOpenState().apply(1)).isEqualTo(10_000L);
            assertThat(cb.getIgnoreExceptionPredicate().test(clientError())).isTrue();
            assertThat(cb.getIgnoreExceptionPredicate().test(new IOException("io"))).isFalse();
            assertThat(cb.getIgnoreExceptionPredicate().test(unavailableError())).isFalse();

            RetryConfig retry = context.getBean("restClientRetryRegistry", RetryRegistry.class)
                    .getConfiguration("default").orElseThrow();
            assertThat(retry.getMaxAttempts()).isEqualTo(3);
            // Client exception extends IOException (retryable) but is ignored.
            assertThat(retry.getExceptionPredicate().test(clientError())).isFalse();
            assertThat(retry.getExceptionPredicate().test(unavailableError())).isTrue();
            assertThat(retry.getExceptionPredicate().test(new IOException("io"))).isTrue();
        });
    }

    @Test
    void globallyDisabledRemovesAutoConfigurationPropertiesAndBeans() {
        runner.withPropertyValues("payu.rest-client.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(RestClientAutoConfiguration.class);
                    assertThat(context).doesNotHaveBean(RestClientProperties.class);
                    assertThat(context).doesNotHaveBean("payuRestClientBuilder");
                    assertThat(context).doesNotHaveBean("payuDefaultRestClient");
                    assertThat(context).doesNotHaveBean("restTemplate");
                    assertThat(context).doesNotHaveBean(PayuRestClient.class);
                });
    }

    @Test
    void customPropertiesBindAndFlowIntoRegistryConfigs() {
        runner.withPropertyValues(
                        "payu.rest-client.connect-timeout=1234",
                        "payu.rest-client.read-timeout=5678",
                        "payu.rest-client.max-retries=5",
                        "payu.rest-client.circuit-breaker-failure-rate-threshold=75",
                        "payu.rest-client.circuit-breaker-wait-duration=30s",
                        "payu.rest-client.circuit-breaker-sliding-window-size=7",
                        "payu.rest-client.circuit-breaker-minimum-calls=2",
                        "payu.rest-client.services.bi-fast.base-url=https://api.bi-fast.id")
                .run(context -> {
                    RestClientProperties props = context.getBean(RestClientProperties.class);
                    assertThat(props.getConnectTimeout()).isEqualTo(1234);
                    assertThat(props.getReadTimeout()).isEqualTo(5678);
                    assertThat(props.getMaxRetries()).isEqualTo(5);

                    RestClientProperties.ServiceClientProperties service = props.getServices().get("bi-fast");
                    assertThat(service).isNotNull();
                    assertThat(service.getBaseUrl()).isEqualTo("https://api.bi-fast.id");
                    assertThat(service.getConnectTimeout()).isEqualTo(-1);

                    CircuitBreakerConfig cb = context.getBean("restClientCircuitBreakerRegistry", CircuitBreakerRegistry.class)
                            .getConfiguration("default").orElseThrow();
                    assertThat(cb.getFailureRateThreshold()).isEqualTo(75f);
                    assertThat(cb.getSlidingWindowSize()).isEqualTo(7);
                    assertThat(cb.getMinimumNumberOfCalls()).isEqualTo(2);
                    assertThat(cb.getWaitIntervalFunctionInOpenState().apply(1)).isEqualTo(30_000L);

                    RetryConfig retry = context.getBean("restClientRetryRegistry", RetryRegistry.class)
                            .getConfiguration("default").orElseThrow();
                    assertThat(retry.getMaxAttempts()).isEqualTo(5);
                });
    }

    @Test
    void customNamedBuilderIsUsedForDefaultClient() {
        RestClient.Builder customBuilder = mock(RestClient.Builder.class);
        RestClient customClient = mock(RestClient.class);
        when(customBuilder.build()).thenReturn(customClient);
        runner.withBean("payuRestClientBuilder", RestClient.Builder.class, () -> customBuilder)
                .run(context -> {
                    assertThat(context.getBean("payuRestClientBuilder")).isSameAs(customBuilder);
                    assertThat(context.getBean(RestClient.class)).isSameAs(customClient);
                });
    }

    @Test
    void customRestTemplateBacksOffTypeOnlyCondition() {
        RestTemplate custom = new RestTemplate();
        runner.withBean("customRestTemplate", RestTemplate.class, () -> custom)
                .run(context -> {
                    assertThat(context).doesNotHaveBean("restTemplate");
                    assertThat(context).hasSingleBean(RestTemplate.class);
                    assertThat(context.getBean(RestTemplate.class)).isSameAs(custom);
                });
    }

    @Test
    void customDefaultRestClientBacksOffByAlignedName() {
        RestClient custom = mock(RestClient.class);
        runner.withBean("payuDefaultRestClient", RestClient.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasSingleBean(RestClient.class);
                    assertThat(context.getBean(RestClient.class)).isSameAs(custom);
                    assertThat(context).hasBean("payuRestClientWrapper");
                });
    }

    @Test
    void legacyPayuRestClientNameNoLongerBacksOffDefault() {
        // Intentional breaking change (designer-decided option A): a bean
        // named payuRestClient does NOT suppress the default anymore; the
        // @Qualifier on the wrapper keeps injection deterministic.
        RestClient custom = mock(RestClient.class);
        runner.withBean("payuRestClient", RestClient.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasBean("payuRestClient");
                    assertThat(context.getBean("payuRestClient")).isSameAs(custom);
                    assertThat(context).hasBean("payuDefaultRestClient");
                });
    }

    @Test
    void customPayuRestClientBacksOffWrapper() {
        PayuRestClient custom = new PayuRestClient(
                RestClient.builder().build(), CircuitBreakerRegistry.ofDefaults(), RetryRegistry.ofDefaults());
        runner.withBean("customPayuRestClient", PayuRestClient.class, () -> custom)
                .run(context -> {
                    assertThat(context).doesNotHaveBean("payuRestClientWrapper");
                    assertThat(context.getBean(PayuRestClient.class)).isSameAs(custom);
                });
    }
}
