package id.payu.gateway.domain.vo;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization of the {@link TimeWindow} record (loop 91).
 * Dormant-class pinning: the type has zero production consumers
 * (only a stray import in PartnerRateLimitService) — ticketed
 * TIMEWINDOW-UNUSED-001. Null-argument NPEs are pinned type-only
 * (TIMEWINDOW-NULL-ARG-001): the compact constructor guards nulls
 * explicitly, contains()/of() do not.
 */
class TimeWindowTest {

    private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant END = Instant.parse("2026-01-01T11:00:00Z");

    @Test
    void constructorRejectsNullsWithExactMessages() {
        var nullStart = assertThrows(IllegalArgumentException.class,
                () -> new TimeWindow(null, END));
        assertEquals("Start and end times cannot be null", nullStart.getMessage());

        var nullEnd = assertThrows(IllegalArgumentException.class,
                () -> new TimeWindow(START, null));
        assertEquals("Start and end times cannot be null", nullEnd.getMessage());
    }

    @Test
    void constructorRejectsEndBeforeStartExactMessage() {
        var ex = assertThrows(IllegalArgumentException.class,
                () -> new TimeWindow(END, START));
        assertEquals("End time cannot be before start time", ex.getMessage());
    }

    @Test
    void equalInstantsAllowedWithZeroDuration() {
        TimeWindow window = new TimeWindow(START, START);

        assertEquals(Duration.ZERO, window.duration());
        assertEquals(0, window.toSeconds());
        assertTrue(window.contains(START));
    }

    @Test
    void containsIsInclusiveBothEnds() {
        TimeWindow window = new TimeWindow(START, END);

        assertTrue(window.contains(START));
        assertTrue(window.contains(END));
        assertTrue(window.contains(Instant.parse("2026-01-01T10:30:00Z")));
        assertFalse(window.contains(START.minusMillis(1)));
        assertFalse(window.contains(END.plusMillis(1)));
    }

    @Test
    void containsNullThrowsNullPointerTypeOnly() {
        TimeWindow window = new TimeWindow(START, END);

        assertThrows(NullPointerException.class, () -> window.contains(null));
    }

    @Test
    void durationAndToSecondsExact() {
        TimeWindow window = new TimeWindow(START, END);

        assertEquals(Duration.ofHours(1), window.duration());
        assertEquals(3600, window.toSeconds());
        assertEquals(START, window.start());
        assertEquals(END, window.end());
    }

    @Test
    void ofBracketsNowWithExactDuration() {
        Instant before = Instant.now();
        TimeWindow window = TimeWindow.of(Duration.ofMinutes(5));
        Instant after = Instant.now();

        assertEquals(Duration.ofMinutes(5), window.duration());
        assertEquals(300, window.toSeconds());
        assertTrue(!window.start().isBefore(before.minus(Duration.ofMinutes(5))));
        assertTrue(!window.start().isAfter(after.minus(Duration.ofMinutes(5))));
        assertTrue(!window.end().isBefore(before) && !window.end().isAfter(after));
    }

    @Test
    void factoryDelegatesProduceExactDurations() {
        assertEquals(Duration.ofMinutes(15), TimeWindow.ofMinutes(15).duration());
        assertEquals(Duration.ofHours(2), TimeWindow.ofHours(2).duration());
        assertEquals(Duration.ofDays(1), TimeWindow.ofDays(1).duration());
        assertEquals(Duration.ZERO, TimeWindow.of(Duration.ZERO).duration());
    }

    @Test
    void negativeDurationRejectedViaConstructor() {
        assertThrows(IllegalArgumentException.class,
                () -> TimeWindow.of(Duration.ofMinutes(-1)));
    }

    @Test
    void ofNullDurationThrowsNullPointerTypeOnly() {
        assertThrows(NullPointerException.class, () -> TimeWindow.of(null));
    }
}
