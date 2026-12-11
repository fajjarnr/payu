package id.payu.api.common.response;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link PaginationInfo#from} link rules (loop 76).
 * URL shape is always "{base}?page={n}&size={s}"; last falls back to
 * page 0 when totalPages is 0; next/prev are null at the boundaries;
 * the no-baseUrl overload leaves links null.
 */
class PaginationInfoTest {

    private Page<String> page(int pageNumber, int size, long total) {
        int from = (int) Math.min(total, (long) pageNumber * size);
        int to = (int) Math.min(total, from + size);
        List<String> content = java.util.stream.IntStream.range(from, to)
                .mapToObj(i -> "item-" + i).toList();
        return new PageImpl<>(content, PageRequest.of(pageNumber, size), total);
    }

    @Test
    void firstPageLinks() {
        PaginationInfo info = PaginationInfo.from(page(0, 20, 150), "/v1/items");

        assertThat(info.getPage()).isZero();
        assertThat(info.getSize()).isEqualTo(20);
        assertThat(info.getTotalElements()).isEqualTo(150);
        assertThat(info.getTotalPages()).isEqualTo(8);
        assertThat(info.isHasNext()).isTrue();
        assertThat(info.isHasPrevious()).isFalse();
        assertThat(info.getLinks().getSelf()).isEqualTo("/v1/items?page=0&size=20");
        assertThat(info.getLinks().getFirst()).isEqualTo("/v1/items?page=0&size=20");
        assertThat(info.getLinks().getLast()).isEqualTo("/v1/items?page=7&size=20");
        assertThat(info.getLinks().getNext()).isEqualTo("/v1/items?page=1&size=20");
        assertThat(info.getLinks().getPrev()).isNull();
    }

    @Test
    void middlePageLinks() {
        PaginationInfo info = PaginationInfo.from(page(3, 20, 150), "/v1/items");

        assertThat(info.getLinks().getSelf()).isEqualTo("/v1/items?page=3&size=20");
        assertThat(info.getLinks().getNext()).isEqualTo("/v1/items?page=4&size=20");
        assertThat(info.getLinks().getPrev()).isEqualTo("/v1/items?page=2&size=20");
        assertThat(info.isHasNext()).isTrue();
        assertThat(info.isHasPrevious()).isTrue();
    }

    @Test
    void lastPageHasNoNextLink() {
        PaginationInfo info = PaginationInfo.from(page(7, 20, 150), "/v1/items");

        assertThat(info.getLinks().getNext()).isNull();
        assertThat(info.getLinks().getPrev()).isEqualTo("/v1/items?page=6&size=20");
        assertThat(info.getLinks().getLast()).isEqualTo("/v1/items?page=7&size=20");
        assertThat(info.isHasNext()).isFalse();
    }

    @Test
    void emptyPageLastFallsBackToPageZero() {
        PaginationInfo info = PaginationInfo.from(page(0, 20, 0), "/v1/items");

        assertThat(info.getTotalPages()).isZero();
        assertThat(info.getLinks().getLast()).isEqualTo("/v1/items?page=0&size=20");
        assertThat(info.getLinks().getNext()).isNull();
        assertThat(info.getLinks().getPrev()).isNull();
    }

    @Test
    void singlePageHasNoNextOrPrev() {
        PaginationInfo info = PaginationInfo.from(page(0, 20, 5), "/v1/items");

        assertThat(info.getTotalPages()).isEqualTo(1);
        assertThat(info.getLinks().getNext()).isNull();
        assertThat(info.getLinks().getPrev()).isNull();
        assertThat(info.getLinks().getLast()).isEqualTo("/v1/items?page=0&size=20");
    }

    @Test
    void withoutBaseUrlLeavesLinksNullAndMirrorsScalars() {
        PaginationInfo info = PaginationInfo.from(page(2, 10, 95));

        assertThat(info.getPage()).isEqualTo(2);
        assertThat(info.getSize()).isEqualTo(10);
        assertThat(info.getTotalElements()).isEqualTo(95);
        assertThat(info.getTotalPages()).isEqualTo(10);
        assertThat(info.isHasNext()).isTrue();
        assertThat(info.isHasPrevious()).isTrue();
        assertThat(info.getLinks()).isNull();
    }
}
