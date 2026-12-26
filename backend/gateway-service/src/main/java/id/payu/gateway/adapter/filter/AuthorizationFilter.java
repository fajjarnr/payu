package id.payu.gateway.adapter.filter;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.JWSKeySelector;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jwt.proc.ConfigurableJWTProcessor;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import id.payu.gateway.adapter.cache.HotRodCacheClient;
import io.quarkus.logging.Log;
import io.smallrye.common.annotation.RunOnVirtualThread;
import id.payu.gateway.config.GatewayConfig;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.net.URL;
import java.text.ParseException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Gateway-level authorization filter that validates JWT tokens
 * and forwards user context to downstream services.
 * Implements centralized authentication to reduce burden on individual services.
 */
@Provider
@ApplicationScoped
@RunOnVirtualThread
@jakarta.annotation.Priority(jakarta.ws.rs.Priorities.AUTHENTICATION)
public class AuthorizationFilter implements ContainerRequestFilter {
    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String ACCOUNT_ID_HEADER = "X-Account-Id";
    private static final String ROLES_HEADER = "X-User-Roles";
    private static final String TENANT_ID_HEADER = "X-Tenant-Id";
    private static final String PARTNER_ID_HEADER = "X-Partner-Id";
    private static final String TENANT_CLAIM = "tenant_id";
    private static final String DEFAULT_TENANT_ID = "default";

    // Public endpoints that don't require authentication
    // BUG-AUTH-023: Tightened broad prefix patterns to specific endpoints
    // to prevent unintended access to arbitrary sub-paths
    private static final String[] PUBLIC_ENDPOINTS = {
        "/api/v1/auth/callback",   // LOGIN-003: OIDC code exchange — the code IS the auth artifact
        "/api/v1/auth/register",   // IAM user provisioning during onboarding
        "/api/v1/auth/logout",     // LOGIN-002: OIDC end_session — authenticated by the refresh token itself
        "/api/v1/accounts/register",   // Only registration is public (BUG-BE-006 fix)
        "/api/v1/auth/refresh",
        "/api/v1/otp/send",
        "/api/v1/otp/verify",
        "/api/v1/health",
        "/health",
        "/q/",
        "/api/v1/bi-fast/callback",
        "/api/v1/qris/callback",
        // IDEMPOTENCY-GATEWAY-CALLBACK-001: external callbacks authenticate
        // with HMAC at transaction-service (CallbackSignatureFilter), not JWT.
        "/api/v1/disbursements/callback",
        "/api/v1/payments/va/callback",
        "/api/v1/transactions/interbank/callback",
        "/api/v1/public/contents",      // Only public CMS content endpoint (BUG-AUTH-023)
        "/api/v1/products",             // Public product catalog endpoints
        "/api/v1/accounts/public/health",
        "/api/v1/wallets/public/health",
        "/api/v1/transactions/public/health",
        "/api/v1/billing/public/health",
        "/api/v1/notification/public/health",
        // SNAP-BI authenticates at partner-service with client-key HMAC and its own bearer token.
        // Do not force the platform Keycloak JWT flow onto this external contract.
        "/api/v1/v1/partner",
        "/v1/partner",
        "/v1.0"
    };

    // Exact match public endpoints (must match exactly)
    private static final String[] EXACT_PUBLIC_ENDPOINTS = {
        "/api/v1/accounts/register",
        "/api/v1/auth/callback"
    };

    @Inject
    @ConfigProperty(name = "gateway.authorization.enabled", defaultValue = "true")
    boolean authorizationEnabled;

    @Inject
    @ConfigProperty(name = "gateway.authorization.jwt-secret", defaultValue = "")
    String jwtSecret;

    @Inject
    @ConfigProperty(name = "quarkus.oidc.token.issuer")
    Optional<String> configuredJwtIssuer;

    @Inject
    @ConfigProperty(name = "quarkus.oidc.auth-server-url", defaultValue = "http://localhost:8080/realms/payu")
    String authServerUrl;

