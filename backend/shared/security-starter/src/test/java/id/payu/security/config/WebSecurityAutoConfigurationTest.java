package id.payu.security.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Characterization of {@link WebSecurityAutoConfiguration} (loop 73).
 *
 * <p>Harness facts proven here: building the chain in a bare web runner
 * requires a stub {@code JwtDecoder} bean (the jwt configurer falls back
 * to {@code context.getBean(JwtDecoder.class)} at build; nothing in the
 * starter provides one and Boot's issuer-based decoder would do live OIDC
 * discovery). CORS assertions target origin PATTERNS (the bean sets
 * pattern list, allowedOrigins stays null) and the registered map via
 * {@code getCorsConfigurations()}. maxAge 3600 default comes from
 * SecurityProperties.Cors (3600L passing the >0 guard), not from
 * CorsConfiguration defaults.
 */
@DisplayName("WebSecurityAutoConfiguration")
class WebSecurityAutoConfigurationTest {

    private final WebSecurityAutoConfiguration webSecurity = new WebSecurityAutoConfiguration();

    private CorsConfiguration corsOf(SecurityProperties props) {
        CorsConfigurationSource source = webSecurity.corsConfigurationSource(props);
        return ((UrlBasedCorsConfigurationSource) source).getCorsConfigurations().get("/**");
    }

    @Nested
    @DisplayName("corsConfigurationSource bean logic (direct instantiation)")
    class CorsBeanTests {

        @Test
        @DisplayName("defaults: localhost pattern, default methods/headers, no credentials, maxAge 3600 from props")
        void defaultsApplied() {
            CorsConfiguration cors = corsOf(new SecurityProperties());

            assertThat(cors.getAllowedOrigins()).isNull();
            assertThat(cors.getAllowedOriginPatterns()).containsExactly("http://localhost:3000");
            assertThat(cors.getAllowedMethods()).containsExactly("GET", "POST", "PUT", "DELETE", "OPTIONS");
            assertThat(cors.getAllowedHeaders()).containsExactly(
                    "Authorization", "Content-Type", "X-Request-ID", "X-Correlation-ID");
            assertThat(cors.getExposedHeaders()).isNull();
            assertThat(cors.getAllowCredentials()).isFalse();
            assertThat(cors.getMaxAge()).isEqualTo(3600L);
        }

        @Test
        @DisplayName("empty origins falls back to localhost while empty methods/headers are preserved (asymmetry pin)")
        void emptyOriginsDefaultsButEmptyMethodsPreserved() {
            SecurityProperties props = new SecurityProperties();
            props.getCors().setAllowedOrigins(List.of());
            props.getCors().setAllowedMethods(List.of());
            props.getCors().setAllowedHeaders(List.of());
            props.getCors().setExposedHeaders(List.of());

            CorsConfiguration cors = corsOf(props);

            assertThat(cors.getAllowedOriginPatterns()).containsExactly("http://localhost:3000");
            assertThat(cors.getAllowedMethods()).isEmpty();
            assertThat(cors.getAllowedHeaders()).isEmpty();
            assertThat(cors.getExposedHeaders()).isEmpty();
        }

        @Test
        @DisplayName("custom values flow through incl. credentials and exposed headers")
        void customValuesApplied() {
            SecurityProperties props = new SecurityProperties();
            props.getCors().setAllowedOrigins(List.of("https://app.example.com"));
            props.getCors().setAllowedMethods(List.of("GET", "PATCH"));
            props.getCors().setAllowedHeaders(List.of("X-Custom"));
            props.getCors().setExposedHeaders(List.of("X-Total-Count"));
            props.getCors().setAllowCredentials(true);
            props.getCors().setMaxAge(7200);

            CorsConfiguration cors = corsOf(props);

            assertThat(cors.getAllowedOriginPatterns()).containsExactly("https://app.example.com");
            assertThat(cors.getAllowedMethods()).containsExactly("GET", "PATCH");
            assertThat(cors.getAllowedHeaders()).containsExactly("X-Custom");
            assertThat(cors.getExposedHeaders()).containsExactly("X-Total-Count");
            assertThat(cors.getAllowCredentials()).isTrue();
            assertThat(cors.getMaxAge()).isEqualTo(7200L);
        }

        @Test
        @DisplayName("maxAge zero or negative leaves maxAge unset (null)")
        void nonPositiveMaxAgeUnset() {
            SecurityProperties zero = new SecurityProperties();
            zero.getCors().setMaxAge(0);
            assertThat(corsOf(zero).getMaxAge()).isNull();

            SecurityProperties negative = new SecurityProperties();
            negative.getCors().setMaxAge(-5);
            assertThat(corsOf(negative).getMaxAge()).isNull();
        }
    }

    @Nested
    @DisplayName("runner bean conditions")
    class RunnerTests {

