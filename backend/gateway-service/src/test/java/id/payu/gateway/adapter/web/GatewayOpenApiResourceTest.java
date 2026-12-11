package id.payu.gateway.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import id.payu.gateway.application.service.RouteRegistry;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Characterization of GatewayOpenApiResource (/q/openapi/services aggregation).
 *
 * <p>Order claim is narrowed (gate loop 98): the resource preserves its INPUT
 * map's iteration order into its own LinkedHashMap; production registry order
 * is ConcurrentHashMap hash order and is NOT pinned. Dedup is pinned by size
 * only (the switch is a pure function of serviceName, so putIfAbsent vs put
 * is indistinguishable by value). Null serviceName NPE at the switch is
 * misconfiguration surface — excluded, noted here.
 */
class GatewayOpenApiResourceTest {

    private GatewayOpenApiResource resource;
    private RouteRegistry routeRegistry;

    @BeforeEach
    void setUp() {
        resource = new GatewayOpenApiResource();
        routeRegistry = Mockito.mock(RouteRegistry.class);
        resource.routeRegistry = routeRegistry;
    }

    private RouteRegistry.RouteDefinition def(String serviceName) {
        return new RouteRegistry.RouteDefinition("/v1/x", serviceName, "/api", List.of("GET"), true);
    }

    private void stubRoutes(Map<String, RouteRegistry.RouteDefinition> routes, int count) {
        Mockito.when(routeRegistry.getAllRoutes()).thenReturn(routes);
        Mockito.when(routeRegistry.getRouteCount()).thenReturn(count);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> backendServices(Map<String, Object> result) {
        return (Map<String, String>) result.get("backend_services");
    }

    @Test
    void emptyRegistryYieldsOnlyFixedEntriesWithStubbedCount() {
        stubRoutes(Map.of(), 7);

        Map<String, Object> result = resource.listServiceOpenApiEndpoints();

        assertEquals(List.of("gateway_openapi", "gateway_swagger_ui", "service_count", "backend_services"),
                List.copyOf(result.keySet()));
        assertEquals("/q/openapi", result.get("gateway_openapi"));
        assertEquals("/q/swagger-ui", result.get("gateway_swagger_ui"));
        // service_count is a passthrough of getRouteCount(), NOT derived from the map.
        assertEquals(7, result.get("service_count"));
        assertTrue(backendServices(result).isEmpty());
    }

    @Test
    void allSevenQuarkusServicesMapToQOpenapi() {
        Map<String, RouteRegistry.RouteDefinition> routes = new LinkedHashMap<>();
        for (String name : List.of("billing-service", "notification-service", "partner-service",
                "promotion-service", "support-service", "backoffice-service", "api-portal-service")) {
            routes.put("/" + name, def(name));
        }
        stubRoutes(routes, 7);

        Map<String, String> services = backendServices(resource.listServiceOpenApiEndpoints());

        assertEquals(7, services.size());
        for (String name : List.of("billing-service", "notification-service", "partner-service",
                "promotion-service", "support-service", "backoffice-service", "api-portal-service")) {
            assertEquals("/q/openapi", services.get(name), name);
        }
    }

    @Test
    void unknownServicesDefaultToV3ApiDocs() {
        Map<String, RouteRegistry.RouteDefinition> routes = new LinkedHashMap<>();
        routes.put("/a", def("account-service"));
        routes.put("/t", def("transaction-service"));
        routes.put("/w", def("wallet-service"));
        stubRoutes(routes, 3);

        Map<String, String> services = backendServices(resource.listServiceOpenApiEndpoints());

        assertEquals("/v3/api-docs", services.get("account-service"));
        assertEquals("/v3/api-docs", services.get("transaction-service"));
        assertEquals("/v3/api-docs", services.get("wallet-service"));
    }

    @Test
    void duplicateServiceNameAcrossPrefixesDedupesToOneEntry() {
        Map<String, RouteRegistry.RouteDefinition> routes = new LinkedHashMap<>();
        routes.put("/v1/a", def("partner-service"));
        routes.put("/v1/b", def("partner-service"));
        routes.put("/v1/c", def("partner-service"));
        stubRoutes(routes, 3);

        Map<String, String> services = backendServices(resource.listServiceOpenApiEndpoints());

        assertEquals(1, services.size());
        assertEquals("/q/openapi", services.get("partner-service"));
    }

    @Test
    void preservesInputIterationOrderIntoBackendServices() {
        Map<String, RouteRegistry.RouteDefinition> routes = new LinkedHashMap<>();
        routes.put("/first", def("wallet-service"));
        routes.put("/second", def("partner-service"));
        routes.put("/third", def("account-service"));
        stubRoutes(routes, 3);

        Map<String, String> services = backendServices(resource.listServiceOpenApiEndpoints());

        assertEquals(List.of("wallet-service", "partner-service", "account-service"),
                List.copyOf(services.keySet()));
    }

    @Test
    void serviceCountPassthroughIndependentOfUniqueServices() {
        Map<String, RouteRegistry.RouteDefinition> routes = new LinkedHashMap<>();
        routes.put("/v1/a", def("partner-service"));
        routes.put("/v1/b", def("partner-service"));
        stubRoutes(routes, 2);

        Map<String, Object> result = resource.listServiceOpenApiEndpoints();

        assertEquals(2, result.get("service_count"));
        assertEquals(1, backendServices(result).size());
    }
}