    // AUDIT-065: trust-all TLS bypass REMOVED — use Quarkus TLS registry
    // (quarkus.tls.<name>.trust-store.*) for custom truststores instead.

    @Inject
    GatewayConfig gatewayConfig;

    @Inject
    HotRodCacheClient cache;
    private ConfigurableJWTProcessor<SecurityContext> jwtProcessor;
    private JWKSource<SecurityContext> jwkSource;
    // BUG-AUTH-029: Track JWKS URI for periodic refresh
    private final AtomicReference<JWKSet> jwkSetRef = new AtomicReference<>();
    private String jwksUri;
    private ScheduledExecutorService jwksRefreshScheduler;

    @PostConstruct
    void init() {
        initJwtProcessor();
        // BUG-AUTH-029: Schedule periodic JWKS refresh every 5 minutes
        this.jwksRefreshScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "jwks-refresh");
            t.setDaemon(true);
            return t;
        });
        jwksRefreshScheduler.scheduleAtFixedRate(this::refreshJwks, 5, 5, TimeUnit.MINUTES);
    }

    /**
     * Initialize JWT processor with JWKS from Keycloak.
     * This method sets up the JWT validation pipeline including:
     * - Signature verification using RS256
     * - Issuer validation
     * - Audience validation
     * - Expiration validation
     */
    private void initJwtProcessor() {
        try {
            this.jwtProcessor = new DefaultJWTProcessor<>();

            String jwksUri = buildJwksUri();
            Log.infof("Initializing JWT processor with JWKS URI: %s", jwksUri);

            this.jwksUri = jwksUri;
            JWKSet jwkSet = loadJwkSet(new URL(jwksUri));
            this.jwkSetRef.set(jwkSet);
            this.jwkSource = new ImmutableJWKSet<>(jwkSet);

            JWSAlgorithm expectedJWSAlg = JWSAlgorithm.RS256;
            JWSKeySelector<SecurityContext> keySelector =
                new JWSVerificationKeySelector<>(expectedJWSAlg, jwkSource);
            jwtProcessor.setJWSKeySelector(keySelector);

            Set<String> requiredClaims = new HashSet<>(
                Arrays.asList("sub", "exp", "iat")
            );

            JWTClaimsSet.Builder expectedClaimsBuilder = new JWTClaimsSet.Builder()
                .issuer(resolveJwtIssuer());

            String jwtAudience = gatewayConfig.authorization().audience().orElse("");
            if (jwtAudience != null && !jwtAudience.isBlank()) {
                expectedClaimsBuilder.audience(jwtAudience);
            }

            DefaultJWTClaimsVerifier<SecurityContext> claimsVerifier =
                new DefaultJWTClaimsVerifier<>(
                    expectedClaimsBuilder.build(),
                    requiredClaims
                );
            jwtProcessor.setJWTClaimsSetVerifier(claimsVerifier);

            Log.info("JWT processor initialized successfully");
        } catch (IOException | ParseException e) {
            Log.errorf(e, "Failed to initialize JWT processor. JWKS URI may be unavailable. " +
                "JWT validation will reject all tokens until JWKS is available.");
            // Don't throw - allow service to start, but JWT validation will fail
            this.jwtProcessor = null;
        }
    }

    /**
     * BUG-AUTH-029: Periodically refresh JWKS to pick up key rotations.
     * Called by the scheduled executor every 5 minutes.
     */
    private void refreshJwks() {
        if (jwksUri == null) {
            return;
        }
        try {
            JWKSet newJwkSet = loadJwkSet(new URL(jwksUri));
            this.jwkSetRef.set(newJwkSet);
            ImmutableJWKSet<SecurityContext> newSource = new ImmutableJWKSet<>(newJwkSet);
            this.jwkSource = newSource;

            if (this.jwtProcessor != null) {
                JWSAlgorithm expectedJWSAlg = JWSAlgorithm.RS256;
                JWSKeySelector<SecurityContext> keySelector =
                    new JWSVerificationKeySelector<>(expectedJWSAlg, newSource);
                this.jwtProcessor.setJWSKeySelector(keySelector);
            } else {
                initJwtProcessor();
            }
            Log.debug("JWKS refreshed successfully");
        } catch (Exception e) {
            Log.warnf(e, "JWKS refresh failed, continuing with current keys: %s", e.getMessage());
        }
    }

    /**
     * Build JWKS URI from auth-server-url.
     * Converts: http://localhost:8080/realms/payu
     * To:       http://localhost:8080/realms/payu/protocol/openid-connect/certs
     */
    private String buildJwksUri() {
        String baseUrl = authServerUrl;
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        return baseUrl + "/protocol/openid-connect/certs";
    }

    /**
     * Load JWKSet from JWKS endpoint URL.
     *
     * AUDIT-065: Trust-all TLS bypass REMOVED (was P0 security vulnerability).
     * For HTTPS JWKS endpoints with custom CA (e.g., internal Keycloak),
     * configure truststore via Quarkus TLS registry:
     *   quarkus.tls.oidc.trust-store.pem.certs=/path/to/keycloak-ca.pem
     * The JVM will use the configured truststore for certificate validation.
     */
    private JWKSet loadJwkSet(URL url) throws IOException, ParseException {
        return JWKSet.load(url);
    }

    private String resolveJwtIssuer() {
        return configuredJwtIssuer
            .filter(issuer -> !issuer.isBlank())
            .orElse(authServerUrl);
    }

    @Override
    public void filter(ContainerRequestContext requestContext) {
        if (!authorizationEnabled) {
            Log.debug("Authorization filter is disabled");
            return;
        }

        String path = requestContext.getUriInfo().getPath();
        
        if (isPublicEndpoint(path)) {
            Log.debugf("Skipping authorization for public endpoint: %s", path);
            // SEC-005: strip client-supplied tenant headers on public paths too —
            // downstream TenantFilters must never see an attacker-chosen tenant.
            requestContext.getHeaders().remove(TENANT_ID_HEADER);
            requestContext.getHeaders().remove(PARTNER_ID_HEADER);
            requestContext.getHeaders().putSingle(TENANT_ID_HEADER, DEFAULT_TENANT_ID);
            return;
        }

        String authHeader = requestContext.getHeaderString(AUTHORIZATION_HEADER);
        Log.debugf("GW Auth Filter: path=%s, hasAuth=%s", path, authHeader != null);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            Log.warnf("Missing or invalid Authorization header for path: %s", path);
            abortWithUnauthorized(requestContext, "MISSING_TOKEN", "Valid JWT token required");
            return;
        }

        String token = authHeader.substring(BEARER_PREFIX.length());

        try {
            UserContext userContext = validateToken(token);

            if (userContext == null) {
                Log.warnf("Invalid token for path: %s", path);
                abortWithUnauthorized(requestContext, "INVALID_TOKEN", "Token validation failed");
                return;
            }

            // BUG-AUTH-016: Strip any incoming identity headers to prevent spoofing,
            // then set the validated values from the JWT token
            requestContext.getHeaders().putSingle(USER_ID_HEADER, userContext.userId);
            requestContext.getHeaders().putSingle(ACCOUNT_ID_HEADER, userContext.accountId);
            requestContext.getHeaders().putSingle(ROLES_HEADER, String.join(",", userContext.roles));
            // SEC-005: tenant comes from the validated tenant_id claim, never from
            // client headers; X-Partner-Id is dropped entirely on authenticated paths.
            requestContext.getHeaders().remove(PARTNER_ID_HEADER);
            requestContext.getHeaders().putSingle(TENANT_ID_HEADER, userContext.tenantId);

            Log.debugf("Authorization successful for user: %s on path: %s", userContext.userId, path);

        } catch (Exception e) {
            Log.errorf(e, "Authorization error for path: %s", path);
            abortWithUnauthorized(requestContext, "AUTH_ERROR", "Authorization processing error");
        }
    }

    private boolean isPublicEndpoint(String path) {
        if (path == null) return false;
        
        String normalizedPath = path.startsWith("/") ? path : "/" + path;
        if (normalizedPath.length() > 1 && normalizedPath.endsWith("/")) {
            normalizedPath = normalizedPath.substring(0, normalizedPath.length() - 1);
        }

        // AUTH-030: Generic public health endpoints — permit /public/health for ALL services
        if (normalizedPath.endsWith("/public/health")) {
            return true;
        }

        for (String endpoint : EXACT_PUBLIC_ENDPOINTS) {
            if (normalizedPath.equals(endpoint)) {
                return true;
            }
        }

        for (String endpoint : PUBLIC_ENDPOINTS) {
            if (normalizedPath.startsWith(endpoint)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Validate JWT token and extract user context.
     * Uses nimbus-jose-jwt library for proper JWT validation including:
     * - Signature verification using RS256 and JWKS from Keycloak
     * - Expiration validation (exp claim)
     * - Issuer validation (iss claim)
     * - Audience validation (aud claim)
     * - Required claims validation (sub, exp, iat)
     *
     * @param token The JWT token string (without Bearer prefix)
     * @return UserContext if token is valid, null otherwise
     */
    private UserContext validateToken(String token) {
        try {
            if (isTokenBlacklisted(token)) {
                Log.warn("Token is blacklisted");
                return null;
            }

            if (jwtProcessor == null) {
                Log.error("JWT processor not initialized - cannot validate token");
                return null;
            }

            SignedJWT signedJWT;
            try {
                signedJWT = SignedJWT.parse(token);
            } catch (ParseException e) {
                Log.warnf("Invalid JWT format: %s", e.getMessage());
                return null;
            }

            JWTClaimsSet claimsSet;
            try {
                claimsSet = jwtProcessor.process(signedJWT, null);
            } catch (BadJOSEException e) {
                Log.warnf("JWT validation failed (signature/claims): %s", e.getMessage());
                return null;
            } catch (JOSEException e) {
                Log.warnf("JWT processing error: %s", e.getMessage());
                return null;
            }

            String userId = claimsSet.getSubject();
            if (userId == null || userId.isBlank()) {
                Log.warn("JWT missing subject claim");
                return null;
            }

            String accountId = extractAccountId(claimsSet);

            List<String> roles = extractRoles(claimsSet);

            Log.debugf("JWT validation successful for user: %s", userId);

            return UserContext.builder()
                    .userId(userId)
                    .accountId(accountId)
                    .roles(roles)
                    .tenantId(extractTenantId(claimsSet))
                    .build();

        } catch (Exception e) {
            Log.errorf(e, "Token validation error");
            return null;
        }
    }

    private boolean isTokenBlacklisted(String token) {
        try {
            String blacklisted = cache.get("blacklist:token:" + token)
                .await().atMost(Duration.ofSeconds(1));
            return blacklisted != null;
        } catch (Exception e) {
            // Data Grid-backed token revocation is advisory during transient cache failures.
            // Continue with JWT signature/claims validation rather than rejecting valid tokens.
            Log.warnf(e, "Failed to check token blacklist in Data Grid, continuing with JWT validation");
            return false;
        }
    }

    /**
     * Extract tenant ID from the validated JWT tenant_id claim.
     * Falls back to the default tenant when the claim is absent — never to a
     * client-supplied header (SEC-005).
     */
    private String extractTenantId(JWTClaimsSet claimsSet) {
        Object tenantClaim = claimsSet.getClaim(TENANT_CLAIM);
        if (tenantClaim != null && !tenantClaim.toString().isBlank()) {
            return tenantClaim.toString();
        }
        return DEFAULT_TENANT_ID;
    }

    /**
     * Extract account ID from JWT claims.
     * Looks for custom claim 'account_id' or uses subject as fallback.
     */
    private String extractAccountId(JWTClaimsSet claimsSet) {
        Object accountIdClaim = claimsSet.getClaim("account_id");
        if (accountIdClaim != null) {
            return accountIdClaim.toString();
        }
        // Fallback: KC UUID IS the account ID for wallet/transaction operations
        // (wallets are keyed by KC externalId via WalletEventConsumer)
        return claimsSet.getSubject();
    }

    /**
     * Extract roles from JWT claims.
     * Supports Keycloak realm_access format and custom roles claim.
     */
    @SuppressWarnings("unchecked")
    private List<String> extractRoles(JWTClaimsSet claimsSet) {
        List<String> roles = new ArrayList<>();

        try {
            Object realmAccess = claimsSet.getClaim("realm_access");
            if (realmAccess instanceof Map) {
                Map<String, Object> realmAccessMap = (Map<String, Object>) realmAccess;
                Object realmRoles = realmAccessMap.get("roles");
                if (realmRoles instanceof List) {
                    for (Object role : (List<?>) realmRoles) {
                        if (role != null) {
                            roles.add(role.toString());
                        }
                    }
                }
            }

            Object resourceAccess = claimsSet.getClaim("resource_access");
            if (resourceAccess instanceof Map) {
                Map<String, Object> resourceAccessMap = (Map<String, Object>) resourceAccess;
                for (Map.Entry<String, Object> entry : resourceAccessMap.entrySet()) {
                    if (entry.getValue() instanceof Map) {
                        Map<String, Object> clientAccess = (Map<String, Object>) entry.getValue();
                        Object clientRoles = clientAccess.get("roles");
                        if (clientRoles instanceof List) {
                            for (Object role : (List<?>) clientRoles) {
                                if (role != null) {
                                    roles.add(entry.getKey() + "_" + role.toString());
                                }
                            }
                        }
                    }
                }
            }

            if (roles.isEmpty()) {
                Object rolesClaim = claimsSet.getClaim("roles");
                if (rolesClaim instanceof List) {
                    for (Object role : (List<?>) rolesClaim) {
                        if (role != null) {
                            roles.add(role.toString());
                        }
                    }
                }
            }

        } catch (Exception e) {
            Log.warnf(e, "Error extracting roles from JWT: %s", e.getMessage());
        }

        if (roles.isEmpty()) {
            roles.add("ROLE_USER");
        }

        return roles;
    }

    private void abortWithUnauthorized(ContainerRequestContext requestContext, String errorCode, String message) {
        requestContext.abortWith(
            Response.status(Response.Status.UNAUTHORIZED)
                .header("Content-Type", "application/json")
                .entity(Map.of(
                    "error", errorCode,
                    "message", message,
                    "timestamp", java.time.Instant.now().toString()
                ))
                .build()
        );
    }

    /**
     * User context extracted from JWT token.
     */
    private static class UserContext {
        private final String userId;
        private final String accountId;
        private final String tenantId;
        private final java.util.List<String> roles;

        private UserContext(Builder builder) {
            this.userId = builder.userId;
            this.accountId = builder.accountId;
            this.tenantId = builder.tenantId;
            this.roles = builder.roles;
        }

        public String getUserId() {
            return userId;
        }

        public String getAccountId() {
            return accountId;
        }

        public java.util.List<String> getRoles() {
            return roles;
        }

        static Builder builder() {
            return new Builder();
        }

        static class Builder {
            private String userId;
            private String accountId;
            private String tenantId;
            private java.util.List<String> roles = java.util.Collections.emptyList();
            Builder userId(String userId) {
                this.userId = userId;
                return this;
            }

            Builder accountId(String accountId) {
                this.accountId = accountId;
                return this;
            }

            Builder tenantId(String tenantId) {
                this.tenantId = tenantId;
                return this;
            }

            Builder roles(java.util.List<String> roles) {
                this.roles = roles;
                return this;
            }

            UserContext build() {
                return new UserContext(this);
            }
        }
    }
}
