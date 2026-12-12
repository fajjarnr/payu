package id.payu.gateway.adapter.filter;

import id.payu.gateway.config.GatewayConfig;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import jakarta.ws.rs.core.Context;
import java.util.List;
import java.util.Map;

/**
 * Filter to enforce IP whitelisting for sensitive endpoints.
 * Validates that requests come from allowed IP addresses.
 */
@Provider
@ApplicationScoped
public class IpWhitelistFilter implements ContainerRequestFilter {

    @Inject
    GatewayConfig config;

    /** Socket peer; used when no trusted proxy header is present. */
    @Context
    io.vertx.ext.web.RoutingContext routingContext;

    @Override
    public void filter(ContainerRequestContext requestContext) {
        if (!config.ipWhitelist().enabled()) {
            return;
        }

        String path = requestContext.getUriInfo().getPath();

        if (path.startsWith("/q/") || path.equals("/health")) {
            return;
        }

        for (String bypassHeader : config.ipWhitelist().bypassHeaders()) {
            String headerValue = requestContext.getHeaderString(bypassHeader);
            if (headerValue != null && headerValue.equalsIgnoreCase("true")) {
                Log.debugf("IP whitelist bypassed via header: %s", bypassHeader);
                return;
            }
        }

        WhitelistRule rule = getWhitelistRule(path);
        if (rule == null) {
            return; // No rule for this path
        }

        String clientIp = getClientIp(requestContext);

        if (!rule.isAllowed(clientIp)) {
            Log.warnf("IP blocked by whitelist: %s for path %s", clientIp, path);
            requestContext.abortWith(
                Response.status(Response.Status.FORBIDDEN)
                    .entity(Map.of(
                        "error", "IP_NOT_ALLOWED",
                        "message", "Your IP address is not authorized to access this endpoint"
                    ))
                    .build()
            );
        } else {
            Log.debugf("IP allowed by whitelist: %s for path %s", clientIp, path);
        }
    }

    private WhitelistRule getWhitelistRule(String path) {
        if (config.ipWhitelist().paths() == null) {
            return null;
        }

        for (GatewayConfig.IpWhitelistConfig.IpWhitelistPathConfig pathConfig : config.ipWhitelist().paths()) {
            String pattern = pathConfig.pattern();
            String regex = pattern.replace("*", ".*");
            if (path.matches(regex)) {
                return new WhitelistRule(pathConfig.ips(), config.ipWhitelist().mode());
            }
        }

        return null;
    }

    /**
     * BUG-AUTH-017/024: Extract client IP safely.
     * Only trust the rightmost (proxy-appended) value from X-Forwarded-For
     * to prevent client-side spoofing of the header.
     */
    private String getClientIp(ContainerRequestContext requestContext) {
        // Check X-Forwarded-For header — use the LAST (rightmost) value
        // which is the one appended by the trusted reverse proxy closest to us
        String forwarded = requestContext.getHeaderString("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] ips = forwarded.split(",");
            return ips[ips.length - 1].trim();
        }

        String realIp = requestContext.getHeaderString("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }

        // No proxy header (e.g. an in-cluster caller like the web-app BFF): fall
        // back to the socket peer. Returning a sentinel here made every such
        // request fail the allowlist even when the peer is on a private range.
        if (routingContext != null && routingContext.request() != null
                && routingContext.request().remoteAddress() != null) {
            return routingContext.request().remoteAddress().hostAddress();
        }

        return "unknown";
    }

    /**
     * Helper class to check IP against whitelist rules.
     */
    private static class WhitelistRule {
        private final List<String> allowedIps;
        private final String mode;

        public WhitelistRule(List<String> allowedIps, String mode) {
            this.allowedIps = allowedIps;
            this.mode = mode;
        }

        public boolean isAllowed(String ip) {
            if ("allow".equalsIgnoreCase(mode)) {
                return isIpInList(ip);
            }
            else {
                return !isIpInList(ip);
            }
        }

        private boolean isIpInList(String ip) {
            for (String allowedIp : allowedIps) {
                if (ipMatches(ip, allowedIp)) {
                    return true;
                }
            }
            return false;
        }

        private boolean ipMatches(String ip, String pattern) {
            if (ip.equals(pattern)) {
                return true;
            }

            if (pattern.contains("/")) {
                return matchesCidr(ip, pattern);
            }

            return false;
        }

        private boolean matchesCidr(String ip, String cidr) {
            // IPWHITELIST-MALFORMED-IP-001: guard BEFORE any octet indexing or
            // prefix branching. Malformed client IPs (short XFF values, IPv6
            // socket peers) and malformed rule suffixes simply do not match
            // instead of throwing ArrayIndexOutOfBounds/NumberFormat (500).
            // Numeric-octet validation stays out of scope (crash-fix only):
            // "10.a.b.c" still matches 10.0.0.0/8 by first-octet equality.
            String[] parts = cidr.split("/");
            if (parts.length < 2) {
                return false;
            }
            final int prefixLength;
            try {
                prefixLength = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                return false;
            }
            String networkIp = parts[0];

            String[] ipOctets = ip.split("\\.");
            String[] networkOctets = networkIp.split("\\.");
            if (ipOctets.length != 4 || networkOctets.length != 4) {
                return false;
            }

            if (prefixLength == 8) {
                return ipOctets[0].equals(networkOctets[0]);
            } else if (prefixLength == 16) {
                return ipOctets[0].equals(networkOctets[0]) &&
                       ipOctets[1].equals(networkOctets[1]);
            } else if (prefixLength == 24) {
                return ipOctets[0].equals(networkOctets[0]) &&
                       ipOctets[1].equals(networkOctets[1]) &&
                       ipOctets[2].equals(networkOctets[2]);
            }

            // For other prefix lengths, return false (should implement proper CIDR)
            return false;
        }
    }
}
