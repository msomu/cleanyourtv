package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import org.junit.Test;

/** 2026 dates checked against published Tamil calendars (see each test), computed for Chennai. */
public class DayCardsTest {
    private static final double LAT = 13.08, LON = 80.27;   // Chennai, the Tamil calendars' reference
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static List<String> in2026(Predicate<LocalDate> rule) {
        List<String> out = new ArrayList<>();
        for (LocalDate d = LocalDate.of(2026, 1, 1); d.getYear() == 2026; d = d.plusDays(1)) if (rule.test(d)) out.add(d.toString());
        return out;
    }

    /** thirukanitham.com/pournami/2026. */
    @Test public void pournami() {
        assertEquals(Arrays.asList("2026-01-03", "2026-02-01", "2026-03-02", "2026-04-01", "2026-05-01", "2026-05-30",
                "2026-06-29", "2026-07-29", "2026-08-27", "2026-09-26", "2026-10-25", "2026-11-24", "2026-12-23"),
                in2026(d -> DayCards.isPournami(d, LAT, LON, IST)));
    }

    /**
     * nivacalendar.in/sankatahara-chaturthi/2026, December aside: its tithi times run hours off there, and by the
     * astronomical times Krishna Chaturthi is up at moonrise on the 26th.
     */
    @Test public void sankatahara() {
        assertEquals(Arrays.asList("2026-01-06", "2026-02-05", "2026-03-06", "2026-04-05", "2026-05-05", "2026-06-04",
                "2026-07-03", "2026-08-02", "2026-08-31", "2026-09-29", "2026-10-29", "2026-11-27", "2026-12-26"),
                in2026(d -> DayCards.isSankatahara(d, LAT, LON, IST)));
    }

    /** Every Amavasai found is on nivacalendar.in/amavasai/2026 (which also lists some evenings before). */
    @Test public void amavasaiIsOnThePublishedList() {
        List<String> published = Arrays.asList("2026-01-18", "2026-02-16", "2026-02-17", "2026-03-18", "2026-04-16",
                "2026-04-17", "2026-05-16", "2026-06-14", "2026-07-13", "2026-07-14", "2026-08-12", "2026-09-10",
                "2026-10-10", "2026-11-08", "2026-12-08");
        List<String> found = in2026(d -> DayCards.isAmavasai(d, IST));
        assertEquals(12, found.size());
        assertTrue(found.toString(), published.containsAll(found));
    }

    /** nivacalendar.in/shivaratri/2026, but for January 16/17 and October 8/9, where calendars differ by a day. */
    @Test public void shivaratri() {
        List<String> found = in2026(d -> DayCards.isShivaratri(d, IST));
        assertTrue(found.containsAll(Arrays.asList("2026-02-15", "2026-03-17", "2026-04-15", "2026-05-15", "2026-06-13",
                "2026-07-12", "2026-08-11", "2026-09-09", "2026-11-07", "2026-12-07")));
        assertEquals(12, found.size());
    }
}
