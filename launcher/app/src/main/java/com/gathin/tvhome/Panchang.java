package com.gathin.tvhome;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The lunar day (tithi) for this fork's day cards (DayCards), computed on the TV: the moon's and the sun's ecliptic
 * longitudes from Meeus, "Astronomical Algorithms" (2nd ed.), chapter 47 (the main periodic terms of table 47.A) and
 * chapter 25, and the tithi as their elongation in 12-degree steps. The ayanamsa cancels in the elongation, so no
 * sidereal zodiac is needed for tithis. Accurate to a few minutes at a tithi's boundary, which is checked against
 * published 2026 Pradosham dates in PanchangTest. Pure maths, no Android types.
 */
final class Panchang {
    private Panchang() {}

    /** TT minus UT in seconds, about right for the 2020s. */
    private static final double DELTA_T = 69.5;

    /** {D, M, M', F, coefficient of sin in 1e-6 degrees}, Meeus table 47.A. */
    private static final int[][] MOON = {
            {0, 0, 1, 0, 6288774}, {2, 0, -1, 0, 1274027}, {2, 0, 0, 0, 658314}, {0, 0, 2, 0, 213618},
            {0, 1, 0, 0, -185116}, {0, 0, 0, 2, -114332}, {2, 0, -2, 0, 58793}, {2, -1, -1, 0, 57066},
            {2, 0, 1, 0, 53322}, {2, -1, 0, 0, 45758}, {0, 1, -1, 0, -40923}, {1, 0, 0, 0, -34720},
            {0, 1, 1, 0, -30383}, {2, 0, 0, -2, 15327}, {0, 0, 1, 2, -12528}, {0, 0, 1, -2, 10980},
            {4, 0, -1, 0, 10675}, {0, 0, 3, 0, 10034}, {4, 0, -2, 0, 8548}, {2, 1, -1, 0, -7888},
            {2, 1, 0, 0, -6766}, {1, 0, -1, 0, -5163}, {1, 1, 0, 0, 4987}, {2, -1, 1, 0, 4036},
            {2, 0, 2, 0, 3994}, {4, 0, 0, 0, 3861}, {2, 0, -3, 0, 3665}, {0, 1, -2, 0, -2689},
            {2, 0, -1, 2, -2602}, {2, -1, -2, 0, 2390}, {1, 0, 1, 0, -2348}, {2, -2, 0, 0, 2236},
            {0, 1, 2, 0, -2120}, {0, 2, 0, 0, -2069}, {2, -2, -1, 0, 2048}, {2, 0, 1, -2, -1773},
            {2, 0, 0, 2, -1595}, {4, -1, -1, 0, 1215}, {0, 0, 2, 2, -1110}, {3, 0, -1, 0, -892},
            {2, 1, 1, 0, -810}, {4, -1, -2, 0, 759}, {0, 2, -1, 0, -713}, {2, 2, -1, 0, -700},
            {2, 1, -2, 0, 691}, {2, -1, 0, -2, 596}, {4, 0, 1, 0, 549}, {0, 0, 4, 0, 537},
            {4, -1, 0, 0, 520}, {1, 0, -2, 0, -487}, {2, 1, 0, -2, -399}, {0, 0, 2, -2, -381},
            {1, 1, 1, 0, 351}, {3, 0, -2, 0, -340}, {4, 0, -3, 0, 330}, {2, -1, 2, 0, 327},
            {0, 2, 1, 0, -323}, {1, 1, -1, 0, 299}, {2, 0, 3, 0, 294},
    };

    /** Julian centuries of TT since J2000.0 for an instant in UTC milliseconds. */
    static double centuries(long utcMillis) {
        double jd = utcMillis / 86_400_000.0 + 2440587.5 + DELTA_T / 86400.0;
        return (jd - 2451545.0) / 36525.0;
    }

    /** The moon's geometric ecliptic longitude in degrees (mean equinox of date), Meeus 47. */
    static double moonLongitude(double t) {
        double l = 218.3164477 + 481267.88123421 * t - 0.0015786 * t * t + t * t * t / 538841 - t * t * t * t / 65194000;
        double d = 297.8501921 + 445267.1114034 * t - 0.0018819 * t * t + t * t * t / 545868 - t * t * t * t / 113065000;
        double m = 357.5291092 + 35999.0502909 * t - 0.0001536 * t * t + t * t * t / 24490000;
        double mp = 134.9633964 + 477198.8675055 * t + 0.0087414 * t * t + t * t * t / 69699 - t * t * t * t / 14712000;
        double f = 93.2720950 + 483202.0175233 * t - 0.0036539 * t * t - t * t * t / 3526000 + t * t * t * t / 863310000;
        double e = 1 - 0.002516 * t - 0.0000074 * t * t;
        double sum = 0;
        for (int[] k : MOON) {
            double arg = Math.toRadians(k[0] * d + k[1] * m + k[2] * mp + k[3] * f);
            double amp = k[4];
            if (Math.abs(k[1]) == 1) amp *= e;
            else if (Math.abs(k[1]) == 2) amp *= e * e;
            sum += amp * Math.sin(arg);
        }
        double a1 = 119.75 + 131.849 * t, a2 = 53.09 + 479264.290 * t;
        sum += 3958 * Math.sin(Math.toRadians(a1)) + 1962 * Math.sin(Math.toRadians(l - f)) + 318 * Math.sin(Math.toRadians(a2));
        return norm(l + sum / 1e6);
    }

    /** The sun's apparent ecliptic longitude in degrees, Meeus 25 (low precision, about 0.01 degree). */
    static double sunLongitude(double t) {
        double l0 = 280.46646 + 36000.76983 * t + 0.0003032 * t * t;
        double m = Math.toRadians(357.52911 + 35999.05029 * t - 0.0001537 * t * t);
        double c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * Math.sin(m) + (0.019993 - 0.000101 * t) * Math.sin(2 * m)
                + 0.000289 * Math.sin(3 * m);
        double omega = Math.toRadians(125.04 - 1934.136 * t);
        return norm(l0 + c - 0.00569 - 0.00478 * Math.sin(omega));
    }

    /** Tithi 1..30 at this instant: 1..15 the waxing fortnight (15 Pournami), 16..30 the waning (30 Amavasai). */
    static int tithi(long utcMillis) {
        double t = centuries(utcMillis);
        double elongation = norm(moonLongitude(t) - sunLongitude(t));
        return (int) (elongation / 12.0) + 1;
    }

    /** The tithi at local sunset (or 18:00 where the sun does not set) on this date at this place. */
    static int tithiAtSunset(LocalDate date, double latitude, double longitude, ZoneId zone) {
        return tithiAt(date, zone, sunEvent(date, latitude, longitude, zone, 1, 18 * 60));
    }

    /** The tithi at local sunrise (or 06:00). */
    static int tithiAtSunrise(LocalDate date, double latitude, double longitude, ZoneId zone) {
        return tithiAt(date, zone, sunEvent(date, latitude, longitude, zone, 0, 6 * 60));
    }

    /** The tithi at a local minute of the day (may be past 24:00 for the night after). */
    static int tithiAt(LocalDate date, ZoneId zone, int minuteOfDay) {
        return tithi(date.atStartOfDay(zone).plusMinutes(minuteOfDay).toInstant().toEpochMilli());
    }

    private static int sunEvent(LocalDate date, double lat, double lon, ZoneId zone, int which, int fallback) {
        int[] s = Sun.riseAndSet(date, lat, lon, zone);
        return s == null ? fallback : s[which];
    }

    private static double norm(double deg) {
        double r = deg % 360.0;
        return r < 0 ? r + 360.0 : r;
    }
}
