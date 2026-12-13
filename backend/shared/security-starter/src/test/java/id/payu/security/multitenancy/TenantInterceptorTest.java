package id.payu.security.multitenancy;

import jakarta.persistence.EntityManager;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TenantInterceptor} (loop 72). Direct instantiation
 * with a mocked EM -> Session -> Filter chain injected via the
 * {@code @PersistenceContext} field (registration/laziness already pinned
 * by TenantConfigurationTest). Hermetic TenantContext clears both ways.
 *
 * <p>Note: the {@code else clear()} branch in executeInTenant's finally is
 * unreachable under the current TenantContext contract (getTenantId never
 * returns null) — the no-previous case pins observable restore-to-default
 * semantics only, without claiming clear() ran.
 */
@DisplayName("TenantInterceptor")
class TenantInterceptorTest {

    private TenantInterceptor interceptor;
    private Session session;
    private org.hibernate.Filter filter;

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        EntityManager entityManager = mock(EntityManager.class);
        session = mock(Session.class);
        filter = mock(org.hibernate.Filter.class);
        when(entityManager.unwrap(Session.class)).thenReturn(session);
        when(session.enableFilter("tenantFilter")).thenReturn(filter);
        interceptor = new TenantInterceptor();
        ReflectionTestUtils.setField(interceptor, "entityManager", entityManager);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Nested
    @DisplayName("enableTenantFilter")
    class EnableTests {

        @Test
        @DisplayName("enables tenantFilter with current tenant id parameter")
        void enablesWithCurrentTenant() {
            TenantContext.setTenantId("tenant-a");

            interceptor.enableTenantFilter();

            verify(session).enableFilter("tenantFilter");
            verify(filter).setParameter("tenantId", "tenant-a");
        }

        @Test
        @DisplayName("enables tenantFilter with default when context unset")
        void enablesWithDefaultWhenUnset() {
            interceptor.enableTenantFilter();

            verify(filter).setParameter("tenantId", TenantContext.DEFAULT_TENANT_ID);
        }
    }

    @Nested
    @DisplayName("executeInTenant")
    class ExecuteInTenantTests {

        @Test
        @DisplayName("runs under given tenant and restores previous afterwards")
        void runsAndRestoresPrevious() {
            TenantContext.setTenantId("tenant-a");

            interceptor.executeInTenant("tenant-b", () -> {
                assertThat(TenantContext.getTenantId()).isEqualTo("tenant-b");
                assertThat(TenantContext.isSet()).isTrue();
            });

            verify(filter).setParameter("tenantId", "tenant-b");
            assertThat(TenantContext.getTenantId()).isEqualTo("tenant-a");
        }

        @Test
        @DisplayName("task exception propagates same instance and previous tenant restored")
        void exceptionPropagatesAndRestores() {
            TenantContext.setTenantId("tenant-a");
            RuntimeException boom = new RuntimeException("task boom");

            assertThatThrownBy(() -> interceptor.executeInTenant("tenant-b", () -> {
                throw boom;
            })).isSameAs(boom);

            assertThat(TenantContext.getTenantId()).isEqualTo("tenant-a");
        }

        @Test
        @DisplayName("no previous tenant restores to default (unset-equivalent) afterwards")
        void noPreviousRestoresToDefault() {
            interceptor.executeInTenant("tenant-b", () ->
                    assertThat(TenantContext.getTenantId()).isEqualTo("tenant-b"));

            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isSet()).isFalse();
            // Restore must not manufacture an explicit-default context the
            // caller never had (loop 187 audit residual).
            assertThat(TenantContext.isExplicitlySet()).isFalse();
        }

        @Test
        @DisplayName("explicit default previous tenant stays explicit after restore")
        void explicitDefaultRestoredAsExplicit() {
            TenantContext.setTenantId(TenantContext.DEFAULT_TENANT_ID);

            interceptor.executeInTenant("tenant-b", () -> { });

            assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
            assertThat(TenantContext.isExplicitlySet()).isTrue();
        }

        @Test
        @DisplayName("null tenant argument runs under default tenant")
        void nullTenantRunsUnderDefault() {
            interceptor.executeInTenant(null, () -> {
                assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
                assertThat(TenantContext.isSet()).isFalse();
            });

            verify(filter).setParameter(eq("tenantId"), eq(TenantContext.DEFAULT_TENANT_ID));
        }
    }
}
