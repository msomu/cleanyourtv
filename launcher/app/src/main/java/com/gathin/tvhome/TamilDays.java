package com.gathin.tvhome;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * This fork's day_outlook: the Tamil solar date, the star (nakshatra) and tithi of any day, and the Tamil days that
 * follow from them (Vaikunta Ekadasi, Thai Poosam, Karthigai, Sashti, Aadi Velli and so on), computed on the TV for
 * config.xml latitude/longitude. The sidereal zodiac uses the Lahiri ayanamsa. Plain Java, no Android types.
 */
final class TamilDays {
    private TamilDays() {}

    static final int CHITHIRAI = 0, VAIKASI = 1, AADI = 3, AVANI = 4, PURATTASI = 5, AIPPASI = 6, KARTHIGAI = 7,
            MARGAZHI = 8, THAI = 9, MASI = 10, PANGUNI = 11;
    private static final String[] MONTHS = {"Chithirai", "Vaikasi", "Aani", "Aadi", "Avani", "Purattasi", "Aippasi",
            "Karthigai", "Margazhi", "Thai", "Masi", "Panguni"};
    private static final String[] STARS = {"Aswini", "Bharani", "Karthigai", "Rohini", "Mirugasirisham", "Thiruvathirai",
            "Punarpoosam", "Poosam", "Ayilyam", "Magam", "Pooram", "Uthiram", "Hastham", "Chithirai", "Swathi", "Visakam",
            "Anusham", "Kettai", "Moolam", "Pooradam", "Uthiradam", "Thiruvonam", "Avittam", "Sadayam", "Poorattathi",
            "Uthirattathi", "Revathi"};
    private static final String[] TITHIS = {"Prathamai", "Dwitiyai", "Tritiyai", "Chathurthi", "Panchami", "Sashti",
            "Saptami", "Ashtami", "Navami", "Dasami", "Ekadasi", "Dwadasi", "Trayodasi", "Chaturdasi"};

    /**
     * Published Chennai dates (drikpanchang.com) for the star festivals: where a star spans two days, calendars settle
     * the day by tradition, and no one time of day gives them all. Years not here are computed, within a day.
     */
    private static final int PUBLISHED_FROM = 2026, PUBLISHED_TO = 2027;
    private static final java.util.Map<String, List<String>> PUBLISHED = new java.util.HashMap<>();

    static {
        PUBLISHED.put("arudra", java.util.Arrays.asList("2026-01-03", "2026-12-24"));
        PUBLISHED.put("poosam", java.util.Arrays.asList("2026-02-01", "2027-01-22"));
        PUBLISHED.put("magam", java.util.Arrays.asList("2026-03-03", "2027-02-20"));
        PUBLISHED.put("uthiram", java.util.Arrays.asList("2026-04-01", "2027-03-22"));
        PUBLISHED.put("visakam", java.util.Arrays.asList("2026-05-30", "2027-05-20"));
        PUBLISHED.put("deepam", java.util.Arrays.asList("2026-11-24", "2027-12-11"));
        PUBLISHED.put("pooram", java.util.Arrays.asList("2026-08-14", "2027-08-05"));
        PUBLISHED.put("akshaya", java.util.Arrays.asList("2026-04-19", "2027-05-09"));
    }

    private static boolean falls(String key, LocalDate d, boolean computed) {
        if (d.getYear() < PUBLISHED_FROM || d.getYear() > PUBLISHED_TO) return computed;
        return PUBLISHED.get(key).contains(d.toString());
    }

    private static double sidereal(double tropical, double t) {
        double r = (tropical - (23.85306 + 1.39722 * t + 0.00031 * t * t)) % 360.0;
        return r < 0 ? r + 360.0 : r;
    }

    private static double centuriesAt(LocalDate d, ZoneId zone, int minute) {
        return Panchang.centuries(d.atStartOfDay(zone).plusMinutes(minute).toInstant().toEpochMilli());
    }

    private static int sun(LocalDate d, double lat, double lon, ZoneId zone, int which) {
        int[] s = Sun.riseAndSet(d, lat, lon, zone);
        return s == null ? (which == 0 ? 6 : 18) * 60 : s[which];
    }

    /** Tamil month 0..11 (Chithirai first): the sign the sun is in at sunset, so a later entry starts the next day. */
    static int month(LocalDate d, double lat, double lon, ZoneId zone) {
        double t = centuriesAt(d, zone, sun(d, lat, lon, zone, 1));
        return (int) (sidereal(Panchang.sunLongitude(t), t) / 30.0);
    }

    /** Day of the Tamil month, from 1. */
    static int dayOfMonth(LocalDate d, double lat, double lon, ZoneId zone) {
        int m = month(d, lat, lon, zone), n = 1;
        while (n < 33 && month(d.minusDays(n), lat, lon, zone) == m) n++;
        return n;
    }

    /** The star 1..27 (Aswini first) at a local minute of the day. */
    static int star(LocalDate d, ZoneId zone, int minute) {
        double t = centuriesAt(d, zone, minute);
        return (int) (sidereal(Panchang.moonLongitude(t), t) / (360.0 / 27)) + 1;
    }

    static int starAtSunrise(LocalDate d, double lat, double lon, ZoneId zone) {
        return star(d, zone, sun(d, lat, lon, zone, 0));
    }

    /** "5 Margazhi", for the line every day has. */
    static String date(LocalDate d, double lat, double lon, ZoneId zone) {
        return dayOfMonth(d, lat, lon, zone) + " " + MONTHS[month(d, lat, lon, zone)];
    }

    /**
     * "Ekadasi", "Ashtami", "Amavasai": the tithi at sunrise, as daily calendars name the day; the full and new moon
     * on the day they are kept, so the line never disagrees with that day's occasion.
     */
    static String tithi(LocalDate d, double lat, double lon, ZoneId zone) {
        if (DayCards.isPournami(d, lat, lon, zone)) return "Pournami";
        if (DayCards.isAmavasai(d, zone)) return "Amavasai";
        int t = Panchang.tithiAtSunrise(d, lat, lon, zone);
        return t == 15 ? "Pournami" : t == 30 ? "Amavasai" : TITHIS[(t - 1) % 15];
    }

    /** "Valarpirai Ekadasi · Aswini": the tithi with its half of the month, and the star at sunrise. */
    static String tithiAndStar(LocalDate d, double lat, double lon, ZoneId zone) {
        String tithi = tithi(d, lat, lon, zone);
        if (!tithi.equals("Pournami") && !tithi.equals("Amavasai")) {
            tithi = (Panchang.tithiAtSunrise(d, lat, lon, zone) < 15 ? "Valarpirai " : "Theipirai ") + tithi;
        }
        return tithi + " · " + STARS[starAtSunrise(d, lat, lon, zone) - 1];
    }

    /** A star's festival near the full moon of its month; of two such sunrises, the first. */
    private static boolean fullMoonStar(LocalDate d, int month, int star, double lat, double lon, ZoneId zone) {
        return nearFullMoonStar(d, month, star, lat, lon, zone) && !nearFullMoonStar(d.minusDays(1), month, star, lat, lon, zone);
    }

    private static boolean nearFullMoonStar(LocalDate d, int month, int star, double lat, double lon, ZoneId zone) {
        int t = Panchang.tithiAtSunrise(d, lat, lon, zone);
        return t >= 13 && t <= 18 && month(d, lat, lon, zone) == month && starAtSunrise(d, lat, lon, zone) == star;
    }

    /** Sashti viratham: the waxing sixth tithi at sunset (of two, the first), or a short one over since the last sunset. */
    static boolean isSashti(LocalDate d, double lat, double lon, ZoneId zone) {
        int now = Panchang.tithiAtSunset(d, lat, lon, zone), before = Panchang.tithiAtSunset(d.minusDays(1), lat, lon, zone);
        return now == 6 && before != 6 || now == 7 && before == 5;
    }

    /** Karthigai viratham: the star Karthigai at 19:00 (of two, the first), or a short one over since the last evening. */
    static boolean isKarthigai(LocalDate d, ZoneId zone) {
        int now = star(d, zone, 19 * 60), before = star(d.minusDays(1), zone, 19 * 60);
        return now == 3 && before != 3 || now == 4 && before == 2;
    }

    private static DayCards.Occasion o(String key, String name, String wish, String wiki) {
        return new DayCards.Occasion(key, name, wish, wiki);
    }

