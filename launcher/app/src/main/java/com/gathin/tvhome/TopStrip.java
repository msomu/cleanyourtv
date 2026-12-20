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
    private static final float MONTH_SIZE = 0.8f;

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
    /** day_outlook: one {day, name, detail} per day, or null when it is off. */
    private TextView[][] outlook;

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
        if (activity.getResources().getBoolean(R.bool.day_outlook)) {
            occasion.setMaxWidth(dp(350));   // up to the date beside the clock
            occasion.setEllipsize(android.text.TextUtils.TruncateAt.END);
            addOutlook(root, aboveContent);
        }
        update();
    }

    /** Tomorrow and the day after on the right, between Continue watching and the dock; it rides up with the grid. */
    private void addOutlook(FrameLayout root, View aboveContent) {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setFocusable(false);
        int[] names = {R.string.day_outlook_tomorrow, R.string.day_outlook_after};   // today is the chip's
        outlook = new TextView[names.length][];
        for (int i = 0; i < names.length; i++) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(true);
            TextView when = label();
            when.setText(names[i]);
            when.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            row.addView(when, new LinearLayout.LayoutParams(dp(92), -2));
            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView name = label();
            name.setAllCaps(false);
            name.setSingleLine(true);
            name.setLetterSpacing(0f);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TextView detail = label();
            detail.setAllCaps(false);
            detail.setSingleLine(true);
            detail.setLetterSpacing(0.02f);
            detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(name, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
            dlp.topMargin = dp(2);
            texts.addView(detail, dlp);
            texts.setBaselineAlignedChildIndex(0);   // only once the child is there
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rlp.topMargin = dp(5);
            panel.addView(row, rlp);
            outlook[i] = new TextView[]{when, name, detail};
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(400), -2, Gravity.TOP | Gravity.END);
        lp.topMargin = dp(264);
        lp.rightMargin = dp(56);
        root.addView(panel, root.indexOfChild(aboveContent), lp);
        // The big name above the dock keeps to the left half.
        TextView heroName = activity.findViewById(R.id.heroName);
        heroName.setMaxWidth(dp(410));
        heroName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        androidx.recyclerview.widget.RecyclerView grid = activity.findViewById(R.id.grid);
        Runnable follow = () -> {
            int shift = grid.canScrollVertically(-1) ? grid.computeVerticalScrollOffset() : 0;
            float alpha = Math.max(0f, 1f - shift / (float) dp(80));
            if (panel.getTranslationY() != -shift) panel.setTranslationY(-shift);
            if (panel.getAlpha() != alpha) panel.setAlpha(alpha);
        };
        grid.addOnScrollListener(new androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            @Override public void onScrolled(androidx.recyclerview.widget.RecyclerView rv, int dx, int dy) { follow.run(); }
        });
        // Home rebuilt while scrolled down (sunrise, sunset) restores the grid's place without a scroll.
        root.getViewTreeObserver().addOnGlobalLayoutListener(follow::run);
    }

    private static String names(DayCards.Day d) {
        StringBuilder names = new StringBuilder();
        for (DayCards.Occasion o : d.occasions) names.append(names.length() > 0 ? " · " : "").append(o.name);
        return names.toString();
    }

    /** "Ekadasi 5 Margazhi", worded like "Sunday 20 December" above it, with the month a little smaller. */
    static CharSequence tamilLine(DayCards.Day d, TextView view, int gold) {
        SpannableStringBuilder line = new SpannableStringBuilder(withMoon(d.tithi + " " + d.tamilDate, view, gold));
        int month = android.text.TextUtils.lastIndexOf(line, ' ') + 1;
        line.setSpan(new android.text.style.RelativeSizeSpan(MONTH_SIZE), month, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return line;
    }

    /** The clock's date with its month a little smaller too. The clock keeps a format's spans. */
    static void smallMonth(android.widget.TextClock date) {
        CharSequence format = date.getFormat12Hour();
        int at = format == null ? -1 : format.toString().indexOf("MMM");
        if (at < 0 || format instanceof Spanned) return;
        int end = at;
        while (end < format.length() && format.charAt(end) == 'M') end++;
        SpannableStringBuilder small = new SpannableStringBuilder(format);
        small.setSpan(new android.text.style.RelativeSizeSpan(MONTH_SIZE), at, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        date.setFormat12Hour(small);
        date.setFormat24Hour(small);
    }

    /** The text with a moon before "Pournami" (gold) or "Amavasai" (an outline in the text's colour). */
    static CharSequence withMoon(String text, TextView view, int gold) {
        boolean full = text.contains("Pournami");
        int at = text.indexOf(full ? "Pournami" : "Amavasai");
        if (at < 0) return text;
        CharSequence moon = icon(view, full ? R.drawable.moon_full : R.drawable.moon_new, full ? gold : view.getCurrentTextColor(), 1f);
        return moon == null ? text : new SpannableStringBuilder(text).insert(at, " ").insert(at, moon);
    }

    /** An icon as text, scale times the view's text size, or null when this build has none (a transparent default). */
    static CharSequence icon(TextView view, int res, int color, float scale) {
        Drawable d = view.getContext().getDrawable(res);
        if (d == null || d instanceof android.graphics.drawable.ColorDrawable) return null;
        d = d.mutate();
        d.setTint(color);
        int size = Math.round(view.getTextSize() * scale);
        d.setBounds(0, 0, size, size);
        int align = android.os.Build.VERSION.SDK_INT >= 29 ? android.text.style.DynamicDrawableSpan.ALIGN_CENTER
                : android.text.style.DynamicDrawableSpan.ALIGN_BASELINE;
        SpannableStringBuilder out = new SpannableStringBuilder("\uFFFC");
        out.setSpan(new android.text.style.ImageSpan(d, align), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return out;
    }

    private void updateOutlook() {
        if (outlook == null) return;
        List<DayCards.Day> days = DayCards.outlook(activity);
        for (int i = 0; i < outlook.length && i + 1 < days.size(); i++) {
            DayCards.Day d = days.get(i + 1);
            String names = names(d);
            // An ordinary day has no row at all.
            ((View) outlook[i][0].getParent()).setVisibility(names.isEmpty() ? View.GONE : View.VISIBLE);
            if (names.isEmpty()) continue;
            String weekday = d.date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH));
            outlook[i][0].setTextColor(dimColor);
            outlook[i][1].setTextColor(light ? 0xFF8A4B00 : 0xFFFFD08A);
            outlook[i][1].setText(withMoon(names, outlook[i][1], light ? 0xFFC98200 : 0xFFFFD08A));
            outlook[i][2].setText(d.tamilDate.isEmpty() ? weekday : weekday + " · " + d.tamilDate + " · " + d.detail);
            outlook[i][2].setTextColor(dimColor);
        }
    }

    /** Level with the top-bar buttons, just left of them. */
    private void placeOccasion() {
        if (topButtons == null || occasion.getVisibility() != View.VISIBLE || occasion.getWidth() == 0) return;
        int[] at = new int[2], root = new int[2];
        topButtons.getLocationInWindow(at);
        ((View) occasion.getParent()).getLocationInWindow(root);
        if (outlook != null) {
            // Up to the date and the Tamil line beside the clock, whichever is longer today.
            int edge = 0;
            for (int id : new int[]{R.id.date, R.id.lunarDate}) {
                TextView t = activity.findViewById(id);
                if (t.getVisibility() != View.VISIBLE || t.getLayout() == null) continue;
                int[] left = new int[2];
                t.getLocationInWindow(left);
                edge = Math.max(edge, left[0] + t.getPaddingLeft() + (int) Math.ceil(t.getLayout().getLineWidth(0)));
            }
            int room = Math.max(dp(120), at[0] - dp(18) - edge - dp(16));
            if (edge > 0 && occasion.getMaxWidth() != room) occasion.setMaxWidth(room);
        }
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

        DayCards.Day today = DayCards.outlook(activity).get(0);
        if (outlook != null) {
            // The Tamil date and tithi every day, on the lunar line under the date: quiet, and clear of the chip.
            TextView tamil = activity.findViewById(R.id.lunarDate);
            tamil.setTextColor(((TextView) activity.findViewById(R.id.date)).getCurrentTextColor());   // day and night
            tamil.setText(tamilLine(today, tamil, light ? 0xFFC98200 : 0xFFFFD08A));
            smallMonth(activity.findViewById(R.id.date));
            tamil.setVisibility(today.tamilDate.isEmpty() ? View.GONE : View.VISIBLE);
        }
        // day_outlook: every occasion; otherwise just the first. An ordinary day has no chip.
        String todayText = today.occasions.isEmpty() ? "" : outlook != null ? names(today) : today.occasions.get(0).name;
        if (todayText.isEmpty()) {
            occasion.setVisibility(View.GONE);
        } else {
            occasion.setText(activity.getString(R.string.day_card_chip, todayText));
            occasion.setVisibility(View.VISIBLE);
        }

        updateOutlook();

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
        Feeds.Gold gold = Feeds.gold(activity);
        if (quotes.isEmpty() && gold == null) {
            markets.setVisibility(View.GONE);
            return;
        }
        SpannableStringBuilder line = new SpannableStringBuilder();
        if (gold != null) {
            CharSequence ingots = icon(markets, R.drawable.market_gold, light ? 0xFFC98200 : 0xFFFFD08A, 1.2f);
            if (ingots == null) {
                // Beside the greeting there is room for a third name only without the indices' paise and cents.
                List<Feeds.Quote> whole = new java.util.ArrayList<>();
                for (Feeds.Quote q : quotes) whole.add(new Feeds.Quote(q.name, q.last.replaceAll("\\.\\d+$", ""), q.changePct, q.at));
                quotes = whole;
            }
            ((LinearLayout.LayoutParams) markets.getLayoutParams()).leftMargin = dp(14);
            line.append(ingots != null ? ingots : "GOLD");
            line.setSpan(new ForegroundColorSpan(dimColor), 0, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int v = line.length();
            line.append("  ").append(gold.rate());
            line.setSpan(new ForegroundColorSpan(textColor), v, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (gold.change != 0) {
                int m = line.length();
                line.append("  ").append(gold.move());
                line.setSpan(new ForegroundColorSpan(gold.change > 0 ? UP : DOWN), m, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (!quotes.isEmpty()) line.append("    ");
        }
        markets.setText(line.append(format(quotes, dimColor, textColor, gold != null ? "    " : "     ", markets)));
        markets.setVisibility(View.VISIBLE);
    }

    /** "NIFTY 50  23,810.85  ▲ 1.58%   S&P 500  7,541.40  ▼ 0.51%": the change in green or red. */
    static SpannableStringBuilder format(List<Feeds.Quote> quotes, int nameColor, int valueColor, String gap) {
        return format(quotes, nameColor, valueColor, gap, null);
    }

    /** bar: the crowded top bar, which has an icon for each index (green while it trades), or else "NIFTY" and "S&P". */
    static SpannableStringBuilder format(List<Feeds.Quote> quotes, int nameColor, int valueColor, String gap, TextView bar) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        long now = System.currentTimeMillis();
        for (Feeds.Quote q : quotes) {
            if (s.length() > 0) s.append(gap);
            CharSequence icon = bar == null ? null : icon(bar, q.name.startsWith("NIFTY") ? R.drawable.market_nifty
                    : R.drawable.market_spx, q.live(now) ? LIVE : nameColor, 1.2f);
            int dot = s.length();
            if (icon != null) s.append(icon);
            else {
                s.append("● ");   // green while the market trades and the quote is fresh, grey otherwise
                s.setSpan(new ForegroundColorSpan(q.live(now) ? LIVE : CLOSED), dot, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                s.setSpan(new android.text.style.RelativeSizeSpan(0.85f), dot, dot + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                int a = s.length();
                s.append(bar == null ? q.name : q.name.startsWith("NIFTY") ? "NIFTY" : "S&P");
                s.setSpan(new ForegroundColorSpan(nameColor), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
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
