package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * This fork's scheduled cards, first in the Continue watching row while their window is open:
 * <ul>
 * <li>the morning song (config.xml morning_song_*), 06:00-10:00: it goes for the rest of the day once played (opened
 * from the card, or seen in YouTube's own Watch Next row this morning), or once something else has been watched for
 * more than AWAY minutes that morning: Home away that long, the TV neither off nor dreaming meanwhile;</li>
 * <li>the dinner show (config.xml dinner_show_*), 19:00-22:00: it goes for the evening once opened from the card.</li>
 * </ul>
 * The rules are pure (inWindow, shouldDismiss), unit-tested in MorningSongTest.
 */
final class MorningSong {
    static final String MORNING = "morning";
    static final String DINNER = "dinner";
    static final LocalTime FROM = LocalTime.of(6, 0);
    static final LocalTime UNTIL = LocalTime.of(10, 0);
    static final LocalTime DINNER_FROM = LocalTime.of(19, 0);
    static final LocalTime DINNER_UNTIL = LocalTime.of(22, 0);
    static final long AWAY_MS = 15 * 60 * 1000L;

    private MorningSong() {}

    /** When Home was left, and the last time the screen went off or the screensaver started (0: not seen). */
    private static long awayFrom;
    private static long lastIdle;

    static boolean inWindow(long utcMillis, ZoneId zone) {
        return inWindow(utcMillis, zone, FROM, UNTIL);
    }

    static boolean inWindow(long utcMillis, ZoneId zone, LocalTime from, LocalTime until) {
        LocalTime t = Instant.ofEpochMilli(utcMillis).atZone(zone).toLocalTime();
        return !t.isBefore(from) && t.isBefore(until);
    }

    /**
     * Something else was watched for long enough: Home was left inside the morning window, stayed away more than
     * AWAY_MS, and the TV was not off or dreaming at any point since (that is not watching anything).
     */
    static boolean shouldDismiss(long awayFrom, long now, long lastIdle, ZoneId zone) {
        return awayFrom > 0 && inWindow(awayFrom, zone) && now - awayFrom > AWAY_MS && lastIdle < awayFrom;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("morning_song", Context.MODE_PRIVATE);
    }

    /** For checking the cards on the TV: am start -n com.gathin.tvhome/.MainActivity --es fork_morning on (off, auto, reset). */
    static volatile Boolean override;

    /** The morning song shows now. */
    static boolean showNow(Context c) {
        return showNow(c, MORNING);
    }

    /** That card shows now: its switch is on, its window is open and it was not dismissed today. */
    static boolean showNow(Context c, String id) {
        boolean on = c.getResources().getBoolean(MORNING.equals(id) ? R.bool.morning_song : R.bool.dinner_show);
        if (!on) return false;
        if (override != null) return override;
        boolean open = MORNING.equals(id) ? inWindow(System.currentTimeMillis(), ZoneId.systemDefault())
                : inWindow(System.currentTimeMillis(), ZoneId.systemDefault(), DINNER_FROM, DINNER_UNTIL);
        return open && !LocalDate.now().toString().equals(prefs(c).getString("dismissed_" + id, ""));
    }

    /** Both cards back for today (after testing them on the TV): --es fork_morning reset. */
    static void resetToday(Context c) {
        prefs(c).edit().clear().apply();
    }

    static void dismissToday(Context c) {
        dismissToday(c, MORNING);
    }

    static void dismissToday(Context c, String id) {
        prefs(c).edit().putString("dismissed_" + id, LocalDate.now().toString()).apply();
    }

    static void homeLeft() { awayFrom = System.currentTimeMillis(); }

    static void idle() { lastIdle = System.currentTimeMillis(); }

    /** Home is back: the morning song goes when something else filled more than AWAY_MS of the morning. */
    static void homeBack(Context c) {
        if (shouldDismiss(awayFrom, System.currentTimeMillis(), lastIdle, ZoneId.systemDefault())) dismissToday(c);
        awayFrom = 0;
    }
}