    /** The great Tamil days, each with the monthly observance it stands in for (covers). */
    static List<DayCards.Occasion> great(LocalDate d, double lat, double lon, ZoneId zone) {
        List<DayCards.Occasion> out = new ArrayList<>();
        int m = month(d, lat, lon, zone), n = dayOfMonth(d, lat, lon, zone);
        int rise = Panchang.tithiAtSunrise(d, lat, lon, zone);
        if (m == CHITHIRAI && n == 1) out.add(o("puthandu", "Tamil New Year · Puthandu", "Puthandu Vazhthukkal! Happy Tamil New Year", "Puthandu"));
        if (m == MARGAZHI && rise == 11 && DayCards.isEkadasi(d, lat, lon, zone)) {
            out.add(o("vaikunta", "Vaikunta Ekadasi", "Om Namo Narayanaya", "Vishnu"));
        }
        if (falls("arudra", d, fullMoonStar(d, MARGAZHI, 6, lat, lon, zone))) out.add(o("arudra", "Arudra Darisanam", "Thiruchitrambalam", "Nataraja"));
        if (falls("poosam", d, fullMoonStar(d, THAI, 8, lat, lon, zone))) out.add(o("poosam", "Thai Poosam", "Vetrivel Muruganukku Arohara", "Kartikeya"));
        if (falls("magam", d, fullMoonStar(d, MASI, 10, lat, lon, zone))) out.add(o("magam", "Masi Magam", "A blessed Masi Magam", "Masi_Magam"));
        if (falls("uthiram", d, fullMoonStar(d, PANGUNI, 12, lat, lon, zone))) out.add(o("uthiram", "Panguni Uthiram", "Vetrivel Muruganukku Arohara", "Kartikeya"));
        if (falls("visakam", d, fullMoonStar(d, VAIKASI, 16, lat, lon, zone))) out.add(o("visakam", "Vaikasi Visakam", "Vetrivel Muruganukku Arohara", "Kartikeya"));
        if (falls("deepam", d, fullMoonStar(d, KARTHIGAI, 3, lat, lon, zone))) out.add(o("deepam", "Karthigai Deepam", "Annamalaiyarukku Arohara", "Karthika_Deepam"));
        if (m == AADI && n == 18) out.add(o("perukku", "Aadi Perukku", "Happy Aadi Perukku", "Kaveri"));
        if (falls("pooram", d, m == AADI && rise <= 10 && starAtSunrise(d, lat, lon, zone) == 11)) out.add(o("pooram", "Aadi Pooram", "Andal Thiruvadigale Saranam", "Andal"));
        if (m == AIPPASI && isSashti(d, lat, lon, zone)) out.add(o("samharam", "Soora Samharam", "Vetrivel Muruganukku Arohara", "Kartikeya"));
        if (m == CHITHIRAI && DayCards.isPournami(d, lat, lon, zone)) out.add(o("chitrapournami", "Chitra Pournami", "A blessed full-moon day", "Full_moon"));
        if (DayCards.isAmavasai(d, zone)) {
            if (m == MARGAZHI) out.add(o("hanumath", "Hanumath Jayanthi", "Jai Hanuman", "Hanuman"));
            if (m == THAI) out.add(o("thaiamavasai", "Thai Amavasai", "Remembering our ancestors today", "Diya_(lamp)"));
            if (m == AADI) out.add(o("aadiamavasai", "Aadi Amavasai", "Remembering our ancestors today", "Diya_(lamp)"));
            if (m == PURATTASI) out.add(o("mahalaya", "Mahalaya Amavasai", "Remembering our ancestors today", "Diya_(lamp)"));
        }
        if (falls("akshaya", d, m == CHITHIRAI && Panchang.tithiAt(d, zone, 12 * 60) == 3)) out.add(o("akshaya", "Akshaya Tritiyai", "May all good things grow", "Lakshmi"));
        return out;
    }

    /** The monthly and weekly days, after the great ones. */
    static List<DayCards.Occasion> regular(LocalDate d, double lat, double lon, ZoneId zone) {
        List<DayCards.Occasion> out = new ArrayList<>();
        int m = month(d, lat, lon, zone);
        if (isKarthigai(d, zone)) out.add(o("karthigai", "Karthigai Viratham", "Vetrivel Muruganukku Arohara", "Kartikeya"));
        if (isSashti(d, lat, lon, zone)) out.add(o("sashti", "Sashti Viratham", "Vetrivel Muruganukku Arohara", "Kartikeya"));
        if (d.getDayOfWeek() == DayOfWeek.FRIDAY && m == AADI) out.add(o("aadivelli", "Aadi Velli", "Om Sakthi", "Durga"));
        if (d.getDayOfWeek() == DayOfWeek.FRIDAY && m == THAI) out.add(o("thaivelli", "Thai Velli", "Om Sakthi", "Durga"));
        if (d.getDayOfWeek() == DayOfWeek.SATURDAY && m == PURATTASI) out.add(o("purattasi", "Purattasi Sani", "Govinda Govinda", "Venkateswara"));
        return out;
    }

    /** True when the day's greater card already says this one. */
    static boolean covered(String key, List<DayCards.Occasion> by) {
        for (DayCards.Occasion g : by) {
            String k = g.key;
            if (k.equals(key)) return true;
            if (key.equals("ekadasi") && k.equals("vaikunta")) return true;
            if (key.equals("karthigai") && k.equals("deepam")) return true;
            if (key.equals("sashti") && k.equals("samharam")) return true;
            if (key.equals("pournami") && k.equals("chitrapournami")) return true;
            if (key.equals("shivaratri") && k.equals("mahashivaratri")) return true;
            if (key.equals("amavasai") && (k.equals("thaiamavasai") || k.equals("aadiamavasai") || k.equals("mahalaya"))) return true;
        }
        return false;
    }
}
