package id.payu.api.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization coverage for the two trivial auto-configurations
 * (loop 51): OpenAPI bean defaults/overrides/back-off and the Clock
 * bean back-off. The servers assertion pins the loop-51 decision:
 * only the Local Development entry — the former fabricated
 * per-service "Production" host resolved nowhere (routes are
 * per-env gateway hosts), so it was dropped, not re-domained.
 */
class OpenApiAutoConfigurationTest {

    private final ApplicationContextRunner openApiRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OpenApiAutoConfiguration.class));

    @Test
    void defaultsDeriveTitleAndDescriptionFromApplicationName() {
        openApiRunner
                .withPropertyValues("spring.application.name=wallet-service")
                .run(context -> {
                    OpenAPI openAPI = context.getBean(OpenAPI.class);

                    assertThat(openAPI.getInfo().getTitle()).isEqualTo("Wallet Service API");
                    assertThat(openAPI.getInfo().getDescription()).isEqualTo("API for Wallet Service API");
                    assertThat(openAPI.getInfo().getContact().getName()).isEqualTo("PayU Engineering");
                    assertThat(openAPI.getInfo().getLicense().getName()).isEqualTo("Proprietary");
                    assertThat(openAPI.getSecurity()).hasSize(1);
                    assertThat(openAPI.getSecurity().get(0).keySet()).containsExactly("bearerAuth");
                    assertThat(openAPI.getComponents().getSecuritySchemes()).containsKey("bearerAuth");
                    assertThat(openAPI.getComponents().getSecuritySchemes().get("bearerAuth").getType())
                            .isEqualTo(io.swagger.v3.oas.models.security.SecurityScheme.Type.HTTP);
                    assertThat(openAPI.getComponents().getSecuritySchemes().get("bearerAuth").getScheme())
                            .isEqualTo("bearer");
                    assertThat(openAPI.getComponents().getSecuritySchemes().get("bearerAuth").getBearerFormat())
                            .isEqualTo("JWT");
                    assertThat(openAPI.getServers()).hasSize(1);
                    assertThat(openAPI.getServers().get(0).getUrl())
                            .isEqualTo("http://localhost:8080");
                    assertThat(openAPI.getServers().get(0).getDescription())
                            .isEqualTo("Local Development");
                });
    }

    @Test
    void localServerUrlHonorsServerPort() {
        openApiRunner
                .withPropertyValues("spring.application.name=wallet-service", "server.port=9090")
                .run(context -> assertThat(context.getBean(OpenAPI.class).getServers().get(0).getUrl())
                        .isEqualTo("http://localhost:9090"));
    }

    @Test
    void explicitPropertiesOverrideAllDefaultsAndDisableBearer() {
        openApiRunner
                .withPropertyValues(
                        "spring.application.name=wallet-service",
                        "payu.openapi.title=Custom Title",
                        "payu.openapi.description=Custom Description",
                        "payu.openapi.version=2.3.4",
                        "payu.openapi.contact-name=Team X",
                        "payu.openapi.contact-email=team@example.id",
                        "payu.openapi.license-name=Apache-2.0",
                        "payu.openapi.license-url=https://example.id/lic",
                        "payu.openapi.add-bearer-auth=false")
                .run(context -> {
                    OpenAPI openAPI = context.getBean(OpenAPI.class);

                    assertThat(openAPI.getInfo().getTitle()).isEqualTo("Custom Title");
                    assertThat(openAPI.getInfo().getDescription()).isEqualTo("Custom Description");
                    assertThat(openAPI.getInfo().getVersion()).isEqualTo("2.3.4");
                    assertThat(openAPI.getInfo().getContact().getName()).isEqualTo("Team X");
                    assertThat(openAPI.getInfo().getContact().getEmail()).isEqualTo("team@example.id");
                    assertThat(openAPI.getInfo().getLicense().getName()).isEqualTo("Apache-2.0");
                    assertThat(openAPI.getInfo().getLicense().getUrl()).isEqualTo("https://example.id/lic");
                    assertThat(openAPI.getSecurity()).isNullOrEmpty();
                });
    }

    @Test
    void emptyApplicationNameFallsBackToGenericTitle() {
        openApiRunner
                .withPropertyValues("spring.application.name=")
                .run(context -> assertThat(context.getBean(OpenAPI.class).getInfo().getTitle())
                        .isEqualTo("PayU Service API"));
    }

    @Test
    void userDefinedOpenApiBeanBacksOff() {
        OpenAPI custom = new OpenAPI();
        openApiRunner
                .withBean(OpenAPI.class, () -> custom)
                .run(context -> assertThat(context.getBean(OpenAPI.class)).isSameAs(custom));
    }

    private final ApplicationContextRunner clockRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ApiCommonsAutoConfiguration.class));

    @Test
    void clockBeanDefaultsToSystemUtc() {
        clockRunner.run(context -> {
            Clock clock = context.getBean(Clock.class);
            assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
            assertThat(Math.abs(java.time.Duration.between(clock.instant(), Instant.now()).toSeconds()))
                    .isLessThan(10);
        });
    }

    @Test
    void userDefinedClockBacksOff() {
        Clock fixed = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        clockRunner
                .withBean(Clock.class, () -> fixed)
                .run(context -> assertThat(context.getBean(Clock.class)).isSameAs(fixed));
    }
}
