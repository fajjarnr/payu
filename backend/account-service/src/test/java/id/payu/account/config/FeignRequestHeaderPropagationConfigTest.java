package id.payu.account.config;

import feign.RequestInterceptor;
import feign.Request;
import feign.RequestTemplate;
import id.payu.account.adapter.client.KeycloakServiceTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FeignRequestHeaderPropagationConfigTest {

    private final FeignRequestHeaderPropagationConfig config = new FeignRequestHeaderPropagationConfig();
    private final KeycloakServiceTokenProvider tokenProvider = mock(KeycloakServiceTokenProvider.class);

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void shouldPropagateE2ETestHeaderWhenPresent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FeignRequestHeaderPropagationConfig.E2E_TEST_HEADER, "crud-stress");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        RequestInterceptor interceptor = config.requestHeaderPropagationInterceptor(tokenProvider);
        RequestTemplate requestTemplate = new RequestTemplate();

        interceptor.apply(requestTemplate);

        assertThat(requestTemplate.headers())
            .containsKey(FeignRequestHeaderPropagationConfig.E2E_TEST_HEADER);
        assertThat(requestTemplate.headers().get(FeignRequestHeaderPropagationConfig.E2E_TEST_HEADER))
            .containsExactly("crud-stress");
    }

    @Test
    void shouldSkipE2ETestHeaderWhenAbsent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        RequestInterceptor interceptor = config.requestHeaderPropagationInterceptor(tokenProvider);
        RequestTemplate requestTemplate = new RequestTemplate();

        interceptor.apply(requestTemplate);

        assertThat(requestTemplate.headers())
            .doesNotContainKey(FeignRequestHeaderPropagationConfig.E2E_TEST_HEADER);
    }
    @Test
    void compensationDeleteCarriesServiceTokenWithoutServletContext() {
        // Loop 178 regression pin: saga compensation runs with no inbound
        // servlet request — Authorization must still be attached.
        when(tokenProvider.bearerToken()).thenReturn("svc-token");
        RequestContextHolder.resetRequestAttributes();

        RequestInterceptor interceptor = config.requestHeaderPropagationInterceptor(tokenProvider);
        RequestTemplate requestTemplate = new RequestTemplate()
                .method(Request.HttpMethod.DELETE)
                .uri("/api/v1/auth/users/user-1");

        interceptor.apply(requestTemplate);

        assertThat(requestTemplate.headers().get("Authorization")).containsExactly("Bearer svc-token");
    }

    @Test
    void nonCompensationRequestsCarryNoAuthorization() {
        RequestInterceptor interceptor = config.requestHeaderPropagationInterceptor(tokenProvider);
        RequestTemplate requestTemplate = new RequestTemplate()
                .method(Request.HttpMethod.POST)
                .uri("/api/v1/auth/register");

        interceptor.apply(requestTemplate);

        assertThat(requestTemplate.headers()).doesNotContainKey("Authorization");
    }

}