package com.gathin.tvhome;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * This fork's day cards: what today is in the Tamil calendar, for the screensaver's card and Home's note. The lunar
 * observances come from Panchang's tithi at the times the calendars use; festivals with fixed or published dates
 * come from Festivals. Plain Java, unit-tested in PanchangTest and DayCardsTest.
 */
final class DayCards {
    private DayCards() {}

    /** One observance: its key, the name to show, the wish, and the Wikipedia article whose picture it shows. */
    static final class Occasion {
        final String key, name, wish, wiki;

        Occasion(String key, String name, String wish, String wiki) {
            this.key = key;
            this.name = name;
            this.wish = wish;
            this.wiki = wiki;
        }
    }

    /** For checking the cards on the TV: am start -n com.gathin.tvhome/.MainActivity --es fork_day 2026-11-06 (or today). */
    static volatile LocalDate overrideDay;

    private static LocalDate cachedDay;
    private static long cachedCalendar = -1;
    private static List<Day> cached;

    /** One day of the outlook: its date, the Tamil date and tithi line (empty without a place), and its occasions. */
    static final class Day {
        final LocalDate date;
        final String tamilDate, tithi, detail;
        final List<Occasion> occasions;

        Day(LocalDate date, String tamilDate, String tithi, String detail, List<Occasion> occasions) {
            this.date = date;
            this.tamilDate = tamilDate;
            this.tithi = tithi;
            this.detail = detail;
            this.occasions = occasions;
        }
    }

    /** Everything today is, festivals first: the cached festival calendar, then the computed lunar days. */
    static List<Occasion> today(android.content.Context c) {
        return outlook(c).get(0).occasions;
    }

