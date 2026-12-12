package id.payu.gateway.adapter.filter;

import id.payu.gateway.config.GatewayConfig;
import io.vertx.core.net.SocketAddress;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Plain-unit characterization of {@link IpWhitelistFilter} (loop 89),
 * mirroring the loop-88 harness (manual mocks, direct field assign,
 * abortWith capture, JUnit assertions — no AssertJ in this module).
 * Paths are stubbed in leading-slash form (the form prod config and
 * precedent tests assume); no claim is made about the Quarkus runtime
 * UriInfo.getPath() form.
 *
 * <p>Pinned quirk (ticketed IPWHITELIST-MALFORMED-IP-001): a short
 * client IP whose octets prefix-match a /16 or /24 rule throws
 * ArrayIndexOutOfBoundsException out of the filter instead of 403.
 */
class IpWhitelistFilterUnitTest {

    private GatewayConfig.IpWhitelistConfig ipConfig;
    private IpWhitelistFilter filter;
    private Map<String, String> headers;
    private AtomicReference<Response> aborted;

    @BeforeEach
    void setUp() {
        GatewayConfig config = mock(GatewayConfig.class);
        ipConfig = mock(GatewayConfig.IpWhitelistConfig.class);
        when(config.ipWhitelist()).thenReturn(ipConfig);
        when(ipConfig.enabled()).thenReturn(true);
        when(ipConfig.mode()).thenReturn("allow");
        when(ipConfig.bypassHeaders()).thenReturn(List.of("X-Bypass"));
        stubPaths(List.of(rule("/api/v1/admin/*",
                List.of("10.0.0.0/8", "192.168.1.10"))));
        filter = new IpWhitelistFilter();
        filter.config = config;
        headers = new HashMap<>();
    }

    // Rules are built (and stubbed) before this runs — never stub inside a thenReturn argument.
    private void stubPaths(List<GatewayConfig.IpWhitelistConfig.IpWhitelistPathConfig> rules) {
        when(ipConfig.paths()).thenReturn(rules);
    }

    private GatewayConfig.IpWhitelistConfig.IpWhitelistPathConfig rule(String pattern, List<String> ips) {
        var pathConfig = mock(GatewayConfig.IpWhitelistConfig.IpWhitelistPathConfig.class);
        when(pathConfig.pattern()).thenReturn(pattern);
        when(pathConfig.ips()).thenReturn(ips);
        return pathConfig;
    }

    private ContainerRequestContext request(String path) {
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        UriInfo uriInfo = mock(UriInfo.class);
        when(request.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getPath()).thenReturn(path);
        when(request.getHeaderString(any(String.class)))
                .thenAnswer(inv -> headers.get(inv.getArgument(0)));
        aborted = new AtomicReference<>();
        doAnswer(inv -> {
            aborted.set(inv.getArgument(0));
            return null;
        }).when(request).abortWith(any(Response.class));
        return request;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> abortEntity() {
        assertNotNull(aborted.get());
        return (Map<String, Object>) aborted.get().getEntity();
    }

    private void assertDenied403() {
        assertNotNull(aborted.get());
        assertEquals(403, aborted.get().getStatus());
        assertEquals("IP_NOT_ALLOWED", abortEntity().get("error"));
    }

    private void socketPeer(String ip) {
        RoutingContext routingContext = mock(RoutingContext.class);
        HttpServerRequest httpRequest = mock(HttpServerRequest.class);
        SocketAddress address = mock(SocketAddress.class);
        when(routingContext.request()).thenReturn(httpRequest);
        when(httpRequest.remoteAddress()).thenReturn(address);
        when(address.hostAddress()).thenReturn(ip);
        filter.routingContext = routingContext;
    }

    @Test
    void disabledPassesEvenWithDenyingRule() {
        when(ipConfig.enabled()).thenReturn(false);

        filter.filter(request("/api/v1/admin/users"));

        assertNull(aborted.get());
    }

    @Test
    void qAndHealthPathsExemptEvenWithMatchingDenyRule() {
        stubPaths(List.of(
                rule("/q/*", List.of("10.9.9.9")),
                rule("/health", List.of("10.9.9.9"))));
        headers.put("X-Forwarded-For", "1.2.3.4");

        filter.filter(request("/q/health"));
        assertNull(aborted.get());

        filter.filter(request("/health"));
        assertNull(aborted.get());
    }

    @Test
    void bypassHeaderTrueCaseInsensitivePassesPaddedDoesNot() {
        headers.put("X-Bypass", "true");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());

        headers.put("X-Bypass", "TRUE");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());

