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
        @DisplayName("null tenant falls back to default and is not explicitly set")
        void nullFallsBackToDefault() {
            TenantContext.setTenantId(null);
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
            assertThat(TenantContext.isExplicitlySet()).isFalse();
        }

        @Test
        @DisplayName("blank tenant falls back to default and is not explicitly set")
        void blankFallsBackToDefault() {
            TenantContext.setTenantId("   ");
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
            assertThat(TenantContext.isExplicitlySet()).isFalse();
        }

        @Test
        @DisplayName("explicit default tenant: isSet stays false but explicitly-set is true (TENANT-DEFAULT-PREUPDATE-001)")
        void explicitDefaultReportsNotSet() {
            // isSet keeps its documented contract ("set and not default") for
            // existing consumers; isExplicitlySet tracks that a non-blank value
            // was supplied, so the @PreUpdate guard can distinguish
            // explicit-default from unset (background) context.
            TenantContext.setTenantId(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
            assertThat(TenantContext.isExplicitlySet()).isTrue();
        }

        @Test
        @DisplayName("unset context is not explicitly set; explicit tenant is")
        void explicitnessLifecycle() {
            assertThat(TenantContext.isExplicitlySet()).isFalse();
            TenantContext.setTenantId("tenant-a");
            assertThat(TenantContext.isExplicitlySet()).isTrue();
            TenantContext.clear();
            assertThat(TenantContext.isExplicitlySet()).isFalse();
            // Explicit -> null reset transition: null collapses to default
            // and drops explicitness (audit residual, loop 187).
            TenantContext.setTenantId("tenant-a");
            TenantContext.setTenantId(null);
            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isExplicitlySet()).isFalse();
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
