package id.payu.account.config;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import id.payu.account.adapter.client.KeycloakServiceTokenProvider;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Configuration(proxyBeanMethods = false)
public class FeignRequestHeaderPropagationConfig {

    static final String E2E_TEST_HEADER = "X-E2E-Test";

    @Bean
    RequestInterceptor requestHeaderPropagationInterceptor(KeycloakServiceTokenProvider tokenProvider) {
        return requestTemplate -> {
            // Loop 178 (AUTH-CONVERTER-003): saga compensation
            // (DELETE /api/v1/auth/users/...) must carry the service token
            // even with no inbound servlet context — this runs BEFORE the
            // ServletRequestAttributes early-return below.
            if (isCompensationDelete(requestTemplate)) {
                requestTemplate.header("Authorization", "Bearer " + tokenProvider.bearerToken());
            }

            RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
            if (!(requestAttributes instanceof ServletRequestAttributes servletRequestAttributes)) {
                return;
            }

            HttpServletRequest request = servletRequestAttributes.getRequest();
            String e2eTestHeader = request.getHeader(E2E_TEST_HEADER);
            if (StringUtils.hasText(e2eTestHeader)) {
                requestTemplate.header(E2E_TEST_HEADER, e2eTestHeader);
            }
        };
    }

    private boolean isCompensationDelete(RequestTemplate requestTemplate) {
        return "DELETE".equalsIgnoreCase(requestTemplate.method())
                && requestTemplate.path() != null
                && requestTemplate.path().startsWith("/api/v1/auth/users/");
    }
}