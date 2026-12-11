package id.payu.api.common.controller;

import id.payu.api.common.constant.ApiConstants;
import id.payu.api.common.response.PaginationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link BaseController} helpers (loop 77) via anonymous
 * subclasses (the class has no abstract methods). Negative-page pin is
 * type-only characterization (Spring Data wording is third-party), and
 * empty-string ID headers are pinned verbatim as current contract —
 * blank-as-absent would be a separate deliberate fix.
 */
class BaseControllerTest {

    private final BaseController controller = new BaseController() {
    };

    @Test
    void okReturns200SuccessEnvelope() {
        var response = controller.ok("payload");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isTrue();
        assertThat(response.getBody().getData()).isEqualTo("payload");
        assertThat(response.getBody().getMeta()).isNotNull();
    }

    @Test
    void okWithPageUsesDefaultEmptyBaseUrl() {
        var page = new PageImpl<>(List.of("a"), PageRequest.of(0, 20), 5);

        var response = controller.ok("payload", page);

        assertThat(response.getBody().getPagination()).isNotNull();
        assertThat(response.getBody().getPagination().getLinks().getSelf())
                .isEqualTo("?page=0&size=20");
    }

    @Test
    void okWithPageUsesOverriddenBaseUrl() {
        BaseController custom = new BaseController() {
            @Override
            protected String getBaseUrl() {
                return "/api/v1/items";
            }
        };
        var page = new PageImpl<>(List.of("a"), PageRequest.of(0, 20), 5);

        var response = custom.ok("payload", page);

        assertThat(response.getBody().getPagination().getLinks().getSelf())
                .isEqualTo("/api/v1/items?page=0&size=20");
    }

    @Test
    void createdReturns201WithLocationHeaderAndSuccessBody() {
        var response = controller.created("payload", "/api/v1/items/123");

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getHeaders().getLocation().toString()).isEqualTo("/api/v1/items/123");
        assertThat(response.getBody().isSuccess()).isTrue();
        assertThat(response.getBody().getData()).isEqualTo("payload");
    }

    @Test
    void noContentReturns204WithNullBody() {
        var response = controller.noContent();

        assertThat(response.getStatusCode().value()).isEqualTo(204);
        assertThat(response.getBody()).isNull();
    }

    @Test
    void createPageableDefaultsAndClamps() {
        var defaults = controller.createPageable(null, null, null, null);
        assertThat(defaults.getPageNumber()).isEqualTo(ApiConstants.DEFAULT_PAGE);
        assertThat(defaults.getPageSize()).isEqualTo(ApiConstants.DEFAULT_PAGE_SIZE);
        assertThat(defaults.getSort().getOrderFor(ApiConstants.DEFAULT_SORT_FIELD).getDirection())
                .isEqualTo(Sort.Direction.DESC);

        assertThat(controller.createPageable(0, 0, "amount", "asc").getPageSize()).isEqualTo(1);
        assertThat(controller.createPageable(0, 1000, "amount", "asc").getPageSize()).isEqualTo(100);
        assertThat(controller.createPageable(3, 100, "amount", "asc").getPageSize()).isEqualTo(100);
    }

    @Test
    void createPageableDirectionAndSortFieldRules() {
        assertThat(controller.createPageable(2, 20, "amount", "asc").getSort()
                .getOrderFor("amount").getDirection()).isEqualTo(Sort.Direction.ASC);
        assertThat(controller.createPageable(2, 20, "amount", "ASC").getSort()
                .getOrderFor("amount").getDirection()).isEqualTo(Sort.Direction.ASC);
        assertThat(controller.createPageable(2, 20, "amount", "sideways").getSort()
                .getOrderFor("amount").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(controller.createPageable(2, 20, "amount", null).getSort()
                .getOrderFor("amount").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(controller.createPageable(2, 20, "", "asc").getSort().iterator().next().getProperty())
                .isEqualTo(ApiConstants.DEFAULT_SORT_FIELD);
        assertThat(controller.createPageable(2, 20, null, "asc").getSort().iterator().next().getProperty())
                .isEqualTo(ApiConstants.DEFAULT_SORT_FIELD);
        assertThat(controller.createPageable(2, 20, "amount", "asc").getPageNumber()).isEqualTo(2);
    }

    @Test
    void createPageableNoArgsUsesDefaults() {
        var pageable = controller.createPageable();

        assertThat(pageable.getPageNumber()).isEqualTo(ApiConstants.DEFAULT_PAGE);
        assertThat(pageable.getPageSize()).isEqualTo(ApiConstants.DEFAULT_PAGE_SIZE);
        assertThat(pageable.getSort().iterator().next().getProperty())
                .isEqualTo(ApiConstants.DEFAULT_SORT_FIELD);
        assertThat(pageable.getSort().iterator().next().getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void negativePageThrowsIllegalArgumentFromSpringData() {
        // Characterization pin (type only): page is coalesced but never clamped.
        assertThatThrownBy(() -> controller.createPageable(-1, 20, "amount", "asc"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requestIdHeaderVerbatimGeneratedWhenAbsentEmptyWhenBlank() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThat(controller.getRequestId(request)).matches("req-[0-9a-f]{8}");

        request.addHeader(ApiConstants.REQUEST_ID_HEADER, "req-custom-1");
        assertThat(controller.getRequestId(request)).isEqualTo("req-custom-1");

        MockHttpServletRequest blank = new MockHttpServletRequest();
        blank.addHeader(ApiConstants.REQUEST_ID_HEADER, "");
        assertThat(controller.getRequestId(blank)).isEqualTo("");
    }

    @Test
    void correlationIdHeaderVerbatimGeneratedWhenAbsentEmptyWhenBlank() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        String generated = controller.getCorrelationId(request);
        assertThat(UUID.fromString(generated).toString()).isEqualTo(generated);

        request.addHeader(ApiConstants.CORRELATION_ID_HEADER, "corr-1");
        assertThat(controller.getCorrelationId(request)).isEqualTo("corr-1");

        MockHttpServletRequest blank = new MockHttpServletRequest();
        blank.addHeader(ApiConstants.CORRELATION_ID_HEADER, "");
        assertThat(controller.getCorrelationId(blank)).isEqualTo("");
    }

    @Test
    void createMetaInfoCarriesRequestIdAndTimestamp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(ApiConstants.REQUEST_ID_HEADER, "req-fixed");

        var meta = controller.createMetaInfo(request);

        assertThat(meta.getRequestId()).isEqualTo("req-fixed");
        assertThat(meta.getTimestamp()).isNotNull();
    }
}