        private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(WebSecurityAutoConfiguration.class))
                .withBean(JwtDecoder.class, () -> mock(JwtDecoder.class))
                // CorsConfigurer.lookup falls back to a context bean at build;
                // stub it so the chain can build without Boot MVC registration.
                .withBean("corsStub", CorsConfigurationSource.class, () -> mock(CorsConfigurationSource.class));

        @Test
        @DisplayName("default context builds a SecurityFilterChain, CORS bean absent by default")
        void defaultContextBuildsChainWithoutCors() {
            runner.run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context).hasSingleBean(SecurityFilterChain.class);
                // Named auto-config bean absent (only the stub source exists).
                assertThat(context).doesNotHaveBean("corsConfigurationSource");
            });
        }

        @Test
        @DisplayName("cors.enabled=true registers the CORS source bean")
        void corsEnabledRegistersSource() {
            new WebApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(WebSecurityAutoConfiguration.class))
                    .withBean(JwtDecoder.class, () -> mock(JwtDecoder.class))
                    .withPropertyValues("payu.security.cors.enabled=true")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context).hasBean("corsConfigurationSource");
                        assertThat(context).hasSingleBean(SecurityFilterChain.class);
                    });
        }

        @Test
        @DisplayName("custom SecurityFilterChain backs off the whole auto-configuration")
        void customChainBacksOffEverything() {
            SecurityFilterChain custom = mock(SecurityFilterChain.class);
            new WebApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(WebSecurityAutoConfiguration.class))
                    .withBean(SecurityFilterChain.class, () -> custom)
                    .withPropertyValues("payu.security.cors.enabled=true")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context.getBean(SecurityFilterChain.class)).isSameAs(custom);
                        assertThat(context).doesNotHaveBean(CorsConfigurationSource.class);
                    });
        }

        @Test
        @DisplayName("test profile disables the whole configuration behaviorally")
        void testProfileDisablesConfiguration() {
            new WebApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(WebSecurityAutoConfiguration.class))
                    .withPropertyValues("spring.profiles.active=test", "payu.security.cors.enabled=true")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context).doesNotHaveBean(SecurityFilterChain.class);
                        assertThat(context).doesNotHaveBean(CorsConfigurationSource.class);
                    });
        }
    }

    @Nested
    @DisplayName("customizer failure wrapping")
    class CustomizerFailureTests {

        private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(WebSecurityAutoConfiguration.class))
                .withBean(JwtDecoder.class, () -> mock(JwtDecoder.class))
                .withBean("corsStub", CorsConfigurationSource.class, () -> mock(CorsConfigurationSource.class));

        @Test
        @DisplayName("throwing customize() fails startup wrapped with contract message")
        void customizeFailureWrapped() {
            SecurityConfigurerCustomizer throwing = new SecurityConfigurerCustomizer() {
                @Override
                public void customize(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
                    throw new IllegalStateException("authz boom");
                }
            };
            runner.withBean(SecurityConfigurerCustomizer.class, () -> throwing)
                    .run(context -> {
                        assertThat(context).hasFailed();
                        assertThat(context.getStartupFailure().toString())
                                .contains("Security configurer customizer failed");
                    });
        }

        @Test
        @DisplayName("throwing configure(HttpSecurity) fails startup wrapped with contract message")
        void configureFailureWrapped() {
            SecurityConfigurerCustomizer throwing = new SecurityConfigurerCustomizer() {
                @Override
                public void customize(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
                }

                @Override
                public void configure(HttpSecurity http) {
                    throw new IllegalStateException("http boom");
                }
            };
            runner.withBean(SecurityConfigurerCustomizer.class, () -> throwing)
                    .run(context -> {
                        assertThat(context).hasFailed();
                        assertThat(context.getStartupFailure().toString())
                                .contains("Security configurer configure(HttpSecurity) failed");
                    });
        }
    }

    @Nested
    @DisplayName("reflection-pinned conditions")
    class ReflectionTests {

        @Test
        @DisplayName("class conditions pin web-application and missing-chain gates")
        void classConditionsPinned() {
            assertThat(WebSecurityAutoConfiguration.class.getAnnotation(ConditionalOnWebApplication.class))
                    .isNotNull();
            ConditionalOnMissingBean backOff =
                    WebSecurityAutoConfiguration.class.getAnnotation(ConditionalOnMissingBean.class);
            assertThat(backOff).isNotNull();
            assertThat(backOff.value()).contains(SecurityFilterChain.class);
        }

        @Test
        @DisplayName("cors method property gate attributes pinned (matchIfMissing false)")
        void corsMethodGatePinned() throws Exception {
            Method method = WebSecurityAutoConfiguration.class.getMethod("corsConfigurationSource", SecurityProperties.class);
            ConditionalOnProperty gate = method.getAnnotation(ConditionalOnProperty.class);
            assertThat(gate).isNotNull();
            assertThat(gate.prefix()).isEqualTo("payu.security.cors");
            assertThat(gate.name()).containsExactly("enabled");
            assertThat(gate.havingValue()).isEqualTo("true");
            assertThat(gate.matchIfMissing()).isFalse();
        }
    }
}
