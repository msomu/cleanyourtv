package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** chennai_gold reads the newest row of livechennai.com's rate table, and nothing from a page it does not know. */
public class GoldRateTest {
    private static String row(String day, int k24, int k22, int k22x8) {
        String cell = "<td class=\"\"><i class=\"fa fa-inr\"></i> %,d</td>\n  ";
        return "<tr>\n <td class=\"date-col\">" + day + "</td>\n  "
                + String.format(java.util.Locale.US, cell + cell + cell + cell, k24, k24 * 8, k22, k22x8) + "</tr>\n";
    }

    @Test public void newestRowAndItsChange() {
        Feeds.Gold up = Feeds.parseGold(row("19/Dec/2026", 12747, 11685, 93480) + row("18/Dec/2026", 12736, 11675, 93400));
        assertEquals("2026-12-19", up.day.toString());
        assertEquals("\u20B911,685", up.rate());
        assertEquals("\u25B2 10", up.move());
        Feeds.Gold down = Feeds.parseGold(row("18/Dec/2026", 12736, 11675, 93400) + row("17/Dec/2026", 12764, 11700, 93600));
        assertEquals("\u25BC 25", down.move());
        assertEquals("", Feeds.parseGold(row("19/Dec/2026", 12747, 11685, 93480)).move());
    }

    @Test public void anUnknownPageGivesNothing() {
        assertNull(Feeds.parseGold("<html>Service unavailable</html>"));
        assertNull(Feeds.parseGold(row("19/Dec/2026", 11685, 12747, 101976)));   // columns swapped
        assertNull(Feeds.parseGold(row("19/Dec/2026", 12747, 11685, 11685)));    // not 1 g and 8 g
    }
}
