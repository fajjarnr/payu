package id.payu.gateway.adapter.filter;

import id.payu.gateway.application.service.RequestTransformationService;
import id.payu.gateway.config.GatewayConfig;
import io.quarkus.logging.Log;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.ext.Provider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Filter to apply request transformations based on configured rules.
 *
 * <p>
 * This filter implements IMP-018: Request/Response Transformation.
 * Features:
 * - Header injection (add/remove/rewrite)
 * - Configurable transformation rules per route
 * - Priority-based rule execution
 *
 * <p>
 * Priority: Early in the filter chain to ensure transformations are applied
 * before other processing.
 */
@Provider
@ApplicationScoped
@Priority(Priorities.HEADER_DECORATOR)
public class RequestTransformationFilter implements ContainerRequestFilter {

    @Inject
    GatewayConfig config;

    @Inject
    RequestTransformationService transformationService;

    @Override
    public void filter(ContainerRequestContext requestContext) throws IOException {
        // REQUEST-TRANSFORM-DEAD-CONFIG-001 fixed (option B): live per-call
        // config check (majority gateway-filter convention).
        if (!config.transformations().enabled()) {
            return;
        }

        String path = requestContext.getUriInfo().getPath();
        String method = requestContext.getMethod();

        if (path.startsWith("/q/") || path.equals("/health") || path.equals("/status")) {
            return;
        }

        Map<String, List<String>> headers = new java.util.HashMap<>();
        for (String headerName : requestContext.getHeaders().keySet()) {
            List<String> rawValues = requestContext.getHeaders().get(headerName);
            headers.put(headerName, rawValues == null ? new ArrayList<>() : new ArrayList<>(rawValues));
        }

        Map<String, List<String>> transformedHeaders =
            transformationService.transformRequestHeaders(path, method, headers);

        // REQUEST-TRANSFORM-NULL-001 fixed: null map/list from the service
        // must never NPE the request path (contract hardening at point of use).
        if (transformedHeaders == null) {
            Log.debugf("Request transformation returned null headers for %s %s; skipping application", method, path);
            return;
        }

        for (Map.Entry<String, List<String>> entry : transformedHeaders.entrySet()) {
            String headerName = entry.getKey();
            List<String> values = entry.getValue();

            if (values == null) {
                continue;
            }
            if (!values.isEmpty()) {
                requestContext.getHeaders().remove(headerName);
                for (String value : values) {
                    requestContext.getHeaders().add(headerName, value);
                }
            }
        }

        Log.debugf("Applied request transformations for %s %s", method, path);
    }
}
