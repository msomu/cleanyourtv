package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The network figures this fork shows on Home and in the screensaver: the Nifty 50 and S&P 500 day change, and the
 * weather for one place (config.xml latitude/longitude, weather_city). Fetched only while something is on screen
 * that shows them, at most every MARKET_MS / WEATHER_MS, and cached in preferences so a cold start shows the last
 * reading at once. Quotes come from CNBC's quote service (one request for both indices, delayed like any free
 * feed), with Yahoo's chart API as a fallback; the weather from Open-Meteo. None of them needs an account or key.
 */
final class Feeds {
    private static final String TAG = "Feeds";
    static final long MARKET_MS = 15 * 60 * 1000L;
    static final long WEATHER_MS = 30 * 60 * 1000L;
    private static final long RETRY_MS = 3 * 60 * 1000L;
    private static final String UA = "Mozilla/5.0 (Linux; Android 9; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Chrome/120 Safari/537.36";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private Feeds() {}

    /** One index: its display name, day change in percent, and when the quote was made (0: unknown). */
    static final class Quote {
        final String name;
        final String last;
        final double changePct;
        final long at;

        Quote(String name, String last, double changePct) {
            this(name, last, changePct, 0);
        }

        Quote(String name, String last, double changePct, long at) {
            this.name = name;
            this.last = last;
            this.changePct = changePct;
            this.at = at;
        }

        boolean up() { return changePct >= 0; }

        /** Live: its exchange is in a trading session now and the quote is fresh (a holiday leaves it stale). */
        boolean live(long now) {
            boolean open = name.startsWith("NIFTY") ? MarketHours.nseOpen(now) : MarketHours.nyseOpen(now);
            return open && (at == 0 || now - at < 35 * 60 * 1000L);
        }

        /** "1.58%", without the sign: the arrow carries it. */
        String pct() { return String.format(Locale.US, "%.2f%%", Math.abs(changePct)); }
    }

    static final class Weather {
        final double tempC;
        final double maxC;
        final double minC;
        final int code;
        final boolean isDay;

        Weather(double tempC, double maxC, double minC, int code, boolean isDay) {
            this.tempC = tempC;
            this.maxC = maxC;
            this.minC = minC;
            this.code = code;
            this.isDay = isDay;
        }

        /** WMO weather code in a word or two. */
        String condition() {
            if (code == 0) return isDay ? "Sunny" : "Clear";
            if (code <= 2) return "Partly cloudy";
            if (code == 3) return "Cloudy";
            if (code == 45 || code == 48) return "Fog";
            if (code >= 51 && code <= 57) return "Drizzle";
            if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return "Rain";
            if (code >= 71 && code <= 77 || code == 85 || code == 86) return "Snow";
            if (code >= 95) return "Thunderstorm";
            return "";
        }

