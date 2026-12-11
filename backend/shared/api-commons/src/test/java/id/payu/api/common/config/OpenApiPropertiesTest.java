package id.payu.api.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationProperties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Default-value characterization of {@link OpenApiProperties} (loop 85),
 * mirroring the loop-79 ResilienceProperties defaults-pin precedent:
 * pre-instantiated defaults are the contract, setters are not echoed.
 */
class OpenApiPropertiesTest {

    @Test
    void prefixAndDefaultsExact() {
        assertThat(OpenApiProperties.class.getAnnotation(ConfigurationProperties.class).prefix())
                .isEqualTo("payu.openapi");

        OpenApiProperties props = new OpenApiProperties();
        assertThat(props.getTitle()).isNull();
        assertThat(props.getDescription()).isNull();
        assertThat(props.getVersion()).isEqualTo("1.0.0");
        assertThat(props.getContactName()).isEqualTo("PayU Engineering");
        assertThat(props.getContactEmail()).isEqualTo("engineering@payu.fajjjar.my.id");
        assertThat(props.getLicenseName()).isEqualTo("Proprietary");
        assertThat(props.getLicenseUrl()).isEqualTo("https://payu.fajjjar.my.id/license");
        assertThat(props.isAddBearerAuth()).isTrue();
    }
}
