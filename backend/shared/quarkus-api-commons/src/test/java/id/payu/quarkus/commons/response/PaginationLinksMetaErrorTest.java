package id.payu.quarkus.commons.response;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of Quarkus {@link PaginationLinks}, {@link MetaInfo}
 * and {@link ErrorInfo} (loop 83) — hand-written builders/models.
 */
class PaginationLinksMetaErrorTest {

    @Test
    void linksBuilderDefaultsNullAndSnapshotOnBuild() {
        assertThat(PaginationLinks.builder().build().getSelf()).isNull();

        PaginationLinks.Builder builder = PaginationLinks.builder().self("/me").next("/next");
        PaginationLinks first = builder.build();

        assertThat(first.getSelf()).isEqualTo("/me");
        assertThat(first.getNext()).isEqualTo("/next");
        assertThat(first.getFirst()).isNull();
        assertThat(first.getLast()).isNull();
        assertThat(first.getPrev()).isNull();

        builder.self("/changed");
        PaginationLinks second = builder.build();
        assertThat(first.getSelf()).isEqualTo("/me");
        assertThat(second.getSelf()).isEqualTo("/changed");
        assertThat(second).isNotSameAs(first);
    }

    @Test
    void metaInfoNowGeneratesPatternedIdWithinBracketedInstant() {
        Instant before = Instant.now();
        MetaInfo meta = MetaInfo.now();
        Instant after = Instant.now();

        assertThat(meta.getRequestId()).matches("req-[0-9a-f]{8}");
        assertThat(meta.getTimestamp()).isBetween(before, after);
    }

    @Test
    void metaInfoWithRequestIdKeepsVerbatimIdWithFreshTimestamp() {
        Instant before = Instant.now();
        MetaInfo meta = MetaInfo.withRequestId(" custom-id ");
        Instant after = Instant.now();

        assertThat(meta.getRequestId()).isEqualTo(" custom-id ");
        assertThat(meta.getTimestamp()).isBetween(before, after);
    }

    @Test
    void errorInfoFactories() {
        ErrorInfo twoArg = ErrorInfo.of("SOME_CODE", "some message");
        assertThat(twoArg.getCode()).isEqualTo("SOME_CODE");
        assertThat(twoArg.getMessage()).isEqualTo("some message");
        assertThat(twoArg.getDetails()).isNull();

        java.util.List<FieldError> details = java.util.List.of(
                FieldError.builder().field("amount").message("required").build());
        ErrorInfo threeArg = ErrorInfo.of("VAL", "bad", details);
        assertThat(threeArg.getDetails()).isSameAs(details);
    }
}