        /** The drawable for this sky. */
        int icon() {
            if (code >= 95 || (code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return R.drawable.ic_wx_rain;
            if (code >= 2) return R.drawable.ic_wx_cloud;
            return isDay ? R.drawable.ic_wx_sun : R.drawable.ic_wx_moon;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("feeds", Context.MODE_PRIVATE);
    }

    /** The last quotes read, NIFTY 50 first; empty before the first successful read. */
    static List<Quote> quotes(Context c) {
        List<Quote> out = new ArrayList<>();
        String raw = prefs(c).getString("quotes", "");
        for (String line : raw.split("\n")) {
            String[] f = line.split("\t");
            if (f.length < 3) continue;
            try {
                out.add(new Quote(f[0], f[1], Double.parseDouble(f[2]), f.length > 3 ? Long.parseLong(f[3]) : 0));
            } catch (NumberFormatException ignored) {
                // a damaged entry is skipped
            }
        }
        return out;
    }

    /** The last weather read, or null. */
    static Weather weather(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("wx_temp")) return null;
        return new Weather(p.getFloat("wx_temp", 0), p.getFloat("wx_max", Float.NaN), p.getFloat("wx_min", Float.NaN),
                p.getInt("wx_code", 0), p.getBoolean("wx_day", true));
    }

    /** Fetches whatever is stale on a background thread, then runs done on the caller's handler thread. */
    static void refresh(Context context, android.os.Handler handler, Runnable done) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            boolean changed = false;
            SharedPreferences p = prefs(app);
            long now = System.currentTimeMillis();
            if (now - p.getLong("quotes_at", 0) > MARKET_MS && now - p.getLong("quotes_try", 0) > RETRY_MS) {
                p.edit().putLong("quotes_try", now).apply();
                List<Quote> q = fetchQuotes();
                if (q.size() == 2) {
                    StringBuilder s = new StringBuilder();
                    for (Quote x : q) s.append(x.name).append('\t').append(x.last).append('\t').append(x.changePct).append('\t').append(x.at).append('\n');
                    p.edit().putString("quotes", s.toString()).putLong("quotes_at", now).apply();
                    changed = true;
                }
            }
            if (now - p.getLong("wx_at", 0) > WEATHER_MS && now - p.getLong("wx_try", 0) > RETRY_MS) {
                p.edit().putLong("wx_try", now).apply();
                Weather w = fetchWeather(app);
                if (w != null) {
                    p.edit().putFloat("wx_temp", (float) w.tempC).putFloat("wx_max", (float) w.maxC)
                            .putFloat("wx_min", (float) w.minC).putInt("wx_code", w.code).putBoolean("wx_day", w.isDay)
                            .putLong("wx_at", now).apply();
                    changed = true;
                }
            }
            if (Festivals.refresh(app)) changed = true;   // weekly; the day cards read it
            if (changed && handler != null) handler.post(done);
        });
    }

    // ---- sources ---------------------------------------------------------------------------------

    private static List<Quote> fetchQuotes() {
        List<Quote> out = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(get("https://quote.cnbc.com/quote-html-webservice/restQuote/symbolType/"
                    + "symbol?symbols=.NSEI%7C.SPX&requestMethod=itv&noform=1&partnerId=2&fund=1&exthrs=1&output=json"));
            JSONArray q = root.getJSONObject("FormattedQuoteResult").getJSONArray("FormattedQuote");
            Quote nifty = null, spx = null;
            for (int i = 0; i < q.length(); i++) {
                JSONObject o = q.getJSONObject(i);
                String sym = o.optString("symbol");
                double pct = Double.parseDouble(o.optString("change_pct").replace("%", "").replace("+", "").trim());
                Quote x = new Quote(sym.equals(".NSEI") ? "NIFTY 50" : "S&P 500", o.optString("last"), pct,
                        MarketHours.parseCnbcTime(o.optString("last_time")));
                if (sym.equals(".NSEI")) nifty = x;
                else if (sym.equals(".SPX")) spx = x;
            }
            if (nifty != null && spx != null) {
                out.add(nifty);
                out.add(spx);
                return out;
            }
        } catch (Exception e) {
            Log.w(TAG, "CNBC quotes: " + e);
        }
        Quote nifty = yahoo("%5ENSEI", "NIFTY 50");
        Quote spx = yahoo("%5EGSPC", "S&P 500");
        if (nifty != null && spx != null) {
            out.add(nifty);
            out.add(spx);
        }
        return out;
    }

    private static Quote yahoo(String symbol, String name) {
        try {
            JSONObject meta = new JSONObject(get("https://query1.finance.yahoo.com/v8/finance/chart/" + symbol
                    + "?range=1d&interval=1d")).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
                    .getJSONObject("meta");
            double price = meta.getDouble("regularMarketPrice");
            double prev = meta.has("chartPreviousClose") ? meta.getDouble("chartPreviousClose") : meta.getDouble("previousClose");
            return new Quote(name, String.format(Locale.US, "%,.2f", price), (price - prev) / prev * 100,
                    meta.optLong("regularMarketTime", 0) * 1000);
        } catch (Exception e) {
            Log.w(TAG, "Yahoo " + name + ": " + e);
            return null;
        }
    }

    private static Weather fetchWeather(Context c) {
        String lat = c.getString(R.string.latitude).trim();
        String lon = c.getString(R.string.longitude).trim();
        if (lat.isEmpty() || lon.isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                    + "&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min"
                    + "&forecast_days=1&timezone=auto"));
            JSONObject cur = root.getJSONObject("current");
            JSONObject daily = root.optJSONObject("daily");
            double max = Double.NaN, min = Double.NaN;
            if (daily != null) {
                max = daily.getJSONArray("temperature_2m_max").optDouble(0, Double.NaN);
                min = daily.getJSONArray("temperature_2m_min").optDouble(0, Double.NaN);
            }
            return new Weather(cur.getDouble("temperature_2m"), max, min, cur.getInt("weather_code"), cur.optInt("is_day", 1) == 1);
        } catch (Exception e) {
            Log.w(TAG, "weather: " + e);
            return null;
        }
    }

    private static String get(String url) throws java.io.IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "application/json");
            int code = conn.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 512 * 1024) throw new java.io.IOException("response too large");
                }
                return out.toString("UTF-8");
            }
        } finally {
            conn.disconnect();
        }
    }
}
