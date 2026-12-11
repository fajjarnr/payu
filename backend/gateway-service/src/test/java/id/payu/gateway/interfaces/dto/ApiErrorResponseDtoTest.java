package id.payu.gateway.interfaces.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Characterization of ApiError / ApiResponse DTO factories (gateway envelope).
 * Factories always stamp Instant.now() bracketed around the call; the short
 * variants leave correlation/request ids null.
 */
class ApiErrorResponseDtoTest {

    private static void assertBracketed(Instant ts, Instant before, Instant after) {
        assertTrue(!ts.isBefore(before) && !ts.isAfter(after), ts.toString());
    }

    @Test
    void apiErrorOfShortLeavesIdsNullAndStampsNow() {
        Instant before = Instant.now();
        ApiError e = ApiError.of("ACC_001", "balance low", "/v1/wallets", 422);
        Instant after = Instant.now();

        assertEquals("ACC_001", e.error());
        assertEquals("balance low", e.message());
        assertEquals("/v1/wallets", e.path());
        assertEquals(422, e.status());
        assertNull(e.correlationId());
        assertNull(e.requestId());
        assertBracketed(e.timestamp(), before, after);
    }

    @Test
    void apiErrorOfLongPreservesIds() {
        Instant before = Instant.now();
        ApiError e = ApiError.of("ERR_X", "oops", "/v1/y", 500, "corr-1", "req-1");
        Instant after = Instant.now();

        assertEquals("ERR_X", e.error());
        assertEquals(500, e.status());
        assertEquals("corr-1", e.correlationId());
        assertEquals("req-1", e.requestId());
        assertBracketed(e.timestamp(), before, after);
    }

    @Test
    void apiResponseSuccessShortVariants() {
        Instant before = Instant.now();
        ApiResponse<String> ok = ApiResponse.success("data");
        Instant after = Instant.now();

        assertTrue(ok.success());
        assertEquals("data", ok.data());
        assertNull(ok.error());
        assertNull(ok.correlationId());
        assertBracketed(ok.timestamp(), before, after);

        ApiResponse<String> ok2 = ApiResponse.success("data", "corr-9");
        assertTrue(ok2.success());
        assertEquals("data", ok2.data());
        assertNull(ok2.error());
        assertEquals("corr-9", ok2.correlationId());
    }

    @Test
    void apiResponseErrorVariants() {
        ApiError err = ApiError.of("E1", "bad", "/v1/z", 400);

        ApiResponse<Object> bad = ApiResponse.error(err);
        assertFalse(bad.success());
        assertNull(bad.data());
        assertSame(err, bad.error());
        assertNull(bad.correlationId());

        ApiResponse<Object> bad2 = ApiResponse.error(err, "corr-err");
        assertFalse(bad2.success());
        assertSame(err, bad2.error());
        assertEquals("corr-err", bad2.correlationId());
    }

    @Test
    void apiResponseSuccessAcceptsNullData() {
        ApiResponse<Object> ok = ApiResponse.success(null);

        assertTrue(ok.success());
        assertNull(ok.data());
        assertNull(ok.error());
    }
}
