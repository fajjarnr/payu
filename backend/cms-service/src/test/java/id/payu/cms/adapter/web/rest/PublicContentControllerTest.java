package id.payu.cms.adapter.web.rest;

import id.payu.cms.application.service.ContentService;
import id.payu.cms.interfaces.dto.ContentResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link PublicContentController} (loop 87) via
 * direct instantiation (identity distinctions invisible through HTTP).
 * Targeting params segment/location/device are accepted but ignored
 * (filter-always-true in production) — pinned as-is.
 */
class PublicContentControllerTest {

    private final ContentService contentService = mock(ContentService.class);
    private final PublicContentController controller = new PublicContentController(contentService);

    @Test
    void infoReturnsExactStaticMap() {
        var response = controller.getPublicContentInfo();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(Map.of(
                "status", "operational",
                "service", "cms-service",
                "version", "1.0.0",
                "endpoints", List.of(
                        "GET /api/v1/public/contents",
                        "GET /api/v1/public/contents/type/{type}")));
    }

    @Test
    void byTypeDelegatesTypeOnlyAndReturnsServiceListAsIsWhenNoTargetingParams() {
        List<ContentResponse> contents = List.of(mock(ContentResponse.class));
        when(contentService.getActiveContentByType("BANNER")).thenReturn(contents);

        var response = controller.getActiveContentByType("BANNER", null, null, null);

        verify(contentService).getActiveContentByType("BANNER");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(contents);
    }

    @Test
    void targetingParamsAreIgnoredButCopyTheList() {
        List<ContentResponse> contents = List.of(
                mock(ContentResponse.class), mock(ContentResponse.class));
        when(contentService.getActiveContentByType("PROMO")).thenReturn(contents);

        var response = controller.getActiveContentByType("PROMO", "PREMIUM", "JAKARTA", "MOBILE");

        assertThat(response.getBody()).isNotSameAs(contents);
        assertThat(response.getBody()).containsExactlyElementsOf(contents);
    }

    @Test
    void singleTargetingParamAlsoCopiesAndIgnores() {
        List<ContentResponse> contents = List.of(mock(ContentResponse.class));
        when(contentService.getActiveContentByType("ALERT")).thenReturn(contents);

        var response = controller.getActiveContentByType("ALERT", "PREMIUM", null, null);

        assertThat(response.getBody()).isNotSameAs(contents);
        assertThat(response.getBody()).containsExactlyElementsOf(contents);
    }
}
