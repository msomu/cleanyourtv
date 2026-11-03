package com.gathin.tvhome;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Trading sessions for the strip's live dots: NSE Monday to Friday 09:15-15:30 India time, NYSE Monday to Friday
 * 09:30-16:00 New York time (daylight saving included by the zone). Exchange holidays are not listed here: on one,
 * the quote stops moving and Quote.live sees it as stale. Pure, unit-tested in MarketHoursTest.
 */
final class MarketHours {
    private MarketHours() {}

    static boolean nseOpen(long utcMillis) {
        return open(utcMillis, ZoneId.of("Asia/Kolkata"), LocalTime.of(9, 15), LocalTime.of(15, 30));
    }

    static boolean nyseOpen(long utcMillis) {
        return open(utcMillis, ZoneId.of("America/New_York"), LocalTime.of(9, 30), LocalTime.of(16, 0));
    }

    private static boolean open(long utcMillis, ZoneId zone, LocalTime from, LocalTime to) {
        ZonedDateTime t = Instant.ofEpochMilli(utcMillis).atZone(zone);
        if (t.getDayOfWeek() == DayOfWeek.SATURDAY || t.getDayOfWeek() == DayOfWeek.SUNDAY) return false;
        LocalTime l = t.toLocalTime();
        return !l.isBefore(from) && l.isBefore(to);
    }

    /** CNBC's last_time ("2026-11-03T14:59:38.000+0500") in UTC milliseconds, or 0 (a bare date, or nothing). */
    static long parseCnbcTime(String s) {
        if (s == null || s.length() < 19) return 0;
        try {
            return OffsetDateTime.parse(s, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ")).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
