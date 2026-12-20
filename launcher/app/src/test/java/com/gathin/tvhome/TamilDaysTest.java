package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** day_outlook's Tamil days, for Chennai, against published calendars (see each test). */
public class TamilDaysTest {
    private static final double LAT = 13.08, LON = 80.27;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static LocalDate day(String d) { return LocalDate.parse(d); }

    private static String tamil(String d) { return TamilDays.date(day(d), LAT, LON, IST); }

    private static List<String> keys(List<DayCards.Occasion> of) {
        List<String> out = new ArrayList<>();
        for (DayCards.Occasion o : of) out.add(o.key);
        return out;
    }

    private static List<String> great(String d) { return keys(TamilDays.great(day(d), LAT, LON, IST)); }

    private static List<String> regular(String d) { return keys(TamilDays.regular(day(d), LAT, LON, IST)); }

    /** ishvaram.com/tamil-calendar, December 2026. */
    @Test public void tamilDates() {
        assertEquals("5 Margazhi", tamil("2026-12-20"));
        assertEquals("9 Margazhi", tamil("2026-12-24"));
        assertEquals("30 Margazhi", tamil("2027-01-14"));
        assertEquals("1 Thai", tamil("2027-01-15"));
    }

    private static String tithi(String d) { return TamilDays.tithi(day(d), LAT, LON, IST); }

    /** The same calendar's tithis, except that the full and new moon are named on the day they are kept. */
    @Test public void tithis() {
        assertEquals("Navami", tithi("2026-12-18"));
        assertEquals("Ekadasi", tithi("2026-12-20"));
        assertEquals("Pournami", tithi("2026-12-23"));
        assertEquals("Ashtami", tithi("2026-12-31"));
        assertEquals("Amavasai", tithi("2027-01-07"));
        assertEquals("Theipirai Ashtami", TamilDays.tithiAndStar(day("2026-12-31"), LAT, LON, IST).split(" · ")[0]);
    }

    /** drikpanchang.com/tamil/tamil-calendar.html, 2026 and 2027. */
    @Test public void greatDays() {
        assertTrue(great("2026-12-20").contains("vaikunta"));
        assertTrue(great("2026-12-24").contains("arudra"));
        assertFalse(great("2026-12-21").contains("vaikunta"));
        assertFalse(great("2026-12-25").contains("arudra"));
    }

    /** One Karthigai viratham a month or so: 13 in each year, none two days running. */
    @Test public void karthigaiAndSashtiComeMonthly() {
        for (int year : new int[]{2026, 2027}) {
            int karthigai = 0, sashti = 0;
            LocalDate lastK = null, lastS = null;
            for (LocalDate d = LocalDate.of(year, 1, 1); d.getYear() == year; d = d.plusDays(1)) {
                if (TamilDays.isKarthigai(d, IST)) {
                    if (lastK != null) assertTrue(d.toString(), d.toEpochDay() - lastK.toEpochDay() >= 26);
                    lastK = d;
                    karthigai++;
                }
                if (TamilDays.isSashti(d, LAT, LON, IST)) {
                    if (lastS != null) assertTrue(d.toString(), d.toEpochDay() - lastS.toEpochDay() >= 28);
                    lastS = d;
                    sashti++;
                }
            }
            assertEquals(13, karthigai);
            assertEquals(12, sashti);
        }
    }

    /** Months where the star or tithi is over before the usual hour and starts after the last one. */
    @Test public void shortOnesAreNotMissed() {
        assertTrue(TamilDays.isKarthigai(day("2026-08-07"), IST));
        assertTrue(TamilDays.isSashti(day("2026-03-24"), LAT, LON, IST));
    }

    @Test public void fridaysOfThai() {
        assertTrue(regular("2027-01-15").contains("thaivelli"));
        assertFalse(regular("2027-01-16").contains("thaivelli"));
    }

    @Test public void theGreatDayCoversTheMonthlyOne() {
        List<DayCards.Occasion> vaikunta = Collections.singletonList(new DayCards.Occasion("vaikunta", "", "", ""));
        assertTrue(TamilDays.covered("ekadasi", vaikunta));
        assertTrue(TamilDays.covered("vaikunta", vaikunta));
        assertFalse(TamilDays.covered("pradosham", vaikunta));
    }

    @Test public void birthdays() {
        String[] entries = {"02-29|Leap", "06-07|Asha", "06-07| Ravi ", "6-8|Short", "06-09|", "nonsense"};
        List<DayCards.Occasion> found = DayCards.birthdays(day("2031-06-07"), entries);
        assertEquals(2, found.size());
        assertEquals("Asha\u2019s birthday", found.get(0).name);
        assertEquals("Happy birthday, Ravi!", found.get(1).wish);
        for (String none : Arrays.asList("2031-06-06", "2031-06-08", "2031-06-09")) {
            assertTrue(none, DayCards.birthdays(day(none), entries).isEmpty());
        }
    }
}
