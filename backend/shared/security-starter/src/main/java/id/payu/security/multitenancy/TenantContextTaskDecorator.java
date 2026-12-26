package id.payu.security.multitenancy;

import org.springframework.core.task.TaskDecorator;

/**
 * Propagates the caller's TenantContext into Spring @Async tasks so
 * TenantDataSource binds the right app.tenant_id under FORCE RLS
 * (RLS-DECLARED-QUERY-TX-001).
 */
public final class TenantContextTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        String tenantId = TenantContext.getTenantId();
        boolean explicit = TenantContext.isExplicitlySet();
        return () -> {
            String previousTenant = TenantContext.getTenantId();
            boolean previousExplicit = TenantContext.isExplicitlySet();
            if (explicit) {
                TenantContext.setTenantId(tenantId);
            } else {
                TenantContext.clear();
            }
            try {
                runnable.run();
            } finally {
                if (previousExplicit) {
                    TenantContext.setTenantId(previousTenant);
                } else {
                    TenantContext.clear();
                }
            }
        };
    }
}
