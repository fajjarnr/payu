package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Characterization of the partner ApiResponse envelope family
 * (ApiResponse / MetaInfo / ErrorInfo / PaginationInfo / FieldError).
 *
 * <p>Gate loop 102 corrections baked in: MetaInfo requestId format is
 * {@code req-[0-9a-f]{8}} (first UUID segment — NOT UUID-parseable);
 * PaginationInfo.of() always leaves links null (the PaginationLinks bean is
 * only built via its own constructor); size=0 overflow semantics of of()
 * are an undefined contract and intentionally unpinned.
 */
class ApiResponseEnvelopeTest {

    private static void assertMetaBracketed(ApiResponse<?> response, Instant before, Instant after) {
        assertTrue(response.getMeta() != null);
        assertTrue(response.getMeta().getRequestId().matches("^req-[0-9a-f]{8}$"),
                response.getMeta().getRequestId());
        Instant ts = response.getMeta().getTimestamp();
        assertTrue(!ts.isBefore(before) && !ts.isAfter(after), ts.toString());
    }

    // ---------- ApiResponse.success ----------

    @Test
    void successDataOnly() {
        Instant before = Instant.now();
        ApiResponse<String> r = ApiResponse.success("payload");
        Instant after = Instant.now();

        assertTrue(r.isSuccess());
        assertEquals("payload", r.getData());
        assertNull(r.getError());
        assertNull(r.getPagination());
        assertMetaBracketed(r, before, after);
    }

    @Test
    void successWithPaginationSameInstance() {
        PaginationInfo pagination = PaginationInfo.of(0, 20, 41);
        ApiResponse<String> r = ApiResponse.success("payload", pagination);

        assertTrue(r.isSuccess());
        assertSame(pagination, r.getPagination());
        assertNull(r.getError());
    }

    @Test
    void successNullDataStillSuccess() {
        ApiResponse<Object> r = ApiResponse.success(null);
        assertTrue(r.isSuccess());
        assertNull(r.getData());
    }

    // ---------- ApiResponse.error ----------

    @Test
    void errorCodeMessageDetailsNull() {
        Instant before = Instant.now();
        ApiResponse<Object> r = ApiResponse.error("X_CODE", "broken");
        Instant after = Instant.now();

        assertFalse(r.isSuccess());
        assertNull(r.getData());
        assertNull(r.getPagination());
        assertEquals("X_CODE", r.getError().getCode());
        assertEquals("broken", r.getError().getMessage());
        assertNull(r.getError().getDetails());
        assertMetaBracketed(r, before, after);
    }

    @Test
    void errorWithDetailsSameListInstance() {
        List<FieldError> details = List.of(FieldError.of("amount", "required"));
        ApiResponse<Object> r = ApiResponse.error("VALIDATION", "bad input", details);

        assertEquals("VALIDATION", r.getError().getCode());
        assertSame(details, r.getError().getDetails());
    }

    @Test
    void errorFromErrorInfoSameInstance() {
        ErrorInfo info = ErrorInfo.of("CUSTOM", "custom message");
        ApiResponse<Object> r = ApiResponse.error(info);

        assertFalse(r.isSuccess());
        assertSame(info, r.getError());
    }

    @Test
    void notFoundFormatAndNullIdentifier() {
        ApiResponse<Object> r = ApiResponse.notFound("Partner", 42L);
        assertEquals("NOT_FOUND", r.getError().getCode());
        assertEquals("Partner with identifier '42' not found", r.getError().getMessage());

        ApiResponse<Object> nullId = ApiResponse.notFound("Partner", null);
        assertEquals("Partner with identifier 'null' not found", nullId.getError().getMessage());
    }

    @Test
    void hardcodedCodesPerFactory() {
        assertEquals("MY_CODE", ApiResponse.badRequest("MY_CODE", "m").getError().getCode());
        assertEquals("UNAUTHORIZED", ApiResponse.unauthorized("m").getError().getCode());
        assertEquals("FORBIDDEN", ApiResponse.forbidden("m").getError().getCode());
        assertEquals("INTERNAL_ERROR", ApiResponse.internalError("m").getError().getCode());
        assertEquals("m", ApiResponse.unauthorized("m").getError().getMessage());
    }

    // ---------- MetaInfo ----------

    @Test
    void metaInfoNowRequestIdFormatAndBracketedTimestamp() {
        Instant before = Instant.now();
        MetaInfo meta = MetaInfo.now();
        Instant after = Instant.now();

        assertTrue(meta.getRequestId().matches("^req-[0-9a-f]{8}$"), meta.getRequestId());
        assertTrue(!meta.getTimestamp().isBefore(before) && !meta.getTimestamp().isAfter(after),
                meta.getTimestamp().toString());
    }

    @Test
    void metaInfoWithRequestIdVerbatimIncludingNull() {
        MetaInfo meta = MetaInfo.withRequestId("my-id-123");
        assertEquals("my-id-123", meta.getRequestId());
        assertTrue(meta.getTimestamp() != null);

        assertNull(MetaInfo.withRequestId(null).getRequestId());
    }

    // ---------- PaginationInfo.of ----------

    @Test
    void paginationExactMultipleEdges() {
        PaginationInfo first = PaginationInfo.of(0, 20, 40);
        assertEquals(0, first.getPage());
        assertEquals(20, first.getSize());
        assertEquals(40L, first.getTotalElements());
        assertEquals(2, first.getTotalPages());
        assertTrue(first.isHasNext());
        assertFalse(first.isHasPrevious());
        assertNull(first.getLinks());

        PaginationInfo last = PaginationInfo.of(1, 20, 40);
        assertEquals(2, last.getTotalPages());
        assertFalse(last.isHasNext());
        assertTrue(last.isHasPrevious());
    }

    @Test
    void paginationRemainderRoundsUpAndMiddleFlags() {
        PaginationInfo middle = PaginationInfo.of(1, 20, 41);
        assertEquals(3, middle.getTotalPages());
        assertTrue(middle.isHasNext());
        assertTrue(middle.isHasPrevious());
    }

    @Test
    void paginationZeroTotalEdges() {
        PaginationInfo empty = PaginationInfo.of(0, 20, 0);
        assertEquals(0, empty.getTotalPages());
        assertFalse(empty.isHasNext());
        assertFalse(empty.isHasPrevious());
        assertNull(empty.getLinks());
    }

    @Test
    void paginationSinglePage() {
        PaginationInfo single = PaginationInfo.of(0, 20, 5);
        assertEquals(1, single.getTotalPages());
        assertFalse(single.isHasNext());
        assertFalse(single.isHasPrevious());
    }

    @Test
    void paginationLinksBeanDirectConstruction() {
        PaginationInfo.PaginationLinks links =
                new PaginationInfo.PaginationLinks("self", "first", "last", "next", "prev");
        assertEquals("self", links.getSelf());
        assertEquals("first", links.getFirst());
        assertEquals("last", links.getLast());
        assertEquals("next", links.getNext());
        assertEquals("prev", links.getPrev());
    }

    // ---------- FieldError ----------

    @Test
    void fieldErrorFactories() {
        FieldError two = FieldError.of("amount", "required");
        assertEquals("amount", two.getField());
        assertEquals("required", two.getMessage());
        assertNull(two.getRejectedValue());

        FieldError three = FieldError.of("amount", "too small", "0");
        assertEquals("0", three.getRejectedValue());
    }

    @Test
    void errorInfoOfDefaultsDetailsNull() {
        ErrorInfo info = ErrorInfo.of("C", "m");
        assertEquals("C", info.getCode());
        assertEquals("m", info.getMessage());
        assertNull(info.getDetails());
    }
}
