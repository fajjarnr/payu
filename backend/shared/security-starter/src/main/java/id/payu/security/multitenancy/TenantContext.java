package id.payu.security.multitenancy;

import java.util.Optional;

/**
 * Thread-local holder for the current tenant (partner) context.
 * <p>
 * Used by {@link TenantFilter} to propagate tenant identity from HTTP headers
 * to the application layer. All services should use this centralized implementation
 * instead of per-service copies.
 * <p>
 * Default tenant is "default" for backward compatibility with non-partner requests.
 *
 * @see TenantFilter
 * @see TenantAware
 */
public final class TenantContext {

    public static final String DEFAULT_TENANT_ID = "default";

    private static final ThreadLocal<String> CURRENT_TENANT = new ThreadLocal<>();

    private static final ThreadLocal<Boolean> EXPLICIT_TENANT = new ThreadLocal<>();

    private TenantContext() {
    }

    /**
     * Set the current tenant ID. Null or blank values default to "default".
     * Only a non-blank argument counts as explicitly set (see
     * {@link #isExplicitlySet()}); the null/blank fallback keeps the
     * background/no-header path indistinguishable from unset.
     */
    public static void setTenantId(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            CURRENT_TENANT.set(DEFAULT_TENANT_ID);
            EXPLICIT_TENANT.set(Boolean.FALSE);
        } else {
            CURRENT_TENANT.set(tenantId.trim());
            EXPLICIT_TENANT.set(Boolean.TRUE);
        }
    }

    /**
     * Get the current tenant ID. Returns "default" if not set.
     */
    public static String getTenantId() {
        return Optional.ofNullable(CURRENT_TENANT.get()).orElse(DEFAULT_TENANT_ID);
    }

    /**
     * Check if a tenant context is explicitly set (not default).
     * Kept for existing consumers; note an explicitly supplied "default"
     * tenant reports false here — use {@link #isExplicitlySet()} where the
     * unset-vs-explicit-default distinction matters.
     */
    public static boolean isSet() {
        String id = CURRENT_TENANT.get();
        return id != null && !DEFAULT_TENANT_ID.equals(id);
    }

    /**
     * Check whether a non-blank tenant value was supplied via
     * {@link #setTenantId(String)} on this thread — including an explicit
     * "default". False when unset, cleared, or set with null/blank.
     * Used by {@link TenantEntityListener} so @PreUpdate tenant validation
     * still runs under explicit-default while background paths (never set)
     * keep the by-design bypass.
     */
    public static boolean isExplicitlySet() {
        return Boolean.TRUE.equals(EXPLICIT_TENANT.get());
    }

    /**
     * Clear the tenant context (must be called in finally blocks).
     */
    public static void clear() {
        CURRENT_TENANT.remove();
        EXPLICIT_TENANT.remove();
    }
}
