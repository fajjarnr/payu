package id.payu.api.common.response;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ApiResponse} factories and MetaInfo/ErrorInfo
 * (loop 75). MetaInfo.now() semantics: requestId "req-" + 8 hex chars of
 * a random UUID, timestamp Instant.now() bracketed around the call.
 */
class ApiResponseTest {

    @Test
    void successCarriesDataAndMetaWithoutErrorOrPagination() {
        Instant before = Instant.now();
        ApiResponse<String> response = ApiResponse.success("payload");
        Instant after = Instant.now();

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.getData()).isEqualTo("payload");
        assertThat(response.getError()).isNull();
        assertThat(response.getPagination()).isNull();
        assertThat(response.getMeta()).isNotNull();
        assertThat(response.getMeta().getRequestId()).matches("req-[0-9a-f]{8}");
        assertThat(response.getMeta().getTimestamp()).satisfies(t -> {
            assertThat(t.isBefore(before)).isFalse();
            assertThat(t.isAfter(after)).isFalse();
        });
    }

    @Test
    void successWithPaginationCarriesPaginationInstance() {
        PaginationInfo pagination = PaginationInfo.builder().build();

        ApiResponse<String> response = ApiResponse.success("payload", pagination);

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.getData()).isEqualTo("payload");
        assertThat(response.getPagination()).isSameAs(pagination);
        assertThat(response.getError()).isNull();
    }

    @Test
    void errorFactoriesCarryCodeMessageAndNullData() {
        ApiResponse<Void> response = ApiResponse.error("ACC_001", "Account not found");

        assertThat(response.isSuccess()).isFalse();
        assertThat(response.getData()).isNull();
        assertThat(response.getPagination()).isNull();
        assertThat(response.getError().getCode()).isEqualTo("ACC_001");
        assertThat(response.getError().getMessage()).isEqualTo("Account not found");
        assertThat(response.getError().getDetails()).isNull();
        assertThat(response.getMeta().getRequestId()).matches("req-[0-9a-f]{8}");
    }

    @Test
    void errorWithDetailsCarriesListVerbatim() {
        List<FieldError> details = List.of(
                FieldError.builder().field("amount").message("must be positive").build());

        ApiResponse<Void> response = ApiResponse.error("VALIDATION_ERROR", "Request validation failed", details);

        assertThat(response.getError().getDetails()).isSameAs(details);
    }

    @Test
    void errorFromErrorInfoPreservesInstance() {
        ErrorInfo errorInfo = ErrorInfo.of("X_1", "broken");

        ApiResponse<Void> response = ApiResponse.error(errorInfo);

        assertThat(response.isSuccess()).isFalse();
        assertThat(response.getError()).isSameAs(errorInfo);
    }

    @Test
    void metaInfoWithRequestIdPreservesIdVerbatim() {
        MetaInfo meta = MetaInfo.withRequestId("req-custom-123");

        assertThat(meta.getRequestId()).isEqualTo("req-custom-123");
        assertThat(meta.getTimestamp()).isNotNull();
    }

    @Test
    void errorInfoOfVariants() {
        ErrorInfo simple = ErrorInfo.of("C1", "one");
        assertThat(simple.getCode()).isEqualTo("C1");
        assertThat(simple.getMessage()).isEqualTo("one");
        assertThat(simple.getDetails()).isNull();

        List<FieldError> details = List.of(FieldError.builder().field("f").build());
        ErrorInfo detailed = ErrorInfo.of("C2", "two", details);
        assertThat(detailed.getDetails()).isSameAs(details);
    }
}