        headers.put("X-Bypass", " true ");
        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();
    }

    @Test
    void noMatchingRuleAndNullPathsPass() {
        filter.filter(request("/api/v1/public/info"));
        assertNull(aborted.get());

        when(ipConfig.paths()).thenReturn(null);
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());
    }

    @Test
    void allowModeExactAndCidr8() {
        headers.put("X-Forwarded-For", "192.168.1.10");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());

        headers.put("X-Forwarded-For", "10.5.5.5");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());

        headers.put("X-Forwarded-For", "11.0.0.1");
        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();
    }

    @Test
    void unsupportedPrefixLengthDeniedEvenInRange() {
        // /12-shaped rule as in prod config: matchesCidr only supports 8/16/24.
        stubPaths(List.of(
                rule("/api/v1/admin/*", List.of("172.16.0.0/12"))));

        headers.put("X-Forwarded-For", "172.20.0.1");
        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();
    }

    @Test
    void cidr16And24OctetPrefixes() {
        stubPaths(List.of(
                rule("/api/v1/admin/*", List.of("172.16.0.0/16", "203.0.113.0/24"))));

        headers.put("X-Forwarded-For", "172.16.9.9");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());

        headers.put("X-Forwarded-For", "203.0.113.77");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());

        headers.put("X-Forwarded-For", "203.0.114.77");
        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();
    }

    @Test
    void denyModeInvertsListSemantics() {
        when(ipConfig.mode()).thenReturn("deny");
        stubPaths(List.of(
                rule("/api/v1/admin/*", List.of("203.0.113.0/24"))));

        headers.put("X-Forwarded-For", "203.0.113.5");
        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();

        headers.put("X-Forwarded-For", "8.8.8.8");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());
    }

    @Test
    void forwardedForUsesRightmostValueOnly() {
        // Spoofed leftmost allowed IP ignored; rightmost decides.
        headers.put("X-Forwarded-For", "10.0.0.1, 1.2.3.4");
        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();

        headers.put("X-Forwarded-For", "1.2.3.4, 10.9.9.9");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());
    }

    @Test
    void blankForwardedFallsToRealIpThenSocketThenUnknown() {
        headers.put("X-Forwarded-For", "  ");
        headers.put("X-Real-IP", "10.7.7.7");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());

        headers.remove("X-Real-IP");
        socketPeer("10.8.8.8");
        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());

        filter.routingContext = null;
        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();
    }

    @Test
    void shortIpDeniedWithoutCrashInAllowMode() {
        // IPWHITELIST-MALFORMED-IP-001 fixed: malformed client IP simply does
        // not match the CIDR (no ArrayIndexOutOfBoundsException -> no 500).
        stubPaths(List.of(
                rule("/api/v1/admin/*", List.of("10.0.0.0/24"))));
        headers.put("X-Forwarded-For", "10.0");

        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();
    }

    @Test
    void singleOctetIpDeniedInAllowModeEvenForCidr8() {
        // Length guard precedes every prefix branch: "10" is not an IPv4
        // address, so it cannot match 10.0.0.0/8 despite octet[0] equality.
        stubPaths(List.of(
                rule("/api/v1/admin/*", List.of("10.0.0.0/8"))));
        headers.put("X-Forwarded-For", "10");

        filter.filter(request("/api/v1/admin/users"));
        assertDenied403();
    }

    @Test
    void shortIpPassesInDenyModeAsNotBlocklisted() {
        // Deny-mode semantics (pinned choice): non-matching malformed IP is
        // "not blocklisted" -> pass-through, never a crash. Same guard also
        // covers IPv6 socket peers (split length 1) without throwing.
        when(ipConfig.mode()).thenReturn("deny");
        stubPaths(List.of(
                rule("/api/v1/admin/*", List.of("10.0.0.0/24"))));
        headers.put("X-Forwarded-For", "10.0");

        filter.filter(request("/api/v1/admin/users"));
        assertNull(aborted.get());
    }

    @Test
    void slashLessPathMatchesNoLeadingSlashRule() {
        filter.filter(request("api/v1/admin/users"));

        assertNull(aborted.get());
    }

    @Test
    void unescapedDotInPatternMatchesAnyCharQuirk() {
        stubPaths(List.of(
                rule("/api.v1/*", List.of("10.9.9.9"))));
        headers.put("X-Forwarded-For", "1.2.3.4");

        filter.filter(request("/apiXv1/anything"));

        assertDenied403();
    }
}
