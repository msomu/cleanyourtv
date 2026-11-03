package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Quotes for the screensaver (ShowcaseDream), from Wikiquote: every person in res/raw/showcase_people.txt, read
 * from the sourced part of their page (a quote with its citation; the Misattributed, Disputed and "Quotes about"
 * sections are left out), plus Wikiquote's Quote of the day when it is short enough for the card. Each page is
 * fetched again after REFETCH_DAYS, a few pages per refresh, and kept in the app's files, so the pool grows to a
 * few hundred quotes within a day of screensaver time and keeps working offline. res/raw/showcase_quotes.txt is
 * the hand-checked fallback. The parsing is plain Java, unit-tested in QuoteFeedTest.
 */
final class QuoteFeed {
    private static final String TAG = "QuoteFeed";
    static final int MIN_LEN = 25;
    static final int MAX_LEN = 200;
    private static final int REFETCH_DAYS = 14;
    private static final int PAGES_PER_REFRESH = 4;
    private static final String API = "https://en.wikiquote.org/w/api.php?action=parse&prop=wikitext&format=json"
            + "&formatversion=2&redirects=1&page=";
    private static final String UA = "TvHomeScreensaver/1.0 (personal Android TV launcher)";

    private QuoteFeed() {}

    /** One quote: text, who said it, its source (may be empty), the Wikipedia title for the portrait. */
    static final class Quote {
        final String text, who, source, wiki;
        final boolean fromWikiquote;

        Quote(String text, String who, String source, String wiki, boolean fromWikiquote) {
            this.text = text;
            this.who = who;
            this.source = source;
            this.wiki = wiki;
            this.fromWikiquote = fromWikiquote;
        }
    }

    // ---- parsing (pure) --------------------------------------------------------------------------

    private static final Pattern STOP = Pattern.compile("(?m)^==+\\s*(Misattributed|Disputed|Quotes about|Quotations about"
            + "|About |Attributed|Dialogue|External links|See also|References|Sources|Further reading)");
    private static final Pattern HEADING = Pattern.compile("^(==+)\\s*(.*?)\\s*==+\\s*$");

    /** {quote, source} pairs from a person's Wikiquote page, sourced part only, MIN_LEN..MAX_LEN characters. */
    static List<String[]> parsePage(String wikitext) {
        List<String[]> out = new ArrayList<>();
        Matcher stop = STOP.matcher(wikitext);
        if (stop.find()) wikitext = wikitext.substring(0, stop.start());
        String section = "";
        String quote = null, source = null;
        for (String line : wikitext.split("\n")) {
            Matcher h = HEADING.matcher(line);
            if (h.matches()) {
                add(out, quote, source, section);
                quote = null;
                section = clean(h.group(2));
                continue;
            }
            if (line.startsWith("**")) {
                if (quote != null && source == null) source = clean(line.substring(2));
                continue;
            }
            if (line.startsWith("*") && !line.startsWith("*:")) {
                add(out, quote, source, section);
                quote = clean(line.substring(1));
                source = null;
            }
        }
        add(out, quote, source, section);
        return out;
    }

    private static void add(List<String[]> out, String quote, String source, String section) {
        if (quote == null || quote.length() < MIN_LEN || quote.length() > MAX_LEN) return;
        if (quote.startsWith("Variant") || quote.startsWith("Source")) return;
        if (unsuitable(quote)) return;
        String s = source != null ? source : section;
        if (s.equalsIgnoreCase("Quotes") || s.equalsIgnoreCase("Sourced") || s.equalsIgnoreCase("Quotations")) s = "";
        if (s.startsWith("Source:")) s = s.substring(7).trim();
        if (s.length() > 90) {
            int cut = s.lastIndexOf(' ', 87);
            s = s.substring(0, cut > 40 ? cut : 87) + "…";
        }
        out.add(new String[]{quote, s});
    }

    /** A family TV: no profanity, violence or insults, even when the quote is sourced. */
    private static final Pattern UNSUITABLE = Pattern.compile("(?i)\\b(bombs?|kill\\w*|murder\\w*|wars?|guns?|hell|damn\\w*"
            + "|sex\\w*|sucks?|stupid\\w*|idiot\\w*|dop(e|ey|iness)|shit\\w*|fuck\\w*|crap\\w*|bastard\\w*|nazi\\w*)\\b");

    static boolean unsuitable(String quote) {
        return UNSUITABLE.matcher(quote).find();
    }

    private static final Pattern QOTD = Pattern.compile("(?s)\\|\\s*quote\\s*=\\s*(.*?)\\n\\s*\\|\\s*author\\s*=\\s*(.*?)\\n");

    /** {quote, author} from a Wikiquote:Quote of the day page, or null when it has none or it is too long. */
    static String[] parseQuoteOfTheDay(String wikitext) {
        Matcher m = QOTD.matcher(wikitext);
        if (!m.find()) return null;
        String q = clean(m.group(1)), who = clean(m.group(2));
        if (q.length() < MIN_LEN || q.length() > MAX_LEN || who.isEmpty()) return null;
        return new String[]{q, who};
    }

