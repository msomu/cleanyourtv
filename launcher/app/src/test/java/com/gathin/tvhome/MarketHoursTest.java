package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import java.time.Instant;

import org.junit.Test;

public class MarketHoursTest {
    private static long at(String iso) { return Instant.parse(iso).toEpochMilli(); }

    @Test public void nseSession() {
        assertEquals(true, MarketHours.nseOpen(at("2026-11-03T04:00:00Z")));    // 09:30 IST Tuesday
        assertEquals(false, MarketHours.nseOpen(at("2026-11-03T10:30:00Z")));   // 16:00 IST
        assertEquals(false, MarketHours.nseOpen(at("2026-11-07T05:00:00Z")));   // Saturday
    }

    @Test public void nyseSessionFollowsDaylightSaving() {
        assertEquals(true, MarketHours.nyseOpen(at("2026-11-03T15:00:00Z")));   // 10:00 New York (EST)
        assertEquals(false, MarketHours.nyseOpen(at("2026-11-03T14:00:00Z")));  // 09:00 EST, before the open
        assertEquals(true, MarketHours.nyseOpen(at("2026-07-01T14:00:00Z")));   // 10:00 EDT
    }

    @Test public void cnbcTimes() {
        assertEquals(at("2026-11-03T09:59:38Z"), MarketHours.parseCnbcTime("2026-11-03T14:59:38.000+0500"));
        assertEquals(0, MarketHours.parseCnbcTime("2026-11-02"));
    }

    @Test public void liveNeedsAnOpenSessionAndAFreshQuote() {
        long now = at("2026-11-03T04:00:00Z");
        assertEquals(true, new Feeds.Quote("NIFTY 50", "1", 1, now - 10 * 60 * 1000L).live(now));
        assertEquals(false, new Feeds.Quote("NIFTY 50", "1", 1, now - 3 * 3600 * 1000L).live(now));   // a holiday
        assertEquals(false, new Feeds.Quote("S&P 500", "1", 1, now).live(now));                       // NY is closed
    }
}
