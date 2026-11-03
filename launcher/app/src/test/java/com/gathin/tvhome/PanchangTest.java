package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class PanchangTest {
    private static final double LAT = 13.08, LON = 80.27;   // Chennai, the Tamil calendars' reference
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    /**
     * 2026 Pradosham dates as published by several Tamil calendars (tamilcalendar.in, thirukanitham.com,
     * nivacalendar.in, dailycalendartamil.com). They agree on all but June 12/13, which is left out.
     */
    private static final List<String> PUBLISHED = Arrays.asList("2026-01-01", "2026-01-16", "2026-01-30", "2026-02-14",
            "2026-03-01", "2026-03-16", "2026-03-30", "2026-04-15", "2026-04-29", "2026-05-14", "2026-05-28",
            "2026-06-27", "2026-07-12", "2026-07-26", "2026-08-10", "2026-08-25", "2026-09-08", "2026-09-24",
            "2026-10-08", "2026-10-23", "2026-11-06", "2026-11-22", "2026-12-06", "2026-12-21");

    @Test public void pradoshamDatesMatchThePublished2026List() {
        List<String> computed = new ArrayList<>();
        for (LocalDate d = LocalDate.of(2026, 1, 1); d.getYear() == 2026; d = d.plusDays(1)) {
            if (d.equals(LocalDate.of(2026, 6, 12)) || d.equals(LocalDate.of(2026, 6, 13))) continue;
            if (DayCards.isPradosham(d, LAT, LON, IST)) computed.add(d.toString());
        }
        assertEquals(PUBLISHED, computed);
    }

    @Test public void knownFullAndNewMoons() {
        // Full moon 2026-01-03 10:03 UTC and new moon 2026-01-18 19:52 UTC (published astronomical times).
        long full = java.time.Instant.parse("2026-01-03T12:00:00Z").toEpochMilli();
        long fresh = java.time.Instant.parse("2026-01-18T22:00:00Z").toEpochMilli();
        assertEquals(16, Panchang.tithi(full));    // just past full moon: the waning fortnight's first tithi
        assertEquals(1, Panchang.tithi(fresh));    // just past new moon: the waxing fortnight's first tithi
    }
}
