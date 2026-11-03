package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class TweetFeedTest {
    /** The shape of a real publish.twitter.com/oembed reply. */
    private static final String OEMBED = "{\"url\":\"https:\\/\\/x.com\\/naval\\/status\\/1002103497725173760\",\"author_name\":"
            + "\"Naval\",\"author_url\":\"https:\\/\\/x.com\\/naval\",\"html\":\"\\u003Cblockquote class=\\\"twitter-tweet\\\""
            + "\\u003E\\u003Cp lang=\\\"en\\\" dir=\\\"ltr\\\"\\u003ESeek wealth, not money or status.\\u003Cbr\\u003ETime"
            + " &amp; wealth &#39;compound&#39;.\\u003C\\/p\\u003E&mdash; Naval (@naval) \\u003Ca href=\\\"https:\\/\\/x.com"
            + "\\/naval\\/status\\/1002103497725173760?ref_src=twsrc%5Etfw\\\"\\u003EMay 31, 2018\\u003C\\/a\\u003E"
            + "\\u003C\\/blockquote\\u003E\\n\"}";

    @Test public void readsAuthorHandleDateAndText() {
        String[] t = TweetFeed.parseOembed(OEMBED);
        assertEquals("Naval", t[0]);
        assertEquals("naval", t[1]);
        assertEquals("May 31, 2018", t[2]);
        assertEquals("Seek wealth, not money or status.\nTime & wealth 'compound'.", t[3]);
        assertNull(TweetFeed.parseOembed("{\"html\":\"\"}"));
    }

    @Test public void likesLabel() {
        assertEquals("288K", new TweetFeed.Tweet("1", "", "", "", "", "", false, 288080).likesLabel());
        assertEquals("1.2K", new TweetFeed.Tweet("1", "", "", "", "", "", false, 1234).likesLabel());
        assertEquals("2M", new TweetFeed.Tweet("1", "", "", "", "", "", false, 2_000_000).likesLabel());
        assertEquals("950", new TweetFeed.Tweet("1", "", "", "", "", "", false, 950).likesLabel());
    }
}
