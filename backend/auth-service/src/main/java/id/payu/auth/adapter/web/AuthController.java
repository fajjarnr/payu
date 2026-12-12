package id.payu.auth.adapter.web;

import id.payu.api.common.constant.ErrorCode;
import id.payu.api.common.controller.BaseController;
import id.payu.api.common.controller.RateLimit;
import id.payu.api.common.exception.BusinessException;
import id.payu.api.common.response.ApiResponse;
import id.payu.auth.domain.model.LoginContext;
import id.payu.auth.interfaces.dto.LoginResponse;
import id.payu.auth.interfaces.dto.LogoutRequest;
import id.payu.auth.interfaces.dto.OidcCallbackRequest;
import id.payu.auth.interfaces.dto.RegisterRequest;
import id.payu.auth.interfaces.dto.RefreshTokenRequest;
import id.payu.auth.interfaces.dto.RefreshTokenResponse;
import id.payu.auth.interfaces.dto.SessionValidationResponse;
import id.payu.auth.exception.AuthDomainException;
import id.payu.auth.adapter.security.KeycloakService;
import id.payu.auth.application.service.RefreshTokenService;
import id.payu.auth.application.service.RiskEvaluationService;
import id.payu.auth.application.service.SessionValidationService;
import id.payu.auth.application.metrics.BusinessMetrics;
import id.payu.security.annotation.Audited;
import id.payu.security.annotation.AuditLevel;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import id.payu.security.annotation.AuditOperation;

