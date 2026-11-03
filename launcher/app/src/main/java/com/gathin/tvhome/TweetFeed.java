package com.gathin.tvhome;

import android.content.Context;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Famous tweets for the screensaver (ShowcaseDream), shown in X's own layout. The ids are in
 * res/raw/showcase_tweets.txt; the text, author and date come from X's documented oEmbed service (no account or key),
 * and the avatar, blue check and likes from the syndication service behind X's embedded tweets, when it answers.
 * Each tweet is fetched once and kept in the app's files. Parsing is pure, unit-tested in TweetFeedTest.
 */
final class TweetFeed {
    private static final String TAG = "TweetFeed";
    private static final int PER_REFRESH = 10;

    private TweetFeed() {}

    static final class Tweet {
        final String id, name, handle, date, text, avatar;
        final boolean verified;
        final long likes;

        Tweet(String id, String name, String handle, String date, String text, String avatar, boolean verified, long likes) {
            this.id = id;
            this.name = name;
            this.handle = handle;
            this.date = date;
            this.text = text;
            this.avatar = avatar;
            this.verified = verified;
            this.likes = likes;
        }

        /** 288080 -> "288K". */
        String likesLabel() {
            if (likes >= 1_000_000) return String.format(Locale.US, "%.1fM", likes / 1e6).replace(".0M", "M");
            if (likes >= 10_000) return (likes / 1000) + "K";
            if (likes >= 1_000) return String.format(Locale.US, "%.1fK", likes / 1e3).replace(".0K", "K");
            return String.valueOf(likes);
        }
    }

    private static final Pattern P = Pattern.compile("(?s)<p[^>]*>(.*?)</p>");
    private static final Pattern DATE = Pattern.compile(">([A-Z][a-z]+ \\d{1,2}, \\d{4})</a>");

    /** {name, handle, date, text} from an oEmbed reply, or null. */
    static String[] parseOembed(String json) {
        String h = jsonString(json, "html");
        if (h == null) return null;
        Matcher p = P.matcher(h);
        if (!p.find()) return null;
        String text = unescape(p.group(1).replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]+>", "")).trim();
        String date = "";
        Matcher d = DATE.matcher(h);
        while (d.find()) date = d.group(1);
        String url = jsonString(json, "author_url");
        String name = jsonString(json, "author_name");
        if (url == null || name == null || text.isEmpty()) return null;
        return new String[]{name, url.substring(url.lastIndexOf('/') + 1), date, text};
    }

    /** One top-level string value of a JSON object, decoded; null when absent. Plain Java, so tests need no org.json. */
    static String jsonString(String json, String key) {
        int k = json.indexOf("\"" + key + "\"");
        if (k < 0) return null;
        int i = json.indexOf(':', k + key.length() + 2);
        if (i < 0) return null;
        i++;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        if (i >= json.length() || json.charAt(i) != '"') return null;
        StringBuilder out = new StringBuilder();
        for (i++; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') return out.toString();
            if (c != '\\' || i + 1 >= json.length()) {
                out.append(c);
                continue;
            }
            char e = json.charAt(++i);
            switch (e) {
                case 'n': out.append('\n'); break;
                case 't': out.append('\t'); break;
                case 'r': out.append('\r'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'u':
                    if (i + 4 < json.length()) {
                        out.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                    break;
                default: out.append(e);   // \" \\ \/
            }
        }
        return null;
    }

    /** The HTML entities oEmbed uses: named basics and numeric ones. */
    static String unescape(String s) {
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
            m.appendReplacement(out, Matcher.quoteReplacement(new String(Character.toChars(cp))));
        }
        m.appendTail(out);
        return out.toString().replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&mdash;", "—")
                .replace("&rsquo;", "’").replace("&lsquo;", "‘").replace("&ldquo;", "“").replace("&rdquo;", "”")
                .replace("&hellip;", "…").replace("&nbsp;", " ").replace("&amp;", "&");
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "tweets");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static List<String[]> ids(Context c) {
        List<String[]> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getResources().openRawResource(R.raw.showcase_tweets),
                StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("#") || line.trim().isEmpty()) continue;
                String[] f = line.trim().split("\\|");
                if (f.length >= 2) out.add(f);
            }
        } catch (Exception e) {
            Log.w(TAG, "list: " + e);
        }
        return out;
    }

    /** Every tweet fetched so far. */
    static List<Tweet> load(Context c) {
        List<Tweet> out = new ArrayList<>();
        for (String[] id : ids(c)) {
            File f = new File(dir(c), id[0] + ".json");
            if (!f.isFile()) continue;
            try (InputStream in = new FileInputStream(f)) {
                JSONObject o = new JSONObject(new String(readAll(in), StandardCharsets.UTF_8));
                out.add(new Tweet(id[0], o.optString("name"), o.optString("handle"), o.optString("date"), o.optString("text"),
                        o.optString("avatar"), o.optBoolean("verified"), o.optLong("likes")));
            } catch (Exception e) {
                Log.w(TAG, "read " + f + ": " + e);
            }
        }
        return out;
    }

    /** Fetches tweets not fetched yet, a few at a time. Runs on the caller's background thread. */
    static void refresh(Context c) {
        int fetched = 0;
        for (String[] id : ids(c)) {
            if (fetched >= PER_REFRESH) break;
            File f = new File(dir(c), id[0] + ".json");
            if (f.isFile()) continue;
            try {
                String[] t = parseOembed(get("https://publish.twitter.com/oembed?omit_script=true&dnt=true&url=https://x.com/"
                        + id[1] + "/status/" + id[0]));
                fetched++;
                if (t == null) continue;
                JSONObject o = new JSONObject().put("name", t[0]).put("handle", t[1]).put("date", t[2]).put("text", t[3]);
                try {   // the avatar, blue check and likes: the service behind X's embeds, when it answers
                    JSONObject s = new JSONObject(get("https://cdn.syndication.twimg.com/tweet-result?id=" + id[0] + "&token=4"));
                    JSONObject u = s.optJSONObject("user");
                    if (u != null) {
                        o.put("avatar", u.optString("profile_image_url_https").replace("_normal.", "_200x200."));
                        o.put("verified", u.optBoolean("is_blue_verified") || u.optBoolean("verified"));
                    }
                    o.put("likes", s.optLong("favorite_count"));
                } catch (Exception ignored) {
                    // the tweet still shows, with an initial for the avatar
                }
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(o.toString().getBytes(StandardCharsets.UTF_8));
                }
                Thread.sleep(400);
            } catch (Exception e) {
                Log.w(TAG, "fetch " + id[0] + ": " + e);
            }
        }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 9; Android TV)");
            int code = conn.getResponseCode();
            if (code == 301 || code == 302) {   // twitter.com -> x.com and the like: follow once by hand
                String to = conn.getHeaderField("Location");
                conn.disconnect();
                return get(to);
            }
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            try (InputStream in = conn.getInputStream()) {
                return new String(readAll(in), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > 1 << 20) throw new java.io.IOException("too large");
        }
        return out.toByteArray();
    }
}
