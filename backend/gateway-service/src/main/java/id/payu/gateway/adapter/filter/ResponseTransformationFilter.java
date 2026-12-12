package id.payu.gateway.adapter.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.gateway.application.service.RequestTransformationService;
import id.payu.gateway.config.GatewayConfig;
import io.quarkus.logging.Log;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Filter to apply response transformations based on configured rules.
 *
 * <p>
 * This filter implements IMP-018: Request/Response Transformation.
 * Features:
 * - Header injection (add/remove/rewrite)
 * - Body field masking for sensitive data
 * - Configurable transformation rules per route
 *
 * <p>
 * Priority: Late in the filter chain to ensure transformations are applied
 * after response generation but before sending to client.
 */
@Provider
@ApplicationScoped
@Priority(Priorities.HEADER_DECORATOR + 10)
public class ResponseTransformationFilter implements ContainerResponseFilter {

    @Inject
    GatewayConfig config;

    @Inject
    RequestTransformationService transformationService;

    @Inject
    ObjectMapper objectMapper;

    @Override
    public void filter(ContainerRequestContext requestContext,
                       ContainerResponseContext responseContext) throws IOException {
        // RESPONSE-TRANSFORM-DEAD-CONFIG-001 fixed (option B): live config.
        if (!config.transformations().enabled()) {
            return;
        }

        String path = requestContext.getUriInfo().getPath();
        String method = requestContext.getMethod();

        if (path.startsWith("/q/") || path.equals("/health") || path.equals("/status")) {
            return;
        }

        // RESPONSE-TRANSFORM-HEADER-PROPAGATION-001 fixed: header decoration
        // is fail-open like the body path — a throwing header transform is
        // logged and swallowed; the body transformation still runs.
        try {
            transformHeaders(requestContext, responseContext, path, method);
        } catch (Exception e) {
            Log.warnf(e, "Failed to transform response headers for %s %s", method, path);
        }

        transformBody(requestContext, responseContext, path, method);

        Log.debugf("Applied response transformations for %s %s", method, path);
    }

    private void transformHeaders(ContainerRequestContext requestContext,
                                   ContainerResponseContext responseContext,
                                   String path, String method) {
        // Convert headers to mutable map — header values may be non-String (e.g., Integer for Content-Length)
        Map<String, List<String>> headers = new java.util.HashMap<>();
        for (String headerName : responseContext.getHeaders().keySet()) {
            List<Object> rawValues = responseContext.getHeaders().get(headerName);
            if (rawValues != null) {
                List<String> stringValues = new ArrayList<>();
                for (Object v : rawValues) {
                    stringValues.add(v != null ? v.toString() : "");
                }
                headers.put(headerName, stringValues);
            }
        }

        Map<String, List<String>> transformedHeaders =
            transformationService.transformResponseHeaders(path, method, headers);

        if (transformedHeaders == null) {
            Log.debugf("Response transformation returned null headers for %s %s; skipping application", method, path);
            return;
        }

        for (Map.Entry<String, List<String>> entry : transformedHeaders.entrySet()) {
            String headerName = entry.getKey();
            List<String> values = entry.getValue();

            if (values == null) {
                continue;
            }
            if (!values.isEmpty()) {
                responseContext.getHeaders().remove(headerName);
                for (String value : values) {
                    responseContext.getHeaders().add(headerName, value);
                }
            }
        }
    }

    private void transformBody(ContainerRequestContext requestContext,
                               ContainerResponseContext responseContext,
                               String path, String method) {
        // RESPONSE-TRANSFORM-MEDIATYPE-SUBSTRING-001 fixed: subtype-based JSON
        // detection (json or +json suffix, case-insensitive) instead of raw
        // contains("json") which also matched jsonx.
        jakarta.ws.rs.core.MediaType mediaType = responseContext.getMediaType();
        if (mediaType == null || !isJsonSubtype(mediaType.getSubtype())) {
            return;
        }

        Object entity = responseContext.getEntity();
        if (entity == null) {
            return;
        }

        try {
            String body;
            if (entity instanceof String) {
                body = (String) entity;
            } else {
                body = objectMapper.writeValueAsString(entity);
            }

            String mimeType = responseContext.getMediaType() != null
                ? responseContext.getMediaType().toString()
                : "application/json";

            String maskedBody = transformationService.maskResponseBody(path, method, body, mimeType);

            if (!body.equals(maskedBody)) {
                responseContext.setEntity(maskedBody);
                Log.debugf("Masked sensitive fields in response for %s %s", method, path);
            }
        } catch (Exception e) {
            Log.warnf(e, "Failed to transform response body for %s %s", method, path);
        }
    }

    static boolean isJsonSubtype(String subtype) {
        return subtype != null
                && (subtype.equalsIgnoreCase("json")
                || subtype.toLowerCase(java.util.Locale.ROOT).endsWith("+json"));
    }
}
