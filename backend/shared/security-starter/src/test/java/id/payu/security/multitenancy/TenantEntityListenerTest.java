package id.payu.security.multitenancy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link TenantEntityListener} (loop 70). Direct invocation
 * of the JPA callbacks (annotations inert off-JPA). Fixture trap noted:
 * {@code @TenantAware} is NOT {@code @Inherited}, so the superclass-field
 * case annotates the SUBCLASS and declares the field on the plain base.
 * Hermetic TenantContext handling in both directions (see class notes in
 * TenantContextTest).
 */
@DisplayName("TenantEntityListener")
class TenantEntityListenerTest {

    static class BaseEntity {
        private String tenantId;

        public String getTenantId() {
            return tenantId;
        }

        public void setTenantId(String tenantId) {
            this.tenantId = tenantId;
        }
    }

    @TenantAware
    static class TenantEntity extends BaseEntity {
    }

    static class PlainEntity {
        private String tenantId;

        public String getTenantId() {
            return tenantId;
        }

        public void setTenantId(String tenantId) {
            this.tenantId = tenantId;
        }
    }

    @TenantAware
    static class NoFieldEntity {
        private String other;
    }

    private final TenantEntityListener listener = new TenantEntityListener();

    @BeforeEach
    void setUp() {
        TenantContext.clear();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Nested
    @DisplayName("@PrePersist setTenantOnCreate")
    class PrePersistTests {

        @Test
        @DisplayName("sets tenant from context when field null (superclass field found)")
        void setsWhenNull() {
            TenantContext.setTenantId("tenant-a");
            TenantEntity entity = new TenantEntity();

            listener.setTenantOnCreate(entity);

            assertThat(entity.getTenantId()).isEqualTo("tenant-a");
        }

        @Test
        @DisplayName("writes default tenant when context unset")
        void writesDefaultWhenUnset() {
            TenantEntity entity = new TenantEntity();

            listener.setTenantOnCreate(entity);

            assertThat(entity.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
        }

        @Test
        @DisplayName("preserves pre-set non-blank tenant")
        void preservesExisting() {
            TenantContext.setTenantId("tenant-a");
            TenantEntity entity = new TenantEntity();
            entity.setTenantId("tenant-b");

            listener.setTenantOnCreate(entity);

            assertThat(entity.getTenantId()).isEqualTo("tenant-b");
        }

        @Test
        @DisplayName("overwrites blank tenant")
        void overwritesBlank() {
            TenantContext.setTenantId("tenant-a");
            TenantEntity entity = new TenantEntity();
            entity.setTenantId("   ");

            listener.setTenantOnCreate(entity);

            assertThat(entity.getTenantId()).isEqualTo("tenant-a");
        }

        @Test
        @DisplayName("ignores entities without @TenantAware")
        void ignoresNonAnnotated() {
            TenantContext.setTenantId("tenant-a");
            PlainEntity entity = new PlainEntity();

            listener.setTenantOnCreate(entity);

            assertThat(entity.getTenantId()).isNull();
        }

        @Test
        @DisplayName("ignores annotated entities without tenantId field")
        void ignoresMissingField() {
            TenantContext.setTenantId("tenant-a");
            assertThatCode(() -> listener.setTenantOnCreate(new NoFieldEntity()))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("@PreUpdate validateTenantOnUpdate")
    class PreUpdateTests {

        @Test
        @DisplayName("mismatched tenant under set context throws SecurityException")
        void mismatchThrows() {
            TenantContext.setTenantId("tenant-a");
            TenantEntity entity = new TenantEntity();
            entity.setTenantId("tenant-b");

            assertThatThrownBy(() -> listener.validateTenantOnUpdate(entity))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Tenant mismatch: entity belongs to 'tenant-b' but current tenant is 'tenant-a'");
        }

        @Test
        @DisplayName("matching tenant passes")
        void matchingPasses() {
            TenantContext.setTenantId("tenant-a");
            TenantEntity entity = new TenantEntity();
            entity.setTenantId("tenant-a");

            assertThatCode(() -> listener.validateTenantOnUpdate(entity)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("null entity tenant passes under set context")
        void nullEntityTenantPasses() {
            TenantContext.setTenantId("tenant-a");
            TenantEntity entity = new TenantEntity();

            assertThatCode(() -> listener.validateTenantOnUpdate(entity)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("blank entity tenant is a mismatch (asymmetry vs PrePersist, pinned)")
        void blankEntityTenantThrows() {
            TenantContext.setTenantId("tenant-a");
            TenantEntity entity = new TenantEntity();
            entity.setTenantId("   ");

            assertThatThrownBy(() -> listener.validateTenantOnUpdate(entity))
                    .isInstanceOf(SecurityException.class);
        }

        @Test
        @DisplayName("unset context skips validation even on mismatch (background bypass, TENANT-DEFAULT-PREUPDATE-001)")
        void unsetContextSkipsValidation() {
            TenantContext.clear();
            TenantEntity entity = new TenantEntity();
            entity.setTenantId("tenant-b");

            assertThatCode(() -> listener.validateTenantOnUpdate(entity)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("explicit default context validates: mismatch throws, matching default passes (TENANT-DEFAULT-PREUPDATE-001)")
        void explicitDefaultValidates() {
            TenantContext.setTenantId(TenantContext.DEFAULT_TENANT_ID);

            TenantEntity mismatched = new TenantEntity();
            mismatched.setTenantId("tenant-b");
            assertThatThrownBy(() -> listener.validateTenantOnUpdate(mismatched))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Tenant mismatch: entity belongs to 'tenant-b' but current tenant is 'default'");

            TenantEntity matching = new TenantEntity();
            matching.setTenantId(TenantContext.DEFAULT_TENANT_ID);
            assertThatCode(() -> listener.validateTenantOnUpdate(matching)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("ignores entities without @TenantAware")
        void ignoresNonAnnotated() {
            TenantContext.setTenantId("tenant-a");
            PlainEntity entity = new PlainEntity();
            entity.setTenantId("tenant-b");

            assertThatCode(() -> listener.validateTenantOnUpdate(entity)).doesNotThrowAnyException();
        }
    }
}
