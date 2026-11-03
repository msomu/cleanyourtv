package com.gathin.tvhome;

import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * This fork: the greeting keeps "GOOD EVENING," and the name after it rolls upwards to the next one every
 * ROLL_MS (config.xml greeting_names). The greeting TextView is moved into a small row with a clipped window
 * beside it, where two TextViews in the greeting's own style take turns.
 */
final class NameRoller {
    static final long ROLL_MS = 10_000;

    private final TextView greeting;
    private final String[] names;
    private final TextView[] slot = new TextView[2];
    private final FrameLayout window;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int shown;
    private int at;
    private boolean running;

    private final Runnable roll = new Runnable() {
        @Override public void run() {
            if (!running) return;
            next();
            handler.postDelayed(this, ROLL_MS);
        }
    };

    NameRoller(TextView greeting, String[] names) {
        this.greeting = greeting;
        this.names = names;
        float d = greeting.getResources().getDisplayMetrics().density;

        ViewGroup parent = (ViewGroup) greeting.getParent();
        int index = parent.indexOfChild(greeting);
        ViewGroup.LayoutParams original = greeting.getLayoutParams();
        parent.removeViewAt(index);
        LinearLayout row = new LinearLayout(greeting.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setVisibility(greeting.getVisibility());
        parent.addView(row, index, original);
        greeting.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        if (original instanceof ViewGroup.MarginLayoutParams) {
            // The row carries the greeting's margins now.
            ((LinearLayout.LayoutParams) greeting.getLayoutParams()).setMargins(0, 0, 0, 0);
        }
        row.addView(greeting);

        window = new FrameLayout(greeting.getContext());
        window.setClipChildren(true);
        window.setClipToPadding(true);
        for (int i = 0; i < 2; i++) {
            TextView t = new TextView(greeting.getContext());
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, greeting.getTextSize());
            t.setTypeface(greeting.getTypeface());
            t.setLetterSpacing(greeting.getLetterSpacing());
            t.setSingleLine(true);
            t.setAllCaps(true);   // after setSingleLine, which would replace the caps transformation
            t.setIncludeFontPadding(greeting.getIncludeFontPadding());
            slot[i] = t;
            window.addView(t, new FrameLayout.LayoutParams(-2, -2));
        }
        slot[0].setText(names[0]);
        slot[1].setAlpha(0f);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-2, -2);
        wlp.leftMargin = Math.round(7 * d);
        row.addView(window, wlp);
        recolor();
    }

    /**
     * The greeting for this hour: night owl after midnight, morning from 5, noon at 12, afternoon from 13,
     * evening from 17, night from 21.
     */
    static int greetingFor(int hour) {
        if (hour < 5) return R.string.fork_greet_night_owl;
        if (hour < 12) return R.string.good_morning;
        if (hour < 13) return R.string.fork_greet_noon;
        if (hour < 17) return R.string.good_afternoon;
        if (hour < 21) return R.string.good_evening;
        return R.string.good_night;
    }

    /** The names follow the greeting's colour (light or dark theme, festival). */
    void recolor() {
        int c = greeting.getCurrentTextColor();
        for (TextView t : slot) t.setTextColor(c);
    }

    void start() {
        if (running || names.length < 2) return;
        running = true;
        handler.postDelayed(roll, ROLL_MS);
    }

    void stop() {
        running = false;
        handler.removeCallbacks(roll);
        for (TextView t : slot) t.animate().cancel();
        slot[shown].setTranslationY(0f);
        slot[shown].setAlpha(1f);
        slot[1 - shown].setAlpha(0f);
    }

    private void next() {
        recolor();
        at = (at + 1) % names.length;
        TextView out = slot[shown];
        TextView in = slot[1 - shown];
        float h = Math.max(out.getHeight(), 1);
        in.animate().cancel();
        out.animate().cancel();
        in.setText(names[at]);
        in.setTranslationY(h);
        in.setAlpha(0f);
        // The window takes the wider name's width while both are there, then the new one's.
        in.animate().translationY(0f).alpha(1f).setDuration(520).setInterpolator(new DecelerateInterpolator()).start();
        out.animate().translationY(-h).alpha(0f).setDuration(420).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> out.setText("")).start();
        shown = 1 - shown;
    }
}
