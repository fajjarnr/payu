package id.payu.portal.adapter.web;

import id.payu.portal.application.service.StatusService;
import id.payu.portal.interfaces.dto.ServiceStatusResponse;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * Fase 5C: public-safe status endpoints.
 *
 * <p>{@code GET /status} (JSON) and {@code GET /status.html} (minimal page)
 * are served from the same {@link StatusService} snapshot. Both are permitted
 * without authentication ({@code portal.status-public} in application.yaml)
 * and expose only service name, status and timestamps.
 */
@Path("/")
@Tag(name = "Public Status", description = "Public service status (current only, v1)")
public class StatusResource {

    @Inject
    StatusService statusService;

    @GET
    @Path("/status")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Current service status (public-safe)")
    public ServiceStatusResponse status() {
        return statusService.snapshot();
    }

    @GET
    @Path("/status.html")
    @Produces(MediaType.TEXT_HTML)
    @Operation(summary = "Current service status page (public-safe)")
    public String statusPage() {
        return statusService.renderHtml();
    }
}
