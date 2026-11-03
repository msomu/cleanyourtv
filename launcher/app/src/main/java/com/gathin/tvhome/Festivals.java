package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Festivals for this fork's day cards, from Google's public "Holidays in India" calendar (an iCalendar file, no
 * account or key), fetched at most once a week and kept in the app's files. Only the festivals in KNOWN get a card,
 * under the Tamil names where those are used, and a few Tamil days are derived from them (Bhogi, Mattu and
 * Kaanum Pongal around Pongal, Puthandu with Vishu, Ayudha Pooja before Vijayadasami). The lunar observances
 * (Pradosham and the rest) are computed on the TV instead (DayCards). Parsing is pure, unit-tested in FestivalsTest.
 */
final class Festivals {
    private static final String TAG = "Festivals";
    private static final String ICS = "https://calendar.google.com/calendar/ical/en.indian%23holiday%40group.v.calendar"
            + ".google.com/public/basic.ics";
    private static final long REFETCH_MS = 7L * 24 * 3600 * 1000;

    private Festivals() {}

    /** Calendar summary -> {key, name, wish, Wikipedia title for the image}. */
    static final Map<String, String[]> KNOWN = new LinkedHashMap<>();

    static {
        put("New Year's Day", "newyear", "Happy New Year", "Wishing everyone a wonderful year ahead", "Fireworks");
        put("Pongal", "pongal", "Thai Pongal", "Pongalo Pongal! Happy Pongal", "Pongal_(festival)");
        put("Republic Day", "republic", "Republic Day", "Happy Republic Day", "Flag_of_India");
        put("Maha Shivaratri", "mahashivaratri", "Maha Shivaratri", "Om Namah Shivaya", "Shiva");
        put("Holi", "holi", "Holi", "Happy Holi", "Holi");
        put("Ugadi", "ugadi", "Ugadi", "Happy Ugadi", "Ugadi");
        put("Ramzan Id", "eid", "Ramzan", "Eid Mubarak", "Eid_al-Fitr");
        put("Rama Navami", "ramanavami", "Sri Rama Navami", "Jai Sri Ram", "Rama");
        put("Good Friday", "goodfriday", "Good Friday", "A day of reflection and peace", "Good_Friday");
        put("Vishu", "puthandu", "Tamil New Year · Puthandu", "Puthandu Vazhthukkal! Happy Tamil New Year", "Puthandu");
        put("Buddha Purnima", "buddha", "Buddha Purnima", "Peace and compassion to all", "Gautama_Buddha");
        put("Bakrid", "bakrid", "Bakrid", "Eid Mubarak", "Eid_al-Adha");
        put("Independence Day", "independence", "Independence Day", "Happy Independence Day! Jai Hind", "Flag_of_India");
        put("Onam", "onam", "Onam", "Happy Onam", "Onam");
        put("Raksha Bandhan", "rakhi", "Raksha Bandhan", "Happy Raksha Bandhan", "Raksha_Bandhan");
        put("Janmashtami", "krishna", "Krishna Jayanthi", "Happy Krishna Jayanthi", "Krishna");
        put("Ganesh Chaturthi", "vinayagar", "Vinayagar Chathurthi", "Happy Vinayagar Chathurthi", "Ganesha");
        put("Mahatma Gandhi Jayanti", "gandhi", "Gandhi Jayanthi", "Remembering the Mahatma", "Mahatma_Gandhi");
        put("First Day of Sharad Navratri", "navaratri", "Navaratri begins", "Happy Navaratri", "Navaratri");
        put("Dussehra", "vijayadasami", "Vijayadasami", "Happy Vijayadasami", "Durga");
        put("Diwali/Deepavali", "deepavali", "Deepavali", "Happy Deepavali", "Diya_(lamp)");
        put("Guru Nanak Jayanti", "gurunanak", "Guru Nanak Jayanti", "Happy Gurpurab", "Guru_Nanak");
        put("Christmas", "christmas", "Christmas", "Merry Christmas", "Christmas_tree");
    }

