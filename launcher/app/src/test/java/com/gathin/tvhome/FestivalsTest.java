package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.util.List;

import org.junit.Test;

public class FestivalsTest {
    private static final String ICS = String.join("\r\n",
            "BEGIN:VCALENDAR",
            "BEGIN:VEVENT", "DTSTART;VALUE=DATE:20260114", "SUMMARY:Pongal", "END:VEVENT",
            "BEGIN:VEVENT", "DTSTART;VALUE=DATE:20261020", "SUMMARY:Dussehra", "END:VEVENT",
            "BEGIN:VEVENT", "DTSTART;VALUE=DATE:20260415", "SUMMARY:Bahag Bihu (Assam)", "END:VEVENT",
            "BEGIN:VEVENT", "DTSTART;VALUE=DATE:20260914", "SUMMARY:Ganesh Chatur", " thi", "END:VEVENT",
            "END:VCALENDAR");

    private static String keys(List<DayCards.Occasion> o) {
        StringBuilder s = new StringBuilder();
        for (DayCards.Occasion x : o) s.append(s.length() == 0 ? "" : " ").append(x.key);
        return s.toString();
    }

    @Test public void readsAllDayEventsWithFoldedLines() {
        List<String[]> e = Festivals.parseIcs(ICS);
        assertEquals(4, e.size());
        assertEquals("2026-09-14", e.get(3)[0]);
        assertEquals("Ganesh Chaturthi", e.get(3)[1]);
    }

    @Test public void knownFestivalsAndDerivedTamilDays() {
        List<String[]> e = Festivals.parseIcs(ICS);
        assertEquals("bhogi", keys(Festivals.on(LocalDate.of(2026, 1, 13), e)));
        assertEquals("pongal", keys(Festivals.on(LocalDate.of(2026, 1, 14), e)));
        assertEquals("mattupongal", keys(Festivals.on(LocalDate.of(2026, 1, 15), e)));
        assertEquals("kaanum", keys(Festivals.on(LocalDate.of(2026, 1, 16), e)));
        assertEquals("ayudha", keys(Festivals.on(LocalDate.of(2026, 10, 19), e)));
        assertEquals("vijayadasami", keys(Festivals.on(LocalDate.of(2026, 10, 20), e)));
        assertEquals("vinayagar", keys(Festivals.on(LocalDate.of(2026, 9, 14), e)));
        assertEquals("", keys(Festivals.on(LocalDate.of(2026, 4, 15), e)));   // regional, not on the list
        assertEquals("Vinayagar Chathurthi", Festivals.on(LocalDate.of(2026, 9, 14), e).get(0).name);
    }
}
