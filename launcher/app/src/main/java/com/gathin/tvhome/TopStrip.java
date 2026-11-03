package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/**
 * This fork's strip at the top right of Home, level with the greeting: the weather for weather_city, then the
 * Nifty 50 and S&P 500 day change with a green up or red down arrow. Also puts a small sun or moon before the
 * greeting, by the sunrise and sunset at config.xml latitude/longitude (computed on the TV). Refreshes through
 * Feeds while Home is resumed: every few minutes it asks Feeds, which only fetches what is stale.
 */
final class TopStrip {
    static final int UP = 0xFF34C759;
    static final int DOWN = 0xFFFF453A;
    static final int LIVE = 0xFF34C759;
    static final int CLOSED = 0xFF8E8E93;
    private static final long TICK_MS = 60 * 1000L;

    private final Activity activity;
    private final TextView greeting;
    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinearLayout strip;
    private final ImageView wxIcon;
    private final TextView wxText;
    private final TextView markets;
    private int textColor = 0xD9FFFFFF;
    private int dimColor = 0x8CFFFFFF;
    private boolean running;
    private final TextView occasion;
    private final View topButtons;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            // The sun crossed the horizon since Home was built: build it again in the other theme.
            if (DayTheme.applied != null && DayTheme.light(activity) != DayTheme.applied) {
                activity.recreate();
                return;
            }
            update();
            Feeds.refresh(activity, handler, TopStrip.this::update);
            handler.postDelayed(this, TICK_MS);
        }
    };

    TopStrip(Activity activity, FrameLayout root, View aboveContent, TextView greeting) {
        this.activity = activity;
        this.greeting = greeting;
        this.density = activity.getResources().getDisplayMetrics().density;

        strip = new LinearLayout(activity);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setFocusable(false);
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        wxIcon = new ImageView(activity);
        strip.addView(wxIcon, new LinearLayout.LayoutParams(dp(17), dp(17)));
        wxText = label();
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-2, -2);
        wlp.leftMargin = dp(7);
        strip.addView(wxText, wlp);
        markets = label();
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-2, -2);
        mlp.leftMargin = dp(26);
        strip.addView(markets, mlp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        lp.topMargin = dp(24);
        lp.rightMargin = dp(66);
        root.addView(strip, root.indexOfChild(aboveContent), lp);

        // Today's occasion (DayCards): a small chip left of the Wi-Fi and Settings buttons.
        occasion = label();
        occasion.setTextColor(0xFFFFD08A);
        occasion.setLetterSpacing(0.1f);
        occasion.setPadding(dp(14), dp(8), dp(14), dp(8));
        android.graphics.drawable.GradientDrawable chip = new android.graphics.drawable.GradientDrawable();
        chip.setColor(0x26FFB74D);
        chip.setStroke(Math.max(1, dp(1)), 0x66FFB74D);
        chip.setCornerRadius(dp(18));
        occasion.setBackground(chip);
        occasion.setVisibility(View.GONE);
        root.addView(occasion, root.indexOfChild(aboveContent), new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        topButtons = activity.findViewById(R.id.topButtons);
        root.getViewTreeObserver().addOnGlobalLayoutListener(this::placeOccasion);
        update();
    }

    /** Level with the top-bar buttons, just left of them. */
    private void placeOccasion() {
        if (topButtons == null || occasion.getVisibility() != View.VISIBLE || occasion.getWidth() == 0) return;
        int[] at = new int[2], root = new int[2];
        topButtons.getLocationInWindow(at);
        ((View) occasion.getParent()).getLocationInWindow(root);
        float x = at[0] - root[0] - occasion.getWidth() - dp(18);
        float y = at[1] - root[1] + (topButtons.getHeight() - occasion.getHeight()) / 2f;
        if (occasion.getX() != x) occasion.setX(x);
        if (occasion.getY() != y) occasion.setY(y);
    }

    private TextView label() {
        TextView t = new TextView(activity);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTypeface(UiFont.get(activity, R.string.font_medium));
        t.setLetterSpacing(0.06f);
        t.setAllCaps(true);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    private int dp(float v) { return Math.round(v * density); }

    private boolean light;

    /** This fork's light theme (DayTheme): dark text, and the pale cloud and moon icons in grey. */
    void setLight() {
        light = true;
        textColor = DayTheme.INK;
        dimColor = 0x991C1C1E;
        occasion.setTextColor(0xFF8A4B00);
        update();
    }

    void start() {
        if (running) return;
        running = true;
        handler.post(tick);
    }

    void stop() {
        running = false;
        handler.removeCallbacks(tick);
    }

    /** True between today's sunrise and sunset at the configured place (06:00-18:00 without one). */
    static boolean isDay(android.content.Context c) {
        int now = LocalTime.now().getHour() * 60 + LocalTime.now().getMinute();
        int rise = 6 * 60, set = 18 * 60;
        try {
            int[] s = Sun.riseAndSet(LocalDate.now(), Double.parseDouble(c.getString(R.string.latitude).trim()),
                    Double.parseDouble(c.getString(R.string.longitude).trim()), ZoneId.systemDefault());
            if (s != null) {
                rise = s[0];
                set = s[1];
            }
        } catch (RuntimeException ignored) {
            // no place configured: the fixed day above
        }
        return now >= rise && now < set;
    }

    private void update() {
        boolean day = isDay(activity);
        Drawable orb = activity.getDrawable(day ? R.drawable.ic_wx_sun : R.drawable.ic_wx_moon);
        if (orb != null) orb = orb.mutate();
        if (orb != null && greeting.getVisibility() == View.VISIBLE) {
            if (light && !day) orb.setTint(0xFF8A919C);
            int s = dp(15);
            orb.setBounds(0, 0, s, s);
            greeting.setCompoundDrawablesRelative(orb, null, null, null);
            greeting.setCompoundDrawablePadding(dp(8));
        }

        List<DayCards.Occasion> today = DayCards.today(activity);
        if (today.isEmpty()) {
            occasion.setVisibility(View.GONE);
        } else {
            occasion.setText(activity.getString(R.string.day_card_chip, today.get(0).name));
            occasion.setVisibility(View.VISIBLE);
        }

        Feeds.Weather w = Feeds.weather(activity);
        if (w != null) {
            wxIcon.setImageResource(w.icon());
            if (light && w.icon() != R.drawable.ic_wx_sun) wxIcon.setColorFilter(0xFF8A919C);
            else wxIcon.clearColorFilter();
            wxIcon.setVisibility(View.VISIBLE);
            SpannableStringBuilder s = new SpannableStringBuilder();
            s.append(Math.round(w.tempC) + "°");
            s.setSpan(new ForegroundColorSpan(textColor), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            // Just the icon and the temperature: the TV stays in one place, and the icon shows the sky.
            wxText.setText(s);
            wxText.setVisibility(View.VISIBLE);
        } else {
            wxIcon.setVisibility(View.GONE);
            wxText.setVisibility(View.GONE);
        }

        List<Feeds.Quote> quotes = Feeds.quotes(activity);
        if (quotes.isEmpty()) {
            markets.setVisibility(View.GONE);
            return;
        }
        markets.setText(format(quotes, dimColor, textColor, "     ", true));
        markets.setVisibility(View.VISIBLE);
    }

    /** "NIFTY 50  23,810.85  ▲ 1.58%   S&P 500  7,541.40  ▼ 0.51%": the change in green or red. */
    static SpannableStringBuilder format(List<Feeds.Quote> quotes, int nameColor, int valueColor, String gap) {
        return format(quotes, nameColor, valueColor, gap, false);
    }

    /** short: "NIFTY" and "S&P" for the crowded top bar. */
    static SpannableStringBuilder format(List<Feeds.Quote> quotes, int nameColor, int valueColor, String gap, boolean shortNames) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        long now = System.currentTimeMillis();
        for (Feeds.Quote q : quotes) {
            if (s.length() > 0) s.append(gap);
            int dot = s.length();
            s.append("● ");   // green while the market trades and the quote is fresh, grey otherwise
            s.setSpan(new ForegroundColorSpan(q.live(now) ? LIVE : CLOSED), dot, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new android.text.style.RelativeSizeSpan(0.85f), dot, dot + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int a = s.length();
            s.append(!shortNames ? q.name : q.name.startsWith("NIFTY") ? "NIFTY" : "S&P");
            s.setSpan(new ForegroundColorSpan(nameColor), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!q.last.isEmpty()) {
                int v = s.length();
                s.append("  ").append(q.last);
                s.setSpan(new ForegroundColorSpan(valueColor), v, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            int b = s.length();
            s.append(q.up() ? "  ▲ " : "  ▼ ").append(q.pct());
            s.setSpan(new ForegroundColorSpan(q.up() ? UP : DOWN), b, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }
}
