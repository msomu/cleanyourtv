package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;

import org.junit.Test;

public class QuoteFeedTest {
    private static final String PAGE = String.join("\n",
            "'''Ada Example''' was a pioneer.",
            "== Quotes ==",
            "* The best way to predict the future is to invent it.<ref>Kay, 1971</ref>",
            "** Meeting at [[Xerox PARC]], 1971",
            "* Short.",
            "* A quote with no citation line under it at all, still sourced.",
            "== ''Wings of Fire'' (1999) ==",
            "* You have to [[dream]] before your dreams can come true.",
            "* {{cite|x}}A '''bold''' claim with a [https://example.org link text] and a [[Page|label]].",
            "** Source: the same book, page 12",
            "== Misattributed ==",
            "* Stay hungry, stay foolish, said by someone else entirely.",
            "== Quotes about Ada ==",
            "* She was great, said a colleague, at length here.");

    @Test public void readsTheSourcedPartWithCitations() {
        List<String[]> q = QuoteFeed.parsePage(PAGE);
        assertEquals(4, q.size());
        assertEquals("The best way to predict the future is to invent it.", q.get(0)[0]);
        assertEquals("Meeting at Xerox PARC, 1971", q.get(0)[1]);
        assertEquals("A quote with no citation line under it at all, still sourced.", q.get(1)[0]);
        assertEquals("", q.get(1)[1]);                           // section "Quotes" is no source
        assertEquals("You have to dream before your dreams can come true.", q.get(2)[0]);
        assertEquals("Wings of Fire (1999)", q.get(2)[1]);       // the section names the book
        assertEquals("A bold claim with a link text and a label.", q.get(3)[0]);
        assertEquals("the same book, page 12", q.get(3)[1]);
    }

    @Test public void stopsBeforeMisattributedAndQuotesAbout() {
        for (String[] q : QuoteFeed.parsePage(PAGE)) {
            assertEquals(false, q[0].contains("Stay hungry"));
            assertEquals(false, q[0].contains("colleague"));
        }
    }

    @Test public void lineBreaksBecomeSpacesAndUnsuitableQuotesGo() {
        List<String[]> q = QuoteFeed.parsePage("== Quotes ==\n* All mass is interaction.<br />Nothing is made of nothing else.\n"
                + "* Is four square miles in one bomb not enough for anyone at all?\n");
        assertEquals(1, q.size());
        assertEquals("All mass is interaction. Nothing is made of nothing else.", q.get(0)[0]);
        assertEquals(false, QuoteFeed.unsuitable("Science is the belief in the ignorance of experts."));
        assertEquals(true, QuoteFeed.unsuitable("Hell, if I could explain it to the average person"));
    }

    @Test public void quoteOfTheDay() {
        String page = "{{Wikiquote:Quote of the day/Template\n| image1 = x.jpg\n| quote = <!-- c -->The [[future]] "
                + "belongs to those who prepare for it today.\n| author = [[Malcolm X]]\n}}";
        String[] q = QuoteFeed.parseQuoteOfTheDay(page);
        assertEquals("The future belongs to those who prepare for it today.", q[0]);
        assertEquals("Malcolm X", q[1]);
        StringBuilder longOne = new StringBuilder();
        for (int i = 0; i < 30; i++) longOne.append("much too long ");
        assertNull(QuoteFeed.parseQuoteOfTheDay("| quote = " + longOne + "\n| author = Someone\n"));
    }
}
