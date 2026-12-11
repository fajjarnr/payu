package id.payu.security.multitenancy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link TenantContext} (loop 70). Hermetic in both
 * directions: existing TenantDataSourceRlsTest clears without finally,
 * so both setup and teardown clear here.
 */
@DisplayName("TenantContext")
class TenantContextTest {

    @BeforeEach
    void setUp() {
        TenantContext.clear();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Nested
    @DisplayName("set/get semantics")
    class SetGetTests {

        @Test
        @DisplayName("unset context reads default and is not set")
        void unsetReadsDefault() {
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
        }

        @Test
        @DisplayName("explicit tenant is trimmed and reported set")
        void explicitTenantTrimmedAndSet() {
            TenantContext.setTenantId("  tenant-a  ");
            assertThat(TenantContext.getTenantId()).isEqualTo("tenant-a");
            assertThat(TenantContext.isSet()).isTrue();
        }

        @Test
        @DisplayName("null tenant falls back to default")
        void nullFallsBackToDefault() {
            TenantContext.setTenantId(null);
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
        }

        @Test
        @DisplayName("blank tenant falls back to default")
        void blankFallsBackToDefault() {
            TenantContext.setTenantId("   ");
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
        }

        @Test
        @DisplayName("explicit default tenant still reports not-set (pinned quirk, TENANT-DEFAULT-PREUPDATE-001)")
        void explicitDefaultReportsNotSet() {
            // Documented contract: isSet means "explicitly set (not default)".
            // Consequence: TenantEntityListener @PreUpdate validation is
            // skipped under explicit-default exactly as under unset.
            TenantContext.setTenantId(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
        }

        @Test
        @DisplayName("clear restores unset default")
        void clearRestoresUnset() {
            TenantContext.setTenantId("tenant-a");
            TenantContext.clear();
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
        }
    }
}