    /** Today, and with day_outlook tomorrow and the day after too. */
    static synchronized List<Day> outlook(android.content.Context c) {
        LocalDate d = overrideDay != null ? overrideDay : LocalDate.now();
        long calendar = new java.io.File(c.getFilesDir(), "festivals.ics").lastModified();
        if (d.equals(cachedDay) && calendar == cachedCalendar && cached != null) return cached;
        boolean three = c.getResources().getBoolean(R.bool.day_outlook);
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < (three ? 3 : 1); i++) days.add(three ? full(c, d.plusDays(i)) : new Day(d, "", "", "", plain(c, d)));
        String[] birthdays = c.getResources().getStringArray(R.array.birthdays);
        for (Day day : days) day.occasions.addAll(0, birthdays(day.date, birthdays));
        cachedDay = d;
        cachedCalendar = calendar;
        cached = days;
        return days;
    }

    /** The "MM-DD|Name" entries that fall on this day; a malformed one is ignored. */
    static List<Occasion> birthdays(LocalDate d, String[] entries) {
        List<Occasion> out = new ArrayList<>();
        String day = String.format(java.util.Locale.ROOT, "%02d-%02d|", d.getMonthValue(), d.getDayOfMonth());
        for (String e : entries) {
            if (!e.startsWith(day) || e.length() == day.length()) continue;
            String name = e.substring(day.length()).trim();
            out.add(new Occasion("birthday", name + "\u2019s birthday", "Happy birthday, " + name + "!", "Toy_balloon"));
        }
        return out;
    }

    /** day_outlook: festivals and the great Tamil days, then the monthly and weekly ones they do not already cover. */
    private static Day full(android.content.Context c, LocalDate d) {
        List<Occasion> out = new ArrayList<>(Festivals.today(c, d));
        try {
            double lat = Double.parseDouble(c.getString(R.string.latitude).trim());
            double lon = Double.parseDouble(c.getString(R.string.longitude).trim());
            ZoneId zone = ZoneId.systemDefault();
            // Chithirai 1 is computed; the calendar's comes from Vishu, which can be a day later.
            out.removeIf(o -> o.key.equals("puthandu"));
            List<Occasion> more = new ArrayList<>(TamilDays.great(d, lat, lon, zone));
            more.addAll(lunar(d, lat, lon, zone));
            more.addAll(TamilDays.regular(d, lat, lon, zone));
            for (Occasion o : more) if (!TamilDays.covered(o.key, out)) out.add(o);
            return new Day(d, TamilDays.date(d, lat, lon, zone), TamilDays.tithi(d, lat, lon, zone),
                    TamilDays.tithiAndStar(d, lat, lon, zone), out);
        } catch (RuntimeException noPlace) {
            return new Day(d, "", "", "", out);
        }
    }

    private static List<Occasion> plain(android.content.Context c, LocalDate d) {
        List<Occasion> out = new ArrayList<>(Festivals.today(c, d));
        try {
            double lat = Double.parseDouble(c.getString(R.string.latitude).trim());
            double lon = Double.parseDouble(c.getString(R.string.longitude).trim());
            for (Occasion o : lunar(d, lat, lon, ZoneId.systemDefault())) {
                boolean dup = false;   // Maha Shivaratri from the calendar already covers that night's Shivaratri
                for (Occasion f : out) if (f.key.equals("mahashivaratri") && o.key.equals("shivaratri")) dup = true;
                if (!dup) out.add(o);
            }
        } catch (RuntimeException ignored) {
            // no place configured: festivals only
        }
        return out;
    }

    /** Pradosham: Trayodashi in force at sunset; when it spans two sunsets, the first day. */
    static boolean isPradosham(LocalDate d, double lat, double lon, ZoneId zone) {
        int t = Panchang.tithiAtSunset(d, lat, lon, zone);
        if (t != 13 && t != 28) return false;
        return Panchang.tithiAtSunset(d.minusDays(1), lat, lon, zone) != t;
    }

    /** Ekadasi: the eleventh tithi at sunrise. */
    static boolean isEkadasi(LocalDate d, double lat, double lon, ZoneId zone) {
        int t = Panchang.tithiAtSunrise(d, lat, lon, zone);
        return (t == 11 || t == 26) && Panchang.tithiAtSunrise(d.minusDays(1), lat, lon, zone) != t;
    }

    /**
     * Pournami: the full-moon tithi at sunset (the later day when it covers two); in a month where it covers no
     * sunset at all, the day it covers sunrise.
     * Matches every 2026 date of thirukanitham.com, whose tithi times agree with the astronomical full moons.
     */
    static boolean isPournami(LocalDate d, double lat, double lon, ZoneId zone) {
        int set = Panchang.tithiAtSunset(d, lat, lon, zone);
        // A tithi can last over a day and cover two sunsets: then the second day, which also has it at sunrise.
        if (set == 15) return Panchang.tithiAtSunset(d.plusDays(1), lat, lon, zone) != 15;
        return Panchang.tithiAtSunset(d.minusDays(1), lat, lon, zone) != 15
                && Panchang.tithiAtSunrise(d, lat, lon, zone) == 15;
    }

    /** Amavasai: the new-moon tithi in the afternoon (13:00), when it is observed. */
    static boolean isAmavasai(LocalDate d, ZoneId zone) {
        return Panchang.tithiAt(d, zone, 13 * 60) == 30 && Panchang.tithiAt(d.minusDays(1), zone, 13 * 60) != 30;
    }

    /** Masa Shivaratri: Krishna Chaturdashi at midnight (Nishita). */
    static boolean isShivaratri(LocalDate d, ZoneId zone) {
        return Panchang.tithiAt(d, zone, 24 * 60) == 29 && Panchang.tithiAt(d.minusDays(1), zone, 24 * 60) != 29;
    }

    /** Sankatahara Chathurthi: Krishna Chaturthi at moonrise, about two and a half hours after sunset. */
    static boolean isSankatahara(LocalDate d, double lat, double lon, ZoneId zone) {
        int[] s = Sun.riseAndSet(d, lat, lon, zone);
        int at = (s == null ? 18 * 60 : s[1]) + 150;
        int[] p = Sun.riseAndSet(d.minusDays(1), lat, lon, zone);
        int before = (p == null ? 18 * 60 : p[1]) + 150;
        return Panchang.tithiAt(d, zone, at) == 19 && Panchang.tithiAt(d.minusDays(1), zone, before) != 19;
    }

    /** Today's lunar observances, most important first. */
    static List<Occasion> lunar(LocalDate d, double lat, double lon, ZoneId zone) {
        List<Occasion> out = new ArrayList<>();
        if (isShivaratri(d, zone)) out.add(new Occasion("shivaratri", "Masa Shivaratri", "Om Namah Shivaya", "Shiva"));
        if (isPradosham(d, lat, lon, zone)) {
            String name = d.getDayOfWeek() == java.time.DayOfWeek.SATURDAY ? "Sani Pradosham"
                    : d.getDayOfWeek() == java.time.DayOfWeek.MONDAY ? "Soma Pradosham" : "Pradosham";
            out.add(new Occasion("pradosham", name, "Om Namah Shivaya", "Shiva"));
        }
        if (isPournami(d, lat, lon, zone)) out.add(new Occasion("pournami", "Pournami", "A blessed full-moon day", "Full_moon"));
        if (isAmavasai(d, zone)) out.add(new Occasion("amavasai", "Amavasai", "Remembering our ancestors today", "Diya_(lamp)"));
        if (isEkadasi(d, lat, lon, zone)) out.add(new Occasion("ekadasi", "Ekadasi", "Om Namo Narayanaya", "Vishnu"));
        if (isSankatahara(d, lat, lon, zone)) {
            out.add(new Occasion("sankatahara", "Sankatahara Chathurthi", "May Vinayagar remove every obstacle",
                    "Ganesha"));
        }
        return out;
    }
}
