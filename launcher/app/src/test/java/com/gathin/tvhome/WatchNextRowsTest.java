package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class WatchNextRowsTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long DAY = WatchNextRows.DAY_MS;

    private static WatchNextRows.Row row(String pkg, String title, long daysAgo, long pos, long dur) {
        return new WatchNextRows.Row(pkg, title, "", "", "", 0, daysAgo < 0 ? 0 : NOW - daysAgo * DAY,
                pos, dur, "https://p/" + title, "app://" + title);
    }

    private static String order(List<WatchNextRows.Row> rows) {
        StringBuilder s = new StringBuilder();
        for (WatchNextRows.Row r : rows) s.append(s.length() == 0 ? "" : " ").append(r.title);
        return s.toString();
    }

    @Test public void newestFirstAcrossApps() {
        List<WatchNextRows.Row> in = Arrays.asList(row("a", "old", 9, 0, 0), row("b", "new", 1, 0, 0),
                row("c", "mid", 5, 0, 0));
        assertEquals("new mid old", order(WatchNextRows.pick(in, NOW, 120, 15, 2)));
    }

    @Test public void neverMoreThanTwoInARowFromOneApp() {
        List<WatchNextRows.Row> in = Arrays.asList(row("yt", "y1", 1, 0, 0), row("yt", "y2", 2, 0, 0),
                row("yt", "y3", 3, 0, 0), row("yt", "y4", 4, 0, 0), row("hs", "h1", 9, 0, 0),
                row("yt", "y5", 10, 0, 0));
        // After y1 y2 the next YouTube card waits for Hotstar's; then YouTube again, until only YouTube is left.
        assertEquals("y1 y2 h1 y3 y4", order(WatchNextRows.pick(in, NOW, 120, 15, 2)));
    }

    @Test public void dropsUndatedOldAndFinishedRows() {
        List<WatchNextRows.Row> in = Arrays.asList(row("sun", "news", -1, 99, 100), row("liv", "2020", 400, 0, 0),
                row("hs", "done", 2, 96, 100), row("hs", "half", 2, 50, 100));
        assertEquals("half", order(WatchNextRows.pick(in, NOW, 120, 15, 2)));
    }

    @Test public void onePerShowTheNewest() {
        List<WatchNextRows.Row> in = Arrays.asList(row("sun", "Sun News", 3, 10, 100), row("sun", "sun news", 1, 20, 100),
                row("sun", "Sun News", 2, 30, 100));
        List<WatchNextRows.Row> out = WatchNextRows.pick(in, NOW, 120, 15, 2);
        assertEquals(1, out.size());
        assertEquals(NOW - DAY, out.get(0).lastEngaged);
    }

    @Test public void stopsAtTheLimit() {
        List<WatchNextRows.Row> in = new ArrayList<>();
        for (int i = 0; i < 30; i++) in.add(row(i % 2 == 0 ? "a" : "b", "t" + i, i, 0, 0));
        assertEquals(15, WatchNextRows.pick(in, NOW, 120, 15, 2).size());
    }

    @Test public void youTubeRowsOlderThanThreeDaysGo() {
        List<WatchNextRows.Row> in = Arrays.asList(row("com.google.android.youtube.tv", "fresh", 2, 0, 0),
                row("com.google.android.youtube.tv", "stale", 4, 0, 0), row("hs", "film", 30, 0, 0));
        assertEquals("fresh film", order(WatchNextRows.pick(in, NOW, 120,
                java.util.Collections.singletonMap("com.google.android.youtube.tv", 3), 15, 2)));
    }

    @Test public void episodeLabel() {
        WatchNextRows.Row r = new WatchNextRows.Row("hs", "Show", "1", "6", "", 0, NOW, 0, 0, "", "x://");
        assertEquals("S1 E6", r.episodeLabel());
    }
}
