package id.payu.quarkus.commons.response;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of Quarkus {@link PaginationInfo} (loop 83). The
 * factory has zero callers in backend today; only the sane domain is
 * pinned (negative page/totalPages and page >= totalPages inputs are
 * deliberately excluded — formula artefacts, not contracts).
 */
class PaginationInfoTest {

    @Test
    void ofFirstMiddleLastAndSinglePage() {
        PaginationInfo first = PaginationInfo.of(0, 20, 100, 5);
        assertThat(first.isHasPrevious()).isFalse();
        assertThat(first.isHasNext()).isTrue();

        PaginationInfo middle = PaginationInfo.of(2, 20, 100, 5);
        assertThat(middle.isHasPrevious()).isTrue();
        assertThat(middle.isHasNext()).isTrue();

        PaginationInfo last = PaginationInfo.of(4, 20, 100, 5);
        assertThat(last.isHasPrevious()).isTrue();
        assertThat(last.isHasNext()).isFalse();

        PaginationInfo single = PaginationInfo.of(0, 20, 3, 1);
        assertThat(single.isHasPrevious()).isFalse();
        assertThat(single.isHasNext()).isFalse();
    }

    @Test
    void ofEmptyResultHasNeitherDirection() {
        PaginationInfo empty = PaginationInfo.of(0, 20, 0, 0);

        assertThat(empty.isHasPrevious()).isFalse();
        assertThat(empty.isHasNext()).isFalse();
        assertThat(empty.getPage()).isZero();
        assertThat(empty.getSize()).isEqualTo(20);
        assertThat(empty.getTotalElements()).isZero();
        assertThat(empty.getTotalPages()).isZero();
        assertThat(empty.getLinks()).isNull();
    }

    @Test
    void builderDefaultsAreZeroFalseNull() {
        PaginationInfo info = PaginationInfo.builder().build();

        assertThat(info.getPage()).isZero();
        assertThat(info.getSize()).isZero();
        assertThat(info.getTotalElements()).isZero();
        assertThat(info.getTotalPages()).isZero();
        assertThat(info.isHasNext()).isFalse();
        assertThat(info.isHasPrevious()).isFalse();
        assertThat(info.getLinks()).isNull();
    }

    @Test
    void builderSnapshotsScalarsAtBuildTime() {
        PaginationInfo.Builder builder = PaginationInfo.builder().page(1).size(20).totalPages(3);

        PaginationInfo first = builder.build();
        builder.page(9);
        PaginationInfo second = builder.build();

        assertThat(first).isNotSameAs(second);
        assertThat(first.getPage()).isEqualTo(1);
        assertThat(second.getPage()).isEqualTo(9);
    }

    @Test
    void allArgsConstructorAndSettersRoundTrip() {
        PaginationLinks links = PaginationLinks.builder().self("/v1/x?page=1").build();
        PaginationInfo info = new PaginationInfo(1, 20, 40, 2, false, true, links);

        assertThat(info.getLinks()).isSameAs(links);
        info.setPage(5);
        assertThat(info.getPage()).isEqualTo(5);
    }
}