    private static void put(String summary, String key, String name, String wish, String wiki) {
        KNOWN.put(summary, new String[]{key, name, wish, wiki});
    }

    /** {date, summary} pairs from an iCalendar file's all-day events. */
    static List<String[]> parseIcs(String ics) {
        List<String[]> out = new ArrayList<>();
        String unfolded = ics.replace("\r\n ", "").replace("\n ", "");
        Matcher m = Pattern.compile("(?s)BEGIN:VEVENT(.*?)END:VEVENT").matcher(unfolded);
        Pattern start = Pattern.compile("DTSTART;VALUE=DATE:(\\d{4})(\\d{2})(\\d{2})");
        Pattern summary = Pattern.compile("(?m)^SUMMARY:(.*)$");
        while (m.find()) {
            Matcher s = start.matcher(m.group(1)), n = summary.matcher(m.group(1));
            if (s.find() && n.find()) {
                out.add(new String[]{s.group(1) + "-" + s.group(2) + "-" + s.group(3), n.group(1).trim().replace("\\,", ",")});
            }
        }
        return out;
    }

    /** Today's festival cards from parsed events: the known ones and the Tamil days derived from them. */
    static List<DayCards.Occasion> on(LocalDate day, List<String[]> events) {
        List<DayCards.Occasion> out = new ArrayList<>();
        for (String[] e : events) {
            LocalDate d;
            try {
                d = LocalDate.parse(e[0]);
            } catch (RuntimeException bad) {
                continue;
            }
            String[] k = KNOWN.get(e[1]);
            if (k == null) continue;
            if (d.equals(day)) out.add(new DayCards.Occasion(k[0], k[1], k[2], k[3]));
            if (k[0].equals("pongal")) {
                if (d.minusDays(1).equals(day)) out.add(new DayCards.Occasion("bhogi", "Bhogi", "Happy Bhogi", "Pongal_(festival)"));
                if (d.plusDays(1).equals(day)) out.add(new DayCards.Occasion("mattupongal", "Mattu Pongal", "Happy Mattu Pongal", "Pongal_(festival)"));
                if (d.plusDays(2).equals(day)) out.add(new DayCards.Occasion("kaanum", "Kaanum Pongal", "Happy Kaanum Pongal", "Pongal_(festival)"));
            }
            if (k[0].equals("vijayadasami") && d.minusDays(1).equals(day)) {
                out.add(new DayCards.Occasion("ayudha", "Ayudha Pooja · Saraswati Pooja", "Happy Ayudha Pooja", "Saraswati"));
            }
        }
        return out;
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "festivals.ics"); }

    /** Today's festival cards from the cached calendar (empty before the first fetch). */
    static List<DayCards.Occasion> today(Context c, LocalDate day) {
        File f = file(c);
        if (!f.isFile()) return new ArrayList<>();
        try (InputStream in = new FileInputStream(f)) {
            return on(day, parseIcs(new String(readAll(in), StandardCharsets.UTF_8)));
        } catch (Exception e) {
            Log.w(TAG, "read: " + e);
            return new ArrayList<>();
        }
    }

    /** Fetches the calendar when the cached copy is a week old. Runs on the caller's background thread. */
    static boolean refresh(Context c) {
        SharedPreferences p = c.getSharedPreferences("festivals", Context.MODE_PRIVATE);
        if (System.currentTimeMillis() - p.getLong("at", 0) < REFETCH_MS && file(c).isFile()) return false;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(ICS).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(20000);
            if (conn.getResponseCode() != 200) return false;
            byte[] bytes;
            try (InputStream in = conn.getInputStream()) {
                bytes = readAll(in);
            }
            if (parseIcs(new String(bytes, StandardCharsets.UTF_8)).isEmpty()) return false;
            File tmp = new File(file(c).getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(bytes);
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(file(c));
            p.edit().putLong("at", System.currentTimeMillis()).apply();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "refresh: " + e);
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > 2 << 20) throw new java.io.IOException("calendar too large");
        }
        return out.toByteArray();
    }
}
