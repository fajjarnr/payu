package id.payu.logging.config;

import id.payu.logging.filter.CorrelationIdFilter;
import id.payu.logging.filter.CorrelationIdWebFilter;
import id.payu.logging.filter.RequestLoggingFilter;
import id.payu.logging.filter.TraceIdFilter;
import id.payu.logging.filter.TraceIdWebFilter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import org.springframework.web.server.WebFilter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of {@link PayuLoggingAutoConfiguration} bean
 * conditions (loop 65) — the last untested class in logging-starter.
 *
 * <p>Web-type simulation is via the runner's context class (Boot 4.1.0:
 * servlet runner supplies MockServletContext + web application context,
 * reactive runner the reactive counterpart), which is what
 * {@code @ConditionalOnWebApplication} evaluates — plain
 * ApplicationContextRunner would match neither type. First in-repo use
 * of the web runners, justified by the conditional web-type beans.
 * Pins the default-off divergence: request-logging has no
 * {@code matchIfMissing} while correlation/tracing default on.
 */
class PayuLoggingAutoConfigurationTest {

    private final WebApplicationContextRunner servletRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PayuLoggingAutoConfiguration.class));

    private final ReactiveWebApplicationContextRunner reactiveRunner = new ReactiveWebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PayuLoggingAutoConfiguration.class));

    @Test
    void servletDefaultsRegisterCorrelationAndTraceButNotRequestLogging() {
        servletRunner.run(context -> {
            assertThat(context).hasBean("correlationIdFilter");
            assertThat(context).hasBean("traceIdFilter");
            assertThat(context).doesNotHaveBean("requestLoggingFilter");

            FilterRegistrationBean<?> correlation = context.getBean("correlationIdFilter", FilterRegistrationBean.class);
            assertThat(correlation.getFilter()).isInstanceOf(CorrelationIdFilter.class);
            assertThat(correlation.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
            assertThat(correlation.getUrlPatterns()).contains("/*");

            FilterRegistrationBean<?> trace = context.getBean("traceIdFilter", FilterRegistrationBean.class);
            assertThat(trace.getFilter()).isInstanceOf(TraceIdFilter.class);
            assertThat(trace.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE + 1);
            assertThat(trace.getUrlPatterns()).contains("/*");
        });
    }

    @Test
    void globalDisableRemovesAutoConfigurationAndAllFilterBeans() {
        servletRunner
                .withPropertyValues("payu.logging.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(PayuLoggingAutoConfiguration.class);
                    assertThat(context).doesNotHaveBean(PayuLoggingProperties.class);
                    assertThat(context).doesNotHaveBean("correlationIdFilter");
                    assertThat(context).doesNotHaveBean("traceIdFilter");
                    assertThat(context).doesNotHaveBean("requestLoggingFilter");
                });
    }

    @Test
    void correlationDisabledRemovesOnlyCorrelationFilter() {
        servletRunner
                .withPropertyValues("payu.logging.correlation.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean("correlationIdFilter");
                    assertThat(context).hasBean("traceIdFilter");
                });
    }

    @Test
    void requestLoggingEnabledRegistersWithOrderPlusTen() {
        servletRunner
                .withPropertyValues("payu.logging.request-logging.enabled=true")
                .run(context -> {
                    assertThat(context).hasBean("requestLoggingFilter");
                    FilterRegistrationBean<?> registration =
                            context.getBean("requestLoggingFilter", FilterRegistrationBean.class);
                    assertThat(registration.getFilter()).isInstanceOf(RequestLoggingFilter.class);
                    assertThat(registration.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE + 10);
                    assertThat(registration.getUrlPatterns()).contains("/*");
                });
    }

    @Test
    void customNamedCorrelationBeanBacksOffAutoConfiguration() {
        FilterRegistrationBean<CorrelationIdFilter> custom = new FilterRegistrationBean<>();
        custom.setFilter(new CorrelationIdFilter(new PayuLoggingProperties()));
        servletRunner
                .withBean("correlationIdFilter", FilterRegistrationBean.class, () -> custom)
                .run(context -> assertThat(context.getBean("correlationIdFilter")).isSameAs(custom));
    }

    @Test
    void reactiveDefaultsRegisterWebFiltersWithoutServletBeans() {
        reactiveRunner.run(context -> {
            assertThat(context).hasBean("correlationIdWebFilter");
            assertThat(context).hasBean("traceIdWebFilter");
            assertThat(context.getBean("correlationIdWebFilter")).isInstanceOf(CorrelationIdWebFilter.class);
            assertThat(context.getBean("traceIdWebFilter")).isInstanceOf(TraceIdWebFilter.class);
            assertThat(context.getBean("correlationIdWebFilter", WebFilter.class))
                    .isInstanceOf(CorrelationIdWebFilter.class);
            assertThat(context).doesNotHaveBean("correlationIdFilter");
            assertThat(context).doesNotHaveBean("traceIdFilter");
            assertThat(context).doesNotHaveBean("requestLoggingFilter");
        });
    }
}
