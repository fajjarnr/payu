package id.payu.commons.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.cache.service.DistributedAtomicCache;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Characterization coverage for the bean-condition/registration branches
 * behind loops 38/45: a defined-but-uncreated (lazy) interceptor bean is
 * registered and created when {@code addInterceptors} runs, and the
 * same-configuration {@code @ConditionalOnBean} chain silently drops the
 * whole chain — but never the configurer — when its inputs are absent.
 * Note (loop 49, javap-verified on spring-beans 6.2.19 and 7.0.8):
 * {@code getIfAvailable()} also materializes existing definitions, so
 * these tests deliberately do NOT distinguish {@code orderedStream()}
 * from {@code getIfAvailable()}; the loop-45 loan mechanism remains
 * unresolved (see LESSONS L-568).
 */
class IdempotencyAutoConfigurationTest {

    private static class CapturingRegistration extends InterceptorRegistration {
        final List<String> patterns = new ArrayList<>();

        CapturingRegistration(HandlerInterceptor interceptor) {
            super(interceptor);
        }

        @Override
        public InterceptorRegistration addPathPatterns(String... patterns) {
            this.patterns.addAll(List.of(patterns));
            return this;
        }
    }

    private static class CapturingRegistry extends InterceptorRegistry {
        final List<HandlerInterceptor> interceptors = new ArrayList<>();
        final List<CapturingRegistration> registrations = new ArrayList<>();

        @Override
        public InterceptorRegistration addInterceptor(HandlerInterceptor interceptor) {
            interceptors.add(interceptor);
            CapturingRegistration registration = new CapturingRegistration(interceptor);
            registrations.add(registration);
            return registration;
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class LazyInterceptorConfig {

        @Bean
        @Lazy
        IdempotencyInterceptor idempotencyInterceptor() {
            return new IdempotencyInterceptor(mock(IdempotencyService.class), new ObjectMapper());
        }

        @Bean
        IdempotencyProperties idempotencyProperties() {
            IdempotencyProperties properties = new IdempotencyProperties();
            properties.getInterceptor().setPathPattern("/v1/**");
            return properties;
        }

        @Bean
        WebMvcConfigurer idempotencyWebMvcConfigurer(
                ObjectProvider<IdempotencyInterceptor> interceptorProvider,
                IdempotencyProperties properties) {
            return new IdempotencyAutoConfiguration.IdempotencyWebMvcConfiguration()
                    .idempotencyWebMvcConfigurer(interceptorProvider, properties);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class NoInterceptorConfig {

        @Bean
        IdempotencyProperties idempotencyProperties() {
            return new IdempotencyProperties();
        }

        @Bean
        WebMvcConfigurer idempotencyWebMvcConfigurer(
                ObjectProvider<IdempotencyInterceptor> interceptorProvider,
                IdempotencyProperties properties) {
            return new IdempotencyAutoConfiguration.IdempotencyWebMvcConfiguration()
                    .idempotencyWebMvcConfigurer(interceptorProvider, properties);
        }
    }

    @Test
    void configurerRegistersDefinedButUncreatedLazyInterceptor() {
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext(LazyInterceptorConfig.class)) {
            assertThat(context.getBeanFactory().containsSingleton("idempotencyInterceptor"))
                    .as("interceptor definition exists but singleton uncreated")
                    .isFalse();

            WebMvcConfigurer configurer = context.getBean(WebMvcConfigurer.class);
            CapturingRegistry registry = new CapturingRegistry();
            configurer.addInterceptors(registry);

            assertThat(registry.interceptors).hasSize(1);
            assertThat(registry.registrations.get(0).patterns).containsExactly("/v1/**");
            assertThat(context.getBeanFactory().containsSingleton("idempotencyInterceptor")).isTrue();
            assertThat(registry.interceptors.get(0))
                    .isSameAs(context.getBean(IdempotencyInterceptor.class));
        }
    }

    @Test
    void configurerRegistersNothingWhenNoInterceptorBeanExists() {
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext(NoInterceptorConfig.class)) {
            WebMvcConfigurer configurer = context.getBean(WebMvcConfigurer.class);
            CapturingRegistry registry = new CapturingRegistry();

            configurer.addInterceptors(registry);

            assertThat(registry.interceptors).isEmpty();
        }
    }

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(IdempotencyAutoConfiguration.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(DistributedAtomicCache.class, () -> mock(DistributedAtomicCache.class));

    @Test
    void fullChainIsCreatedWhenCachePresent() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(IdempotencyRepository.class);
            assertThat(context).hasSingleBean(IdempotencyService.class);
            assertThat(context).hasSingleBean(IdempotencyInterceptor.class);
            assertThat(context).hasSingleBean(WebMvcConfigurer.class);
            // Loop 158: request-body filter + response-body filter, both /*,
            // distinct orders (MIN_VALUE / MIN_VALUE+1).
            assertThat(context.getBeansOfType(FilterRegistrationBean.class)).hasSize(2);
            FilterRegistrationBean<?> requestRegistration =
                    context.getBean("idempotencyRequestBodyFilter", FilterRegistrationBean.class);
            assertThat(requestRegistration.getUrlPatterns()).containsExactly("/*");
            assertThat(requestRegistration.getOrder()).isEqualTo(Integer.MIN_VALUE);
            assertThat(requestRegistration.getFilter())
                    .isInstanceOf(IdempotencyRequestBodyFilter.class);
            FilterRegistrationBean<?> responseRegistration =
                    context.getBean("idempotencyResponseBodyFilter", FilterRegistrationBean.class);
            assertThat(responseRegistration.getUrlPatterns()).containsExactly("/*");
            assertThat(responseRegistration.getOrder()).isEqualTo(Integer.MIN_VALUE + 1);
            assertThat(responseRegistration.getFilter())
                    .isInstanceOf(IdempotencyResponseBodyFilter.class);
        });
    }

    @Test
    void chainDropsWithoutCacheButConfigurerRemainsAndRegistersNothing() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(IdempotencyAutoConfiguration.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .run(context -> {
                    assertThat(context).doesNotHaveBean(IdempotencyRepository.class);
                    assertThat(context).doesNotHaveBean(IdempotencyService.class);
                    assertThat(context).doesNotHaveBean(IdempotencyInterceptor.class);
                    assertThat(context).doesNotHaveBean(FilterRegistrationBean.class);
                    assertThat(context).hasSingleBean(WebMvcConfigurer.class);

                    CapturingRegistry registry = new CapturingRegistry();
                    context.getBean(WebMvcConfigurer.class).addInterceptors(registry);
                    assertThat(registry.interceptors).isEmpty();
                });
    }

    @Test
    void enabledFalseDropsWholeChainIncludingConfigurer() {
        contextRunner
                .withPropertyValues("payu.idempotency.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(IdempotencyRepository.class);
                    assertThat(context).doesNotHaveBean(IdempotencyService.class);
                    assertThat(context).doesNotHaveBean(IdempotencyInterceptor.class);
                    assertThat(context).doesNotHaveBean(FilterRegistrationBean.class);
                    assertThat(context).doesNotHaveBean(WebMvcConfigurer.class);
                });
    }
}
