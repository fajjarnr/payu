package id.payu.api.common.openapi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of the ten {@link OpenApiConstants} response factories
 * and {@code addCommonResponses} (loop 82). Tags string constants are
 * deliberately not pinned (bare literals, no logic).
 */
class OpenApiConstantsTest {

    private MediaType jsonMedia(ApiResponse response) {
        assertThat(response.getContent().keySet()).containsExactly("application/json");
        return response.getContent().get("application/json");
    }

    private void assertErrorSchema(ApiResponse response, String description) {
        assertThat(response.getDescription()).isEqualTo(description);
        assertThat(jsonMedia(response).getSchema().get$ref())
                .isEqualTo("#/components/schemas/Error");
    }

    @Test
    void passthroughFactoriesUseDistinctSentinelDescriptions() {
        assertErrorSchema(OpenApiConstants.badRequest("desc-bad-request"), "desc-bad-request");
        assertErrorSchema(OpenApiConstants.conflict("desc-conflict"), "desc-conflict");
        assertErrorSchema(OpenApiConstants.unprocessableEntity("desc-unprocessable"),
                "desc-unprocessable");
        assertErrorSchema(OpenApiConstants.badGateway("desc-bad-gateway"), "desc-bad-gateway");
    }

    @Test
    void fixedDescriptionFactoriesExact() {
        assertErrorSchema(OpenApiConstants.unauthorized(), "Authentication required");
        assertErrorSchema(OpenApiConstants.forbidden(), "Access denied");
        assertErrorSchema(OpenApiConstants.notFound(), "Resource not found");
        assertErrorSchema(OpenApiConstants.tooManyRequests(), "Rate limit exceeded");
        assertErrorSchema(OpenApiConstants.internalServerError(), "Internal server error");
        assertErrorSchema(OpenApiConstants.serviceUnavailable(), "Service temporarily unavailable");
    }

    @Test
    void onlyThreeFactoriesCarryExamples() {
        assertThat(String.valueOf(jsonMedia(OpenApiConstants.unauthorized()).getExample()))
                .contains("\"UNAUTHORIZED\"");
        assertThat(String.valueOf(jsonMedia(OpenApiConstants.forbidden()).getExample()))
                .contains("\"FORBIDDEN\"");
        assertThat(String.valueOf(jsonMedia(OpenApiConstants.tooManyRequests()).getExample()))
                .contains("\"RATE_LIMIT_EXCEEDED\"");

        assertThat(jsonMedia(OpenApiConstants.badRequest("d")).getExample()).isNull();
        assertThat(jsonMedia(OpenApiConstants.notFound()).getExample()).isNull();
        assertThat(jsonMedia(OpenApiConstants.conflict("d")).getExample()).isNull();
        assertThat(jsonMedia(OpenApiConstants.unprocessableEntity("d")).getExample()).isNull();
        assertThat(jsonMedia(OpenApiConstants.internalServerError()).getExample()).isNull();
        assertThat(jsonMedia(OpenApiConstants.badGateway("d")).getExample()).isNull();
        assertThat(jsonMedia(OpenApiConstants.serviceUnavailable()).getExample()).isNull();
    }

    @Test
    void addCommonResponsesCreatesResponsesWhenNull() {
        Operation operation = new Operation();

        Operation result = OpenApiConstants.addCommonResponses(operation);

        assertThat(result).isSameAs(operation);
        assertThat(operation.getResponses().keySet()).containsExactlyInAnyOrder("400", "401", "500");
        assertThat(operation.getResponses().get("400").getDescription())
                .isEqualTo("Invalid request");
        assertThat(operation.getResponses().get("401").getDescription())
                .isEqualTo("Authentication required");
        assertThat(operation.getResponses().get("500").getDescription())
                .isEqualTo("Internal server error");
    }

    @Test
    void addCommonResponsesPreservesPreseededResponses() {
        Operation operation = new Operation();
        ApiResponses responses = new ApiResponses();
        responses.addApiResponse("400", new ApiResponse().description("custom bad request"));
        responses.addApiResponse("401", new ApiResponse().description("custom unauthorized"));
        responses.addApiResponse("500", new ApiResponse().description("custom server error"));
        operation.setResponses(responses);

        OpenApiConstants.addCommonResponses(operation);

        assertThat(operation.getResponses().get("400").getDescription())
                .isEqualTo("custom bad request");
        assertThat(operation.getResponses().get("401").getDescription())
                .isEqualTo("custom unauthorized");
        assertThat(operation.getResponses().get("500").getDescription())
                .isEqualTo("custom server error");
        assertThat(operation.getResponses().keySet()).containsExactlyInAnyOrder("400", "401", "500");
    }
}
