package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.Test;

public class MorningSongTest {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final long MIN = 60_000L;

    private static long ist(String time) { return Instant.parse("2026-11-04T" + time + "+05:30").toEpochMilli(); }

    @Test public void window() {
        assertEquals(false, MorningSong.inWindow(ist("05:59:00"), IST));
        assertEquals(true, MorningSong.inWindow(ist("06:00:00"), IST));
        assertEquals(true, MorningSong.inWindow(ist("09:59:00"), IST));
        assertEquals(false, MorningSong.inWindow(ist("10:00:00"), IST));
    }

    @Test public void somethingElseWatchedForMoreThanFifteenMinutes() {
        long left = ist("07:00:00");
        assertEquals(true, MorningSong.shouldDismiss(left, left + 16 * MIN, 0, IST));
        assertEquals(false, MorningSong.shouldDismiss(left, left + 10 * MIN, 0, IST));      // a short visit
        assertEquals(false, MorningSong.shouldDismiss(left, left + 40 * MIN, left + 5 * MIN, IST));   // TV went off
        assertEquals(false, MorningSong.shouldDismiss(ist("05:30:00"), ist("06:30:00"), 0, IST));     // left before 6
    }
}
