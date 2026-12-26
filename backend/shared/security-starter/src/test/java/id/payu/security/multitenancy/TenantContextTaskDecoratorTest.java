package id.payu.security.multitenancy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TenantContextTaskDecoratorTest {

    private final TenantContextTaskDecorator decorator = new TenantContextTaskDecorator();

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void propagatesExplicitTenantAndRestoresWorkerContext() {
        TenantContext.setTenantId("tenant-a");
        Runnable decorated = decorator.decorate(() -> {
            assertThat(TenantContext.getTenantId()).isEqualTo("tenant-a");
            assertThat(TenantContext.isExplicitlySet()).isTrue();
        });

        TenantContext.clear();
        decorated.run();

        assertThat(TenantContext.isExplicitlySet()).isFalse();
        assertThat(TenantContext.getTenantId()).isEqualTo(TenantContext.DEFAULT_TENANT_ID);
    }

    @Test
    void doesNotLeakTenantIntoWorkerWhenCallerHadNoExplicitTenant() {
        TenantContext.clear();
        Runnable decorated = decorator.decorate(() ->
                assertThat(TenantContext.isExplicitlySet()).isFalse());

        TenantContext.setTenantId("tenant-a");
        decorated.run();

        assertThat(TenantContext.getTenantId()).isEqualTo("tenant-a");
    }
}
