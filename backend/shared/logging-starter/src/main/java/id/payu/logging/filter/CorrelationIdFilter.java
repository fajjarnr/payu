package id.payu.logging.filter;

import id.payu.logging.config.PayuLoggingProperties;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;
import java.util.UUID;

/**
 * Servlet filter that manages correlation ID for incoming requests.
 * Reads X-Correlation-Id header or generates a new one, then sets it in MDC
 * for propagation to all downstream logs.
 */
public class CorrelationIdFilter implements Filter {

    private final PayuLoggingProperties properties;

    public CorrelationIdFilter(PayuLoggingProperties properties) {
        this.properties = properties;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String correlationId = extractOrGenerateCorrelationId(httpRequest);
        String serviceName = properties.getServiceName() != null
            ? properties.getServiceName()
            : "unknown-service";

        // LOGGING-TRACEID-MDC-001 contract (loop 150): snapshot all four keys
        // before overwriting; restore in finally instead of unconditional
        // remove (which erased preset values). BUG-BE-101 intent preserved:
        // still never MDC.clear().
        java.util.Map<String, String> previous = new java.util.HashMap<>();
        previous.put(properties.getCorrelation().getMdcKey(),
                MDC.get(properties.getCorrelation().getMdcKey()));
        previous.put("service", MDC.get("service"));
        previous.put("service_version", MDC.get("service_version"));
        previous.put("environment", MDC.get("environment"));

        try {
            MDC.put(properties.getCorrelation().getMdcKey(), correlationId);
            MDC.put("service", serviceName);
            MDC.put("service_version", properties.getServiceVersion());
            MDC.put("environment", properties.getEnvironment());

            // Add correlation ID to response header for client tracking
            httpResponse.setHeader(properties.getCorrelation().getHeaderName(), correlationId);

            chain.doFilter(request, response);
        } finally {
            previous.forEach((key, value) -> {
                if (value != null) {
                    MDC.put(key, value);
                } else {
                    MDC.remove(key);
                }
            });
        }
    }

    private String extractOrGenerateCorrelationId(HttpServletRequest request) {
        String headerName = properties.getCorrelation().getHeaderName();
        String correlationId = request.getHeader(headerName);

        if (correlationId == null || correlationId.isBlank()) {
            correlationId = generateCorrelationId();
        }

        return correlationId;
    }

    private String generateCorrelationId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
