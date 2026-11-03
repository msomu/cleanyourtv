package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.TextView;

/**
 * This fork's light theme: from sunrise to sunset at config.xml latitude/longitude (TopStrip.isDay) Home is light
 * (a pale background, dark text, light pills and dock band), and dark the rest of the time. The look is decided
 * when Home is created; TopStrip's minute tick recreates Home when the sun crosses the horizon.
 *
 * For checking the other look on the TV: {@code am start -n com.gathin.tvhome/.MainActivity --es fork_theme light}
 * (or dark, or auto). The override lasts until the launcher's process ends.
 */
final class DayTheme {
    private DayTheme() {}

    static final int INK = 0xFF1C1C1E;
    static final int PAPER_TOP = 0xFFF6F7F9;
    static final int PAPER_BOTTOM = 0xFFE4E8EE;

    /** "light", "dark", or null for the sun. */
    static String override;
    /** The look Home was last built with, or null before the first. */
    static Boolean applied;

    static boolean light(Context c) {
        if ("light".equals(override)) return true;
        if ("dark".equals(override)) return false;
        return TopStrip.isDay(c);
    }

    /** Before any tile is bound or the highlight drawn: the defaults those read. */
    static void prepare(boolean light) {
        applied = light;
        AppAdapter.nameColor = light ? 0xE61C1C1E : 0;
        GlassView.defaultAccent = light ? 0xFF3A3A3C : 0;
    }

    /** Recolours what is already on Home. Does nothing for the dark theme (the layouts are dark). */
    static void apply(Activity a, boolean light, View root, TextView heroName, DockDecoration dock, GlassView glass,
            TopStrip strip, ContinueWatching cw, View... pills) {
        if (!light) return;
        float d = a.getResources().getDisplayMetrics().density;
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{PAPER_TOP, PAPER_BOTTOM}));
        color(a, R.id.greeting, 0x991C1C1E);
        color(a, R.id.clock, INK);
        color(a, R.id.ampm, 0xB31C1C1E);
        color(a, R.id.date, 0xA61C1C1E);
        View divider = a.findViewById(R.id.clockDivider);
        if (divider != null) divider.setBackgroundColor(0x331C1C1E);
        if (heroName != null) heroName.setTextColor(INK);
        if (dock != null) dock.setLightTheme();
        if (glass != null) glass.setAccent(0);
        if (strip != null) strip.setLight();
        if (cw != null) cw.setLight();

        ColorStateList ink = new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFFFFFFFF, INK});
        for (View v : pills) {
            if (!(v instanceof TextView)) continue;
            TextView pill = (TextView) v;
            StateListDrawable bg = new StateListDrawable();
            GradientDrawable focused = new GradientDrawable();
            focused.setColor(INK);
            focused.setCornerRadius(21 * d);
            GradientDrawable rest = new GradientDrawable();
            rest.setColor(0x14000000);
            rest.setStroke(Math.round(d), 0x1F000000);
            rest.setCornerRadius(21 * d);
            bg.addState(new int[]{android.R.attr.state_focused}, focused);
            bg.addState(new int[]{}, rest);
            pill.setBackground(bg);
            pill.setTextColor(ink);
            // The Wi-Fi icon keeps its own status colour (wifi_status_color: green, orange or red).
            if (pill.getId() != R.id.btnWifi) pill.setCompoundDrawableTintList(ink);
        }
    }

    private static void color(Activity a, int id, int argb) {
        View v = a.findViewById(id);
        if (v instanceof TextView) ((TextView) v).setTextColor(argb);
    }
}