/**
 * Authentication controller for PayU Digital Banking Platform.
 * Handles user authentication, MFA verification, and risk-based authentication.
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController extends BaseController {

    private final KeycloakService keycloakService;
    private final RiskEvaluationService riskEvaluationService;
    private final RefreshTokenService refreshTokenService;
    private final SessionValidationService sessionValidationService;
    private final BusinessMetrics businessMetrics;

    // Loop 178 (AUTH-CONVERTER-003): trusted service client for saga
    // compensation (account-service client-credentials token).
    @Value("${payu.keycloak.client-id:payu-backend}")
    private String trustedServiceClientId;

    private String maskUsername(String username) {
        if (username == null || username.length() < 4) return "***";
        return username.substring(0, 3) + "****" + (username.contains("@") ? username.substring(username.indexOf("@")) : "");
    }

    /**
     * LOGIN-003: OIDC authorization-code + PKCE callback. The browser was
     * redirected to Keycloak's login page (BFF /api/auth/authorize) and
     * Keycloak redirected back with a code; this endpoint exchanges the code
     * and PKCE verifier for tokens. Credentials never reach this service.
     */
    @PostMapping("/callback")
    @Audited(
            operation = id.payu.security.annotation.AuditOperation.LOGIN,
            entityType = "User",
            maskData = true,
            level = AuditLevel.INFO
    )
    @Operation(
            summary = "OIDC authorization code exchange (PKCE)",
            description = """
                    Exchanges an OIDC authorization code + PKCE verifier for tokens.
                    The user authenticated at Keycloak's own login page; this
                    endpoint never receives credentials.

                    **Errors:** 400 AUTH_BUS_009 invalid/expired code, 429 rate
                    limited, 503 identity provider unavailable.
                    """
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Successful exchange",
                    content = @Content(schema = @Schema(implementation = LoginResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Invalid or expired authorization code",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "429",
                    description = "Too many attempts",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))
            )
    })
    @SecurityRequirements  // No authentication required — the code IS the auth artifact
    @RateLimit(requests = 30, windowSeconds = 60, keyPrefix = "login-callback")
    public ResponseEntity<ApiResponse<?>> callback(
            @Valid @RequestBody OidcCallbackRequest request,
            HttpServletRequest httpRequest
    ) {
        try {
            LoginResponse loginResponse = keycloakService.exchangeAuthorizationCode(
                    request.code(), request.codeVerifier(), request.redirectUri());

            // Risk telemetry (non-critical): derive the username from the ID token.
            // It must never prevent a successful login from returning tokens.
            String username = extractPreferredUsername(loginResponse.accessToken());
            if (username != null) {
                try {
                    riskEvaluationService.recordSuccessfulLogin(
                            username, buildLoginContext(username, httpRequest));
                } catch (Exception riskEx) {
                    log.warn("Failed to record successful login for risk profile (non-critical): {} - {}",
                            riskEx.getClass().getSimpleName(), riskEx.getMessage());
                }
            }

            log.info("OIDC login completed for user: {}", maskUsername(username == null ? "unknown" : username));
            return ResponseEntity.ok(ApiResponse.success(loginResponse));

        } catch (id.payu.api.common.exception.RateLimitExceededException e) {
            // LOGIN-005: rate limited (either limiter) is a deterministic 429
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error(
                            ErrorCode.RATE_LIMIT_EXCEEDED.getCode(),
                            ErrorCode.RATE_LIMIT_EXCEEDED.getMessage()
                    ));
        } catch (io.github.resilience4j.ratelimiter.RequestNotPermitted e) {
            // LOGIN-005: Resilience4j @RateLimiter denial is also a 429
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error(
                            ErrorCode.RATE_LIMIT_EXCEEDED.getCode(),
                            ErrorCode.RATE_LIMIT_EXCEEDED.getMessage()
                    ));
        } catch (IllegalArgumentException e) {
            // LOGIN-003: Keycloak rejected the code (invalid/expired) — deterministic 400
            log.warn("OIDC code exchange rejected: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(
                            ErrorCode.AUTH_BUS_009.getCode(),
                            ErrorCode.AUTH_BUS_009.getMessage()
                    ));
        } catch (org.springframework.web.client.ResourceAccessException e) {
            // LOGIN-005: identity provider unreachable — deterministic 503, fail-closed
            log.error("OIDC code exchange failed - identity provider unavailable: {}",
                    e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error(
                            ErrorCode.SERVICE_UNAVAILABLE.getCode(),
                            ErrorCode.SERVICE_UNAVAILABLE.getMessage()
                    ));
        } catch (Exception e) {
            // Security: Don't log full stack trace to prevent information disclosure
            log.error("OIDC code exchange failed: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(
                            ErrorCode.INTERNAL_ERROR.getCode(),
                            ErrorCode.INTERNAL_ERROR.getMessage()
                    ));
        }
    }

    /**
     * Decodes preferred_username from the access token payload (unverified —
     * telemetry only; the token was just issued by Keycloak over TLS).
     */
    private String extractPreferredUsername(String accessToken) {
        if (accessToken == null) return null;
        try {
            String[] parts = accessToken.split("\\.");
            if (parts.length != 3) return null;
            String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            int idx = payload.indexOf("\"preferred_username\":");
            if (idx < 0) return null;
            int start = payload.indexOf('"', idx + 20) + 1;
            int end = payload.indexOf('"', start);
            if (start <= 0 || end <= start) return null;
            return payload.substring(start, end);
        } catch (Exception e) {
            return null;
        }
    }



    private LoginContext buildLoginContext(String username, HttpServletRequest request) {
        return new LoginContext(
                username,
                getClientIpAddress(request),
                request.getHeader("X-Device-ID"),
                request.getHeader("User-Agent"),
                System.currentTimeMillis()
        );
    }

    private String getClientIpAddress(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("WL-Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        return ip;
    }

    /**
     * Refresh access token with rotation: the old token is invalidated and a new one issued.
     */
    @PostMapping("/refresh")
    @Audited(
            operation = id.payu.security.annotation.AuditOperation.OTHER,
            entityType = "AuthToken",
            maskData = true,
            level = AuditLevel.INFO
    )
    @Operation(
            summary = "Refresh access token",
            description = """
                    Refreshes an expired access token using a valid refresh token.
                    Implements token rotation where the old refresh token is invalidated
                    and a new one is issued.

                    **Security Features:**
                    - Token rotation prevents replay attacks
                    - Old refresh token is invalidated after successful refresh
                    - Refresh tokens are hashed before storage
                    - Automatic detection of token reuse attempts

                    **Token Lifetime:**
                    - Access token: 1 hour
                    - Refresh token: 7 days

                    **Rate Limiting:** 20 requests per minute per IP
                    """
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Token refreshed successfully",
                    content = @Content(schema = @Schema(implementation = RefreshTokenResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Invalid refresh token | Token expired",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "429",
                    description = "Too many refresh attempts",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))
            )
    })
    @SecurityRequirements
    @RateLimit(requests = 20, windowSeconds = 60, keyPrefix = "refresh")
    public ResponseEntity<ApiResponse<RefreshTokenResponse>> refreshToken(
            @Valid @RequestBody RefreshTokenRequest request,
            HttpServletRequest httpRequest
    ) {
        try {
            String dpopProof = httpRequest.getHeader("DPoP");
            LoginResponse keycloakResponse;
            if (dpopProof != null && !dpopProof.isBlank()) {
                keycloakResponse = keycloakService.refreshTokenBlocking(request.refreshToken(), dpopProof);
            } else {
                keycloakResponse = keycloakService.refreshTokenBlocking(request.refreshToken());
            }
            RefreshTokenResponse response = new RefreshTokenResponse(
                    keycloakResponse.accessToken(),
                    keycloakResponse.refreshToken(),
                    keycloakResponse.expiresIn(),
                    7 * 24 * 3600L,
                    keycloakResponse.tokenType()
            );
            businessMetrics.recordTokenRefresh();
            log.info("Successfully refreshed token for client IP: {} DPoP={}", getClientIpAddress(httpRequest), dpopProof != null ? "present" : "none");
            return ResponseEntity.ok(ApiResponse.success(response));

        } catch (org.springframework.security.authentication.BadCredentialsException e) {
            businessMetrics.recordRevokedRefresh();
            log.warn("Refresh token validation failed for IP: {} - {}", getClientIpAddress(httpRequest), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(ErrorCode.AUTH_BUS_006.getCode(), ErrorCode.AUTH_BUS_006.getMessage()));
        } catch (IllegalArgumentException e) {
            businessMetrics.recordRevokedRefresh();
            log.warn("Refresh token rejected for IP: {} - {}", getClientIpAddress(httpRequest), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(ErrorCode.AUTH_BUS_006.getCode(), ErrorCode.AUTH_BUS_006.getMessage()));
        } catch (id.payu.api.common.exception.RateLimitExceededException e) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error(ErrorCode.RATE_LIMIT_EXCEEDED.getCode(), ErrorCode.RATE_LIMIT_EXCEEDED.getMessage()));
        } catch (Exception e) {
            log.error("Token refresh failed for IP: {} - {}", getClientIpAddress(httpRequest), e.getClass().getSimpleName(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(ErrorCode.INTERNAL_ERROR.getCode(), ErrorCode.INTERNAL_ERROR.getMessage()));
        }
    }
    /**
     * ADR-0062 Device Authorization Grant — initiate (RFC 8628).
     * Public endpoint for constrained devices (TV, IoT) — returns device_code + user_code.
     * Supports DPoP binding: client sends DPoP header signed with same key that will be used for polling.
     */
    @PostMapping("/device")
    @SecurityRequirements
    @RateLimit(requests = 10, windowSeconds = 60, keyPrefix = "device-init")
    @Operation(summary = "Initiate device authorization", description = "RFC 8628 device_code + user_code. DPoP-bound if DPoP header present.")
    public ResponseEntity<ApiResponse<?>> initiateDeviceAuthorization(HttpServletRequest httpRequest) {
        try {
            String dpopProof = httpRequest.getHeader("DPoP");
            java.util.Map<String, Object> result = keycloakService.initiateDeviceAuthorization(dpopProof);
            businessMetrics.recordDeviceCodeIssued();
            String deviceId = httpRequest.getHeader("X-Device-ID");
            if (deviceId != null) log.debug("Device auth initiated deviceId={}", deviceId);
            return ResponseEntity.ok(ApiResponse.success(result));
        } catch (IllegalArgumentException e) {
            log.warn("Device authorization rejected: {}", e.getMessage());
            return ResponseEntity.badRequest().body(ApiResponse.error(ErrorCode.AUTH_BUS_009.getCode(), e.getMessage()));
        } catch (Exception e) {
            log.error("Device authorization failed: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(ErrorCode.INTERNAL_ERROR.getCode(), ErrorCode.INTERNAL_ERROR.getMessage()));
        }
    }

    /**
     * ADR-0062 Device Authorization Grant — poll token endpoint with device_code.
     * Client must reuse same DPoP key as initiation.
     */
    @PostMapping("/device/token")
    @SecurityRequirements
    @RateLimit(requests = 20, windowSeconds = 60, keyPrefix = "device-poll")
    @Operation(summary = "Poll device token", description = "RFC 8628 polling. Returns 200 with tokens when approved, 202 when pending.")
    public ResponseEntity<ApiResponse<?>> pollDeviceToken(@RequestBody Map<String, String> payload, HttpServletRequest httpRequest) {
        String deviceCode = payload != null ? payload.get("device_code") : null;
        if (deviceCode == null || deviceCode.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error(ErrorCode.AUTH_BUS_009.getCode(), "device_code is required"));
        }
        try {
            String dpopProof = httpRequest.getHeader("DPoP");
            LoginResponse tokens = keycloakService.pollDeviceToken(deviceCode, dpopProof);
            businessMetrics.recordDeviceTokenPolled();
            businessMetrics.recordLoginSuccess();
            return ResponseEntity.ok(ApiResponse.success(tokens));
        } catch (IllegalStateException ise) {
            String msg = ise.getMessage();
            if ("authorization_pending".equals(msg)) {
                return ResponseEntity.status(HttpStatus.ACCEPTED)
                        .body(ApiResponse.error("AUTH_DEVICE_PENDING", "authorization_pending"));
            }
            if ("slow_down".equals(msg)) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(ApiResponse.error(ErrorCode.RATE_LIMIT_EXCEEDED.getCode(), "slow_down"));
            }
            return ResponseEntity.badRequest().body(ApiResponse.error(ErrorCode.AUTH_BUS_009.getCode(), msg));
        } catch (IllegalArgumentException e) {
            if ("expired_token".equals(e.getMessage())) {
                return ResponseEntity.badRequest().body(ApiResponse.error(ErrorCode.AUTH_BUS_009.getCode(), "expired_token"));
            }
            log.warn("Device token poll rejected: {}", e.getMessage());
            return ResponseEntity.badRequest().body(ApiResponse.error(ErrorCode.AUTH_BUS_009.getCode(), e.getMessage()));
        } catch (Exception e) {
            log.error("Device token poll failed: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(ErrorCode.INTERNAL_ERROR.getCode(), ErrorCode.INTERNAL_ERROR.getMessage()));
        }
    }

    /**
     * Register a new user in Keycloak identity provider.
     * Called by account-service during the onboarding flow to provision IAM credentials.
     */
    @PostMapping("/register")
    @Audited(
            operation = id.payu.security.annotation.AuditOperation.CREATE,
            entityType = "User",
            maskData = true,
            level = AuditLevel.INFO
    )
    @Operation(
            summary = "Register user in IAM",
            description = "Creates a new user in Keycloak with the provided credentials. " +
                    "Called internally by account-service during registration."
    )
    @SecurityRequirements
    @RateLimit(requests = 10, windowSeconds = 60, keyPrefix = "register")
    public ResponseEntity<ApiResponse<?>> register(
            @Valid @RequestBody RegisterRequest request
    ) {
        try {
            String userId = keycloakService.createUser(
                    request.username(),
                    request.email(),
                    request.password(),
                    request.fullName()
            );
            log.info("Registered user in IAM: {}", maskUsername(request.username()));
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.success(Map.of(
                            "message", "User registered in IAM",
                            "user_id", userId
                    )));
        } catch (IllegalArgumentException e) {
            log.warn("Registration rejected for {}: {}", maskUsername(request.username()), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(
                            ErrorCode.AUTH_BUS_001.getCode(),
                            e.getMessage()
                    ));
        } catch (Exception e) {
            log.error("IAM registration failed for {}: {}", maskUsername(request.username()), e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(
                            ErrorCode.INTERNAL_ERROR.getCode(),
                            "Failed to register user in identity provider"
                    ));
        }
    }

    /**
     * ACCOUNT-005: delete a provisioned IAM user (saga compensation from
     * account-service when local persistence fails after provisioning).
     * Internal-only like {@link #register(RegisterRequest)}.
     */
    @DeleteMapping("/users/{userId}")
    @Audited(
            operation = AuditOperation.DELETE,
            entityType = "User",
            level = AuditLevel.INFO
    )
    @Operation(
            summary = "Delete user in IAM",
            description = "Removes a user from Keycloak. Called internally by account-service "
                    + "as saga compensation when registration fails after IAM provisioning."
    )
    @PreAuthorize("isAuthenticated()")
    @RateLimit(requests = 10, windowSeconds = 60, keyPrefix = "delete-user")
    public ResponseEntity<ApiResponse<?>> deleteUser(
            @PathVariable String userId
    ) {
        // Loop 178: authorize BEFORE the try (its generic catch would swallow
        // AccessDeniedException into a 500). Allowed: human ROLE_ADMIN, or
        // the trusted client-credentials service account (azp + exact
        // service-account principal — a user password-grant token through
        // the same client carries azp too but a human preferred_username).
        if (!isAdminOrTrustedServiceAccount()) {
            throw new AccessDeniedException("Access denied: deleteUser requires ROLE_ADMIN or the trusted service account");
        }
        try {
            keycloakService.deleteUser(userId);
            log.info("Deleted user in IAM: {}", userId);
            return ResponseEntity.ok(ApiResponse.success(Map.of(
                    "message", "User deleted from IAM"
            )));
        } catch (IllegalArgumentException e) {
            log.warn("User deletion rejected: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(
                            ErrorCode.AUTH_BUS_001.getCode(),
                            e.getMessage()
                    ));
        } catch (Exception e) {
            log.error("IAM user deletion failed for {}: {}", userId, e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(
                            ErrorCode.INTERNAL_ERROR.getCode(),
                            "Failed to delete user in identity provider"
                    ));
        }
    }

    private boolean isAdminOrTrustedServiceAccount() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        if (authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            return true;
        }
        if (authentication.getPrincipal() instanceof Jwt jwt) {
            return trustedServiceClientId != null
                    && trustedServiceClientId.equals(jwt.getClaimAsString("azp"))
                    && ("service-account-" + trustedServiceClientId)
                            .equals(jwt.getClaimAsString("preferred_username"));
        }
        return false;
    }

    /**
     * Validates the current session without refreshing the token; never exposes sensitive data (NIK, phone, email).
     */
    @GetMapping("/validate")
    @Operation(
            summary = "Validate session",
            description = """
                    Validates the current user session without requiring token refresh.
                    Returns minimal session data including user ID, username, roles, and token expiration.

                    **Use Cases:**
                    - Check if session is valid on app initialization
                    - Verify session before sensitive operations
                    - Get user profile data without full token refresh

                    **Rate Limiting:** 100 requests per minute per user
                    """
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Session validation result",
                    content = @Content(schema = @Schema(implementation = SessionValidationResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "No valid session (not authenticated)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))
            )
    })
    @RateLimit(requests = 100, windowSeconds = 60, keyPrefix = "validate")
    public ResponseEntity<ApiResponse<SessionValidationResponse>> validateSession(
            Authentication authentication
    ) {
        try {
            SessionValidationResponse response = sessionValidationService.validateSession(authentication);

            if (response.valid()) {
                log.debug("Session validated for user: {}", response.userId());
                return ResponseEntity.ok(ApiResponse.success(response));
            } else {
                log.warn("Invalid session validation attempt");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(ApiResponse.error(
                                ErrorCode.UNAUTHORIZED.getCode(),
                                ErrorCode.UNAUTHORIZED.getMessage()
                        ));
            }
        } catch (Exception e) {
            log.error("Session validation failed: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(
                            ErrorCode.INTERNAL_ERROR.getCode(),
                            ErrorCode.INTERNAL_ERROR.getMessage()
                    ));
        }
    }

    /**
     * Logs out by revoking the session at the identity provider (LOGIN-002).
     * Keycloak's end_session endpoint invalidates the refresh token server-side,
     * so a replay of the revoked refresh token is rejected on the next use.
     */
    @PostMapping("/logout")
    @Audited(
            operation = id.payu.security.annotation.AuditOperation.LOGOUT,
            entityType = "AuthToken",
            maskData = true,
            level = AuditLevel.INFO
    )
    @Operation(
            summary = "Logout and revoke session",
            description = """
                    Revokes the session at the identity provider using the refresh token.
                    After revocation, the refresh token cannot be replayed to obtain new tokens.

                    **Rate Limiting:** 20 requests per minute per IP
                    """
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponses(value = {
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Session revoked successfully"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "400",
                    description = "Invalid or missing refresh token",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "503",
                    description = "Identity provider unavailable",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))
            )
    })
    @SecurityRequirements
    @RateLimit(requests = 20, windowSeconds = 60, keyPrefix = "logout")
    public ResponseEntity<ApiResponse<Void>> logout(@Valid @RequestBody LogoutRequest request) {
        try {
            keycloakService.revokeSession(request.refreshToken());
            log.info("Session revoked for client IP via logout");
            return ResponseEntity.ok(ApiResponse.success(null));
        } catch (IllegalArgumentException e) {
            log.warn("Logout rejected: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(
                            ErrorCode.AUTH_BUS_006.getCode(),
                            ErrorCode.AUTH_BUS_006.getMessage()
                    ));
        } catch (org.springframework.web.client.ResourceAccessException e) {
            log.error("Logout failed — identity provider unavailable: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error(
                            ErrorCode.SERVICE_UNAVAILABLE.getCode(),
                            ErrorCode.SERVICE_UNAVAILABLE.getMessage()
                    ));
        } catch (Exception e) {
            log.error("Logout failed: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(
                            ErrorCode.INTERNAL_ERROR.getCode(),
                            ErrorCode.INTERNAL_ERROR.getMessage()
                    ));
        }
    }
}
