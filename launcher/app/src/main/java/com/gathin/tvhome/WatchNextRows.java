package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which Watch Next rows the Continue watching row shows, and in what order. Plain Java, so it is unit-tested
 * without a TV (WatchNextRowsTest).
 *
 * Apps leave a lot of noise in the table (seen on a Sony BRAVIA ATV3): Sun NXT kept 16 copies of one news channel
 * with no date at 96-99%, Sony LIV rows from 2020, Hotstar episodes finished long ago. So a row needs a date, must
 * be younger than maxAgeDays, and must not be (almost) finished. One card per show, the newest; then newest first
 * across apps, with never more than maxRun cards in a row from the same app: when the next-newest card would be
 * one too many, the newest card from another app goes first. When only one app has cards left, the list ends there.
 */
final class WatchNextRows {
    private WatchNextRows() {}

    static final long DAY_MS = 24L * 60 * 60 * 1000;
    /** At or above this share of the duration a row counts as watched. */
    static final double FINISHED = 0.95;

    /** One Watch Next row, as read from the TV provider. */
    static final class Row {
        final String pkg;
        final String title;
        final String season;
        final String episode;
        final String episodeTitle;
        /** TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE: 0 continue, 1 next, 2 new, 3 watchlist; -1 unknown. */
        final int type;
        final long lastEngaged;
        final long position;
        final long duration;
        final String poster;
        final String intentUri;

        Row(String pkg, String title, String season, String episode, String episodeTitle, int type,
                long lastEngaged, long position, long duration, String poster, String intentUri) {
            this.pkg = pkg == null ? "" : pkg;
            this.title = title == null ? "" : title.trim();
            this.season = season == null ? "" : season.trim();
            this.episode = episode == null ? "" : episode.trim();
            this.episodeTitle = episodeTitle == null ? "" : episodeTitle.trim();
            this.type = type;
            this.lastEngaged = lastEngaged;
            this.position = position;
            this.duration = duration;
            this.poster = poster == null ? "" : poster;
            this.intentUri = intentUri == null ? "" : intentUri;
        }

        /** Watched share 0..1, or -1 when the app gave no position or duration. */
        double progress() {
            if (duration <= 0 || position <= 0) return -1;
            return Math.min(1.0, (double) position / duration);
        }

        /** "S1 E6", "E6", or "". */
        String episodeLabel() {
            if (!season.isEmpty() && !episode.isEmpty()) return "S" + season + " E" + episode;
            if (!episode.isEmpty()) return "E" + episode;
            return "";
        }

        String showKey() {
            return pkg + '\n' + title.toLowerCase(Locale.ROOT);
        }
    }

    /** The rows to show, at most limit of them. */
    static List<Row> pick(List<Row> rows, long now, int maxAgeDays, int limit, int maxRun) {
        return pick(rows, now, maxAgeDays, java.util.Collections.emptyMap(), limit, maxRun);
    }

    /** As above, with a shorter age limit for some apps (YouTube's rows go stale in days, not months). */
    static List<Row> pick(List<Row> rows, long now, int maxAgeDays, Map<String, Integer> maxAgeDaysByApp, int limit,
            int maxRun) {
        // Keep the usable rows, one per show (the newest).
        Map<String, Row> newestPerShow = new HashMap<>();
        for (Row r : rows) {
            if (r.title.isEmpty() || r.intentUri.isEmpty()) continue;
            if (r.lastEngaged <= 0) continue;                                   // no date: cannot be ordered or aged
            if (r.lastEngaged > now + DAY_MS) continue;                        // a date in the future is garbage
            Integer appDays = maxAgeDaysByApp.get(r.pkg);
            int days = appDays != null ? appDays : maxAgeDays;
            if (days > 0 && now - r.lastEngaged > days * DAY_MS) continue;
            if (r.progress() >= FINISHED) continue;
            Row seen = newestPerShow.get(r.showKey());
            if (seen == null || r.lastEngaged > seen.lastEngaged) newestPerShow.put(r.showKey(), r);
        }
        LinkedList<Row> pool = new LinkedList<>(newestPerShow.values());
        pool.sort((a, b) -> {
            int c = Long.compare(b.lastEngaged, a.lastEngaged);
            return c != 0 ? c : a.title.compareToIgnoreCase(b.title);
        });

        List<Row> out = new ArrayList<>();
        while (!pool.isEmpty() && out.size() < limit) {
            String blocked = runOf(out, maxRun);
            Row next = null;
            for (Row r : pool) {
                if (blocked == null || !r.pkg.equals(blocked)) { next = r; break; }
            }
            if (next == null) break;   // only the blocked app has cards left
            pool.remove(next);
            out.add(next);
        }
        return out;
    }

    /** The app whose cards already fill the last maxRun places, or null. */
    private static String runOf(List<Row> out, int maxRun) {
        if (maxRun <= 0 || out.size() < maxRun) return null;
        String pkg = out.get(out.size() - 1).pkg;
        for (int i = out.size() - maxRun; i < out.size(); i++) {
            if (!out.get(i).pkg.equals(pkg)) return null;
        }
        return pkg;
    }
}