    /** Wiki markup to plain text: references, templates, links, bold/italic, HTML and comments go. */
    static String clean(String t) {
        t = t.replaceAll("(?s)<!--.*?-->", "");
        t = t.replaceAll("(?s)<ref[^>]*/>", "").replaceAll("(?s)<ref[^>]*>.*?</ref>", "");
        String prev;
        do {
            prev = t;
            t = t.replaceAll("\\{\\{[^{}]*\\}\\}", "");
        } while (!t.equals(prev));
        t = t.replaceAll("\\[\\[(?:[^|\\]]*\\|)?([^\\]]*)\\]\\]", "$1");
        t = t.replaceAll("\\[https?://\\S+ ([^\\]]*)\\]", "$1").replaceAll("\\[https?://\\S+\\]", "");
        t = t.replaceAll("(?i)<br\\s*/?>", " ").replaceAll("'''?", "").replaceAll("<[^>]+>", "").replace("&nbsp;", " ");
        t = t.replaceAll("\\s+", " ").trim();
        if (t.length() > 1 && t.startsWith("\"") && t.endsWith("\"")) t = t.substring(1, t.length() - 1).trim();
        return t;
    }

    // ---- the pool on the TV ----------------------------------------------------------------------

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "quotes");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static List<String> people(Context c) {
        List<String> out = new ArrayList<>();
        for (String[] f : readRaw(c, R.raw.showcase_people, 1)) out.add(f[0].trim());
        return out;
    }

    /** Everything known: the bundled quotes, every fetched page, and today's Quote of the day first. */
    static List<Quote> load(Context c) {
        List<Quote> out = new ArrayList<>();
        File qotd = new File(dir(c), "qotd-" + LocalDate.now() + ".tsv");
        for (String[] f : readTsv(qotd)) {
            if (f.length >= 2) out.add(new Quote(f[0], f[1], "Wikiquote, quote of the day", f[1].replace(' ', '_'), true));
        }
        for (String[] f : readRaw(c, R.raw.showcase_quotes, 4)) out.add(new Quote(f[0], f[1], f[2], f[3], false));
        for (String title : people(c)) {
            String who = title.replace('_', ' ');
            for (String[] f : readTsv(new File(dir(c), title + ".tsv"))) {
                if (f.length >= 1) out.add(new Quote(f[0], who, f.length > 1 ? f[1] : "", title, true));
            }
        }
        return out;
    }

    /** Fetches today's Quote of the day and a few stale pages. Runs on the caller's background thread. */
    static void refresh(Context c) {
        SharedPreferences p = c.getSharedPreferences("quotes", Context.MODE_PRIVATE);
        try {
            String today = LocalDate.now().toString();
            if (!today.equals(p.getString("qotd_day", ""))) {
                String page = "Wikiquote:Quote_of_the_day/"
                        + LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM_d,_yyyy", Locale.ENGLISH));
                String[] q = parseQuoteOfTheDay(wikitext(page));
                writeTsv(new File(dir(c), "qotd-" + today + ".tsv"), q == null ? new ArrayList<>() : listOf(q));
                Log.i(TAG, "quote of the day: " + (q == null ? "none short enough" : q[1]));
                p.edit().putString("qotd_day", today).apply();
            }
            long now = System.currentTimeMillis();
            int fetched = 0;
            for (String title : people(c)) {
                if (fetched >= PAGES_PER_REFRESH) break;
                if (now - p.getLong("at_" + title, 0) < REFETCH_DAYS * 24L * 3600 * 1000) continue;
                List<String[]> quotes = parsePage(wikitext(title));
                writeTsv(new File(dir(c), title + ".tsv"), quotes);
                Log.i(TAG, title + ": " + quotes.size() + " quotes");
                p.edit().putLong("at_" + title, now).apply();
                fetched++;
                Thread.sleep(1500);   // gentle on Wikimedia
            }
        } catch (RateLimited e) {
            Log.w(TAG, "Wikiquote asked us to slow down; trying again next time");
        } catch (Exception e) {
            Log.w(TAG, "refresh: " + e);
        }
    }

    private static List<String[]> listOf(String[] one) {
        List<String[]> l = new ArrayList<>();
        l.add(one);
        return l;
    }

    private static final class RateLimited extends Exception {}

    /** The page's wikitext, "" when the page does not exist. */
    private static String wikitext(String title) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(API + URLEncoder.encode(title, "UTF-8")).openConnection();
        try {
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("User-Agent", UA);
            int code = conn.getResponseCode();
            if (code == 429) throw new RateLimited();
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 4 << 20) throw new java.io.IOException("page too large");
                }
            }
            JSONObject json = new JSONObject(out.toString("UTF-8"));
            JSONObject parse = json.optJSONObject("parse");
            return parse == null ? "" : parse.optString("wikitext", "");
        } finally {
            conn.disconnect();
        }
    }

    private static void writeTsv(File f, List<String[]> rows) throws java.io.IOException {
        StringBuilder s = new StringBuilder();
        for (String[] r : rows) {
            for (int i = 0; i < r.length; i++) {
                if (i > 0) s.append('\t');
                s.append(r[i].replace('\t', ' ').replace('\n', ' '));
            }
            s.append('\n');
        }
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(s.toString().getBytes(StandardCharsets.UTF_8));
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    private static List<String[]> readTsv(File f) {
        List<String[]> out = new ArrayList<>();
        if (!f.isFile()) return out;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) if (!line.trim().isEmpty()) out.add(line.split("\t", -1));
        } catch (Exception e) {
            Log.w(TAG, "read " + f + ": " + e);
        }
        return out;
    }

    private static List<String[]> readRaw(Context c, int raw, int fields) {
        List<String[]> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getResources().openRawResource(raw),
                StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("#") || line.trim().isEmpty()) continue;
                String[] f = line.split("\\|", -1);
                if (f.length >= fields) out.add(f);
            }
        } catch (Exception e) {
            Log.w(TAG, "raw " + raw + ": " + e);
        }
        return out;
    }
}
