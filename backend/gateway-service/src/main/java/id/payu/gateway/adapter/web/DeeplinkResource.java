package id.payu.gateway.adapter.web;

import id.payu.gateway.application.service.DeeplinkService;
import id.payu.gateway.interfaces.dto.ApiError;
import id.payu.gateway.interfaces.dto.ApiResponse;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Resource for generating checkout deep links for the PayU mobile app.
 * URL scheme: payu://pay, payu://topup, payu://transfer
 *
 * Part of E-15 IMP-046: Checkout Deeplink
 */
@Path("/api/v1/deeplinks")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@ApplicationScoped
public class DeeplinkResource {

    @Inject
    DeeplinkService deeplinkService;

    /**
     * Generate a signed deeplink URL for the PayU mobile app.
     */
    @POST
    public Response generateDeeplink(DeeplinkService.DeeplinkRequest request) {
        // DEEPLINK-NULL-REQUEST-001 fixed: guard BEFORE the log-line accessors.
        // Exact envelope mirrors CheckoutResource's direct-ctor precedent
        // (null timestamp pinned there and here).
        if (request == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(ApiResponse.error(
                            new ApiError("BAD_REQUEST", "request is required", null, 400, null, null, null)))
                    .build();
        }
        Log.infof("POST /deeplinks action=%s token=%s", request.action(), request.token());

        DeeplinkService.DeeplinkResult result;
        try {
            result = deeplinkService.generateDeeplink(request);
        } catch (IllegalArgumentException e) {
            // DEEPLINK-NEGATIVE-EXPIRY-001: IAE-only catch (other failures
            // propagate per existing pin) with the null-request envelope shape.
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(ApiResponse.error(
                            new ApiError("BAD_REQUEST", e.getMessage(), null, 400, null, null, null)))
                    .build();
        }

        return Response.status(Response.Status.CREATED)
                .entity(ApiResponse.success(result))
                .build();
    }
}
