package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Continue watching row (this fork only): Android TV's Watch Next table, read with READ_TV_LISTINGS each time
 * Home comes back, filtered and ordered by WatchNextRows, shown as a sideways row of 16:9 posters between the top
 * bar and the dock. The focused card grows a little, its poster fills the screen behind Home with a slow zoom, and
 * the shelf above the dock shows its title. With more cards than fit on screen the row is a carousel: after the
 * last card the first comes round again. OK opens the row's own episode or film in its app.
 *
 * Posters are https URLs from the apps' CDNs, so this needs INTERNET; they are cached on disk.
 */
final class ContinueWatching {
    private static final String TAG = "ContinueWatching";
    private static final Uri WATCH_NEXT = Uri.parse("content://android.media.tv/watch_next_program");
    private static final String[] COLUMNS = {"package_name", "title", "season_display_number",
            "episode_display_number", "episode_title", "watch_next_type", "last_engagement_time_utc_millis",
            "last_playback_position_millis", "duration_millis", "poster_art_uri", "intent_uri"};
    static final int LIMIT = 15;
    /** watch_next_type for this fork's morning song card (MorningSong), which is no Watch Next row. */
    static final int MORNING_SONG = 99;
    /** watch_next_type for the dinner-time show card: its poster is a logo, shown whole on a dark card. */
    static final int DINNER_SHOW = 98;
    private static final String NETFLIX = "com.netflix.ninja";
    private static final String YOUTUBE = "com.google.android.youtube.tv";
    static final int MAX_RUN = 2;
    static final int MAX_AGE_DAYS = 120;
    /** Shorter limits per app: a YouTube video watched more than three days ago is not "continue watching". */
    static final java.util.Map<String, Integer> MAX_AGE_DAYS_BY_APP =
            java.util.Collections.singletonMap("com.google.android.youtube.tv", 3);
    /** Below this many cards the row stops at its ends: a carousel of three would show a card twice. */
    private static final int CAROUSEL_MIN = 5;
    private static final int LAPS = 1000;

    interface Host {
        /** A card took focus: hide the dock's highlight and show this title on the shelf. */
        void onContinueFocused(String title);
        /** Up from the row. */
        void onContinueUp();
        /** Down from the row. */
        void onContinueDown();
    }

    private final Activity activity;
    private final Host host;
    private final float density;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> cards = new LruCache<String, Bitmap>(10 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private final File diskDir;

    private final RecyclerView row;
    private final ImageView backdrop;
    private final View scrim;
    private final Adapter adapter = new Adapter();
    private List<WatchNextRows.Row> items = new ArrayList<>();
    private String signature = "";
    private int lastPosition = -1;
    private boolean shown = true;
    private boolean asked;
    private String backdropUrl;
    private int generation;
    private int metaColor = 0xE6FFFFFF;
    private int cardColor = 0xFF1C1C1E;

    final int cardW, cardH, gap, keyline, top;

    ContinueWatching(Activity activity, FrameLayout root, View behindContent, View aboveContent, Host host) {
        this.activity = activity;
        this.host = host;
        this.density = activity.getResources().getDisplayMetrics().density;
        diskDir = new File(activity.getCacheDir(), "continue-posters");
        //noinspection ResultOfMethodCallIgnored
        diskDir.mkdirs();
        cardW = dp(176);
        cardH = dp(99);
        gap = dp(30);
        keyline = dp(66);
        top = dp(112);

        // Behind the content: the focused card's poster, and a scrim that keeps the clock and the dock readable.
        backdrop = new ImageView(activity);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setAlpha(0f);
        backdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrim = new View(activity);
        GradientDrawable side = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xE6000000, 0x99000000, 0x4D000000});
        GradientDrawable bottom = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x80000000, 0x00000000, 0xCC000000, 0xF2000000});
        scrim.setBackground(new LayerDrawable(new Drawable[]{side, bottom}));
        scrim.setAlpha(0f);
        int at = root.indexOfChild(behindContent) + 1;
        root.addView(backdrop, at, new FrameLayout.LayoutParams(-1, -1));
        root.addView(scrim, at + 1, new FrameLayout.LayoutParams(-1, -1));

        row = new RecyclerView(activity);
        row.setLayoutManager(new KeylineLayoutManager(activity, keyline));
        row.setAdapter(adapter);
        row.setClipToPadding(false);
        row.setClipChildren(false);
        row.setOverScrollMode(View.OVER_SCROLL_NEVER);
        row.setItemAnimator(null);
        row.setPadding(keyline, dp(8), dp(56), 0);
        row.setVisibility(View.GONE);
        row.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, dp(8) + Math.round(cardH * 1.1f) + dp(44));
        lp.topMargin = top;
        root.addView(row, root.indexOfChild(aboveContent), lp);
    }

    private int dp(float v) { return Math.round(v * density); }

    /** This fork's light theme (DayTheme): dark meta text, pale empty cards, a pale scrim over the poster. */
    void setLight() {
        metaColor = 0xE61C1C1E;
        cardColor = 0xFFDADDE3;
        int p = 0x00F6F7F9;
        GradientDrawable side = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xEB000000 | p, 0xB3000000 | p, 0x59000000 | p});
        GradientDrawable bottom = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x99000000 | p, 0x00000000 | p, 0xD9000000 | p, 0xF5000000 | p});
        scrim.setBackground(new LayerDrawable(new Drawable[]{side, bottom}));
    }

    boolean hasItems() { return !items.isEmpty() && row.getVisibility() == View.VISIBLE; }

    boolean hasFocus() { return row.hasFocus(); }

    /** Read the table again (Home came back). Rebinds only when the cards changed. */
    void refresh() {
        if (activity.checkSelfPermission("android.permission.READ_TV_LISTINGS") != PackageManager.PERMISSION_GRANTED) {
            if (!asked) {
                asked = true;
                activity.requestPermissions(new String[]{"android.permission.READ_TV_LISTINGS"}, 4711);
            }
            return;
        }
        Context app = activity.getApplicationContext();
        io.execute(() -> {
            List<WatchNextRows.Row> picked;
            try {
                List<WatchNextRows.Row> all = read(app);
                String video = app.getString(R.string.morning_song_video);
                long sixToday = java.time.LocalDate.now().atTime(MorningSong.FROM).atZone(java.time.ZoneId.systemDefault())
                        .toInstant().toEpochMilli();
                for (WatchNextRows.Row r : all) {   // played in YouTube this morning, however it was started
                    if (r.pkg.equals(YOUTUBE) && r.intentUri.contains(video) && r.lastEngaged >= sixToday) {
                        MorningSong.dismissToday(app);
                    }
                }
                picked = WatchNextRows.pick(all, System.currentTimeMillis(), MAX_AGE_DAYS,
                        MAX_AGE_DAYS_BY_APP, LIMIT, MAX_RUN);
                if (MorningSong.showNow(app)) {
                    List<WatchNextRows.Row> withSong = new ArrayList<>();
                    withSong.add(new WatchNextRows.Row(YOUTUBE, app.getString(R.string.morning_song_title), "", "", "",
                            MORNING_SONG, System.currentTimeMillis(), 0, 0,
                            "https://i.ytimg.com/vi/" + video + "/maxresdefault.jpg",
                            "https://www.youtube.com/watch?v=" + video + "&list=" + app.getString(R.string.morning_song_list)));
                    for (WatchNextRows.Row r : picked) {
                        if (!(r.pkg.equals(YOUTUBE) && r.intentUri.contains(video))) withSong.add(r);
                    }
                    picked = withSong.size() > LIMIT ? withSong.subList(0, LIMIT) : withSong;
                }
                if (MorningSong.showNow(app, MorningSong.DINNER)) {
                    List<WatchNextRows.Row> withShow = new ArrayList<>();
                    withShow.add(new WatchNextRows.Row(NETFLIX, app.getString(R.string.dinner_show_title), "", "", "",
                            DINNER_SHOW, System.currentTimeMillis(), 0, 0, app.getString(R.string.dinner_show_poster),
                            app.getString(R.string.dinner_show_intent)));
                    withShow.addAll(picked);
                    picked = withShow.size() > LIMIT ? withShow.subList(0, LIMIT) : withShow;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "Watch Next not readable: " + e);
                return;
            }
            List<WatchNextRows.Row> usable = new ArrayList<>();
            PackageManager pm = app.getPackageManager();
            for (WatchNextRows.Row r : picked) if (enabled(pm, r.pkg)) usable.add(r);
            StringBuilder sig = new StringBuilder();
            for (WatchNextRows.Row r : usable) {
                boolean pinned = r.type == MORNING_SONG || r.type == DINNER_SHOW;
                sig.append(r.showKey()).append(pinned ? 0 : r.lastEngaged).append(r.position).append('|');
            }
            String s = sig.toString();
            main.post(() -> apply(usable, s));
        });
    }

    private static boolean enabled(PackageManager pm, String pkg) {
        try {
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            return info.enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static List<WatchNextRows.Row> read(Context context) {
        List<WatchNextRows.Row> out = new ArrayList<>();
        try (Cursor c = context.getContentResolver().query(WATCH_NEXT, COLUMNS, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                out.add(new WatchNextRows.Row(c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                        c.getString(4), c.isNull(5) ? -1 : c.getInt(5), c.isNull(6) ? 0 : c.getLong(6),
                        c.isNull(7) ? 0 : c.getLong(7), c.isNull(8) ? 0 : c.getLong(8), c.getString(9),
                        c.getString(10)));
            }
        }
        return out;
    }

    private void apply(List<WatchNextRows.Row> rows, String sig) {
        if (activity.isDestroyed()) return;
        morningShown = false;
        dinnerShown = false;
        for (WatchNextRows.Row r : rows) {
            if (r.type == MORNING_SONG) morningShown = true;
            if (r.type == DINNER_SHOW) dinnerShown = true;
        }
        main.removeCallbacks(morningCheck);
        main.postDelayed(morningCheck, 60_000);
        if (sig.equals(signature)) return;
        boolean hadFocus = row.hasFocus();
        int keep = items.isEmpty() || lastPosition < 0 ? 0 : lastPosition % items.size();
        signature = sig;
        items = rows;
        adapter.notifyDataSetChanged();
        if (items.isEmpty()) {
            row.setVisibility(View.GONE);
            hideBackdrop();
            if (hadFocus) host.onContinueDown();
            return;
        }
        row.setVisibility(View.VISIBLE);
        row.setAlpha(shown ? 1f : 0f);
        lastPosition = startPosition() + Math.min(keep, items.size() - 1);
        ((LinearLayoutManager) row.getLayoutManager()).scrollToPositionWithOffset(lastPosition, 0);
        if (hadFocus) focus();
    }

    private boolean carousel() { return items.size() >= CAROUSEL_MIN; }

    private int startPosition() { return carousel() ? items.size() * (LAPS / 2) : 0; }

    /** Focus the card last focused (or the first). */
    void focus() {
        if (items.isEmpty()) return;
        if (lastPosition < 0) lastPosition = startPosition();
        RecyclerView.ViewHolder vh = row.findViewHolderForAdapterPosition(lastPosition);
        if (vh != null) {
            vh.itemView.findViewWithTag("card").requestFocus();
            return;
        }
        ((LinearLayoutManager) row.getLayoutManager()).scrollToPositionWithOffset(lastPosition, 0);
        row.post(() -> {
            RecyclerView.ViewHolder again = row.findViewHolderForAdapterPosition(lastPosition);
            if (again != null) again.itemView.findViewWithTag("card").requestFocus();
        });
    }

    /** The row is hidden while the grid is scrolled down under it. */
    void setShown(boolean show) {
        if (show == shown) return;
        shown = show;
        row.animate().cancel();
        row.animate().alpha(show ? 1f : 0f).setDuration(show ? 220 : 140).start();
    }

    /** Focus left the row: the poster behind Home fades away. */
    void onFocusLeft() { hideBackdrop(); }

    private boolean morningShown, dinnerShown;
    private final Runnable morningCheck = new Runnable() {
        @Override public void run() {
            if (MorningSong.showNow(activity) != morningShown
                    || MorningSong.showNow(activity, MorningSong.DINNER) != dinnerShown) refresh();
            main.postDelayed(this, 60_000);
        }
    };

    void stop() {
        main.removeCallbacks(morningCheck);
        backdrop.animate().cancel();
        scrim.animate().cancel();
    }

    private void hideBackdrop() {
        backdropUrl = null;
        backdrop.animate().cancel();
        backdrop.animate().alpha(0f).setDuration(250).start();
        scrim.animate().cancel();
        scrim.animate().alpha(0f).setDuration(250).start();
    }

    private void showBackdrop(WatchNextRows.Row r) {
        if (r.type == DINNER_SHOW) {   // a logo, not a picture to fill the screen with
            hideBackdrop();
            return;
        }
        String url = r.poster;
        if (url.isEmpty() || url.equals(backdropUrl)) return;
        backdropUrl = url;
        int gen = ++generation;
        io.execute(() -> {
            Bitmap big = decode(fetch(url), 960, Bitmap.Config.RGB_565);
            main.post(() -> {
                if (gen != generation || big == null || !url.equals(backdropUrl)) return;
                backdrop.animate().cancel();
                backdrop.setImageBitmap(big);
                backdrop.setAlpha(0f);
                backdrop.setScaleX(1f);
                backdrop.setScaleY(1f);
                backdrop.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                backdrop.animate().alpha(0.6f).setDuration(450).setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> {
                            if (gen != generation) return;
                            // A slow zoom, the stand-in for a trailer: one GPU-scaled layer, nothing redrawn.
                            backdrop.animate().scaleX(1.08f).scaleY(1.08f).setDuration(18000)
                                    .setInterpolator(new LinearInterpolator()).start();
                        }).start();
                scrim.animate().cancel();
                scrim.animate().alpha(1f).setDuration(300).start();
            });
        });
    }

    // ---- launching -------------------------------------------------------------------------------

    private void open(WatchNextRows.Row r) {
        if (r.type == MORNING_SONG) MorningSong.dismissToday(activity);
        if (r.type == DINNER_SHOW) MorningSong.dismissToday(activity, MorningSong.DINNER);
        Intent intent = null;
        try {
            if (r.intentUri.startsWith("intent:") || r.intentUri.contains("#Intent;")) {
                intent = Intent.parseUri(r.intentUri, Intent.URI_INTENT_SCHEME);
                intent.setSelector(null);
                ComponentName c = intent.getComponent();
                if (c != null && !c.getPackageName().equals(r.pkg)) intent.setComponent(null);
                intent.setPackage(r.pkg);
            } else {
                intent = new Intent(Intent.ACTION_VIEW, Uri.parse(r.intentUri)).setPackage(r.pkg);
            }
        } catch (Exception e) {
            Log.w(TAG, "bad intent_uri from " + r.pkg + ": " + e);
        }
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                activity.startActivity(intent);
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                Log.w(TAG, "could not open the row in " + r.pkg + ": " + e);
            }
        }
        PackageManager pm = activity.getPackageManager();
        Intent launch = pm.getLeanbackLaunchIntentForPackage(r.pkg);
        if (launch == null) launch = pm.getLaunchIntentForPackage(r.pkg);
        if (launch != null) activity.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ---- posters ---------------------------------------------------------------------------------

    /** The poster's bytes, from the disk cache or the network; null on failure. Called off the main thread. */
    private byte[] fetch(String url) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return null;
        File f = new File(diskDir, Integer.toHexString(url.hashCode()) + "-" + url.length());
        if (f.isFile()) {
            try (InputStream in = new java.io.FileInputStream(f)) {
                return readAll(in);
            } catch (Exception ignored) {
                // fall through to the network
            }
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 9; Android TV) TvHome");
            if (conn.getResponseCode() != 200) return null;
            byte[] bytes;
            try (InputStream in = conn.getInputStream()) {
                bytes = readAll(in);
            }
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(bytes);
            } catch (Exception ignored) {
                // no cache this time
            }
            return bytes;
        } catch (Exception e) {
            return null;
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
            if (out.size() > 6 * 1024 * 1024) throw new java.io.IOException("poster too large");
        }
        return out.toByteArray();
    }

    private static Bitmap decode(byte[] bytes, int targetW, Bitmap.Config config) {
        if (bytes == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        if (o.outWidth <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= targetW) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        d.inPreferredConfig = config;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, d);
    }

    // ---- the row ---------------------------------------------------------------------------------

    /** Puts the focused card on the keyline instead of scrolling it just into view, so the row moves under it. */
    private static final class KeylineLayoutManager extends LinearLayoutManager {
        private final int keyline;

        KeylineLayoutManager(Context c, int keyline) {
            super(c, RecyclerView.HORIZONTAL, false);
            this.keyline = keyline;
        }

        @Override
        public boolean requestChildRectangleOnScreen(RecyclerView parent, View child, Rect rect, boolean immediate,
                boolean focusedChildVisible) {
            int dx = child.getLeft() - keyline;
            if (dx == 0) return false;
            if (immediate) parent.scrollBy(dx, 0);
            else parent.smoothScrollBy(dx, 0, new DecelerateInterpolator(1.6f));
            return true;
        }
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @Override public int getItemCount() {
            if (items.isEmpty()) return 0;
            return carousel() ? items.size() * LAPS : items.size();
        }

        @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) { return new Holder(parent.getContext()); }

        @Override public void onBindViewHolder(Holder h, int position) { h.bind(items.get(position % items.size())); }
    }

    private final class Holder extends RecyclerView.ViewHolder {
        final FrameLayout card;
        final ImageView poster;
        final TextView fallback;
        final View progress;
        final View progressTrack;
        final ImageView appIcon;
        final TextView meta;
        WatchNextRows.Row bound;

        Holder(Context c) {
            super(new FrameLayout(c));
            FrameLayout item = (FrameLayout) itemView;
            item.setClipChildren(false);
            item.setClipToPadding(false);
            RecyclerView.LayoutParams ilp = new RecyclerView.LayoutParams(cardW, -1);
            ilp.rightMargin = gap;
            item.setLayoutParams(ilp);

            card = new FrameLayout(c);
            card.setTag("card");
            card.setFocusable(true);
            card.setClickable(true);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(cardColor);
            bg.setCornerRadius(dp(12));
            card.setBackground(bg);
            card.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
                }
            });
            card.setClipToOutline(true);
            item.addView(card, new FrameLayout.LayoutParams(cardW, cardH));

            poster = new ImageView(c);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(poster, new FrameLayout.LayoutParams(-1, -1));

            fallback = new TextView(c);
            fallback.setTextColor(metaColor);
            fallback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            fallback.setTypeface(UiFont.get(c, R.string.font_medium));
            fallback.setGravity(Gravity.CENTER);
            fallback.setPadding(dp(10), dp(10), dp(10), dp(10));
            fallback.setMaxLines(3);
            card.addView(fallback, new FrameLayout.LayoutParams(-1, -1));

            appIcon = new ImageView(c);
            FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP | Gravity.START);
            alp.leftMargin = dp(8);
            alp.topMargin = dp(8);
            card.addView(appIcon, alp);

            progressTrack = new View(c);
            progressTrack.setBackgroundColor(0x59FFFFFF);
            FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM);
            card.addView(progressTrack, tlp);
            progress = new View(c);
            progress.setBackgroundColor(Color.WHITE);
            card.addView(progress, new FrameLayout.LayoutParams(0, dp(4), Gravity.BOTTOM | Gravity.START));

            meta = new TextView(c);
            meta.setTextColor(metaColor);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            meta.setTypeface(UiFont.get(c, R.string.font_medium));
            meta.setSingleLine(true);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            meta.setAlpha(0f);
            FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(Math.round(cardW * 1.6f), -2, Gravity.TOP | Gravity.START);
            mlp.topMargin = Math.round(cardH * 1.05f) + dp(10);
            item.addView(meta, mlp);

            card.setOnClickListener(v -> { if (bound != null) open(bound); });
            card.setOnKeyListener((v, code, e) -> {
                if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_UP) { host.onContinueUp(); return true; }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) { host.onContinueDown(); return true; }
                if (!carousel() && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                    int pos = getBindingAdapterPosition();
                    return code == KeyEvent.KEYCODE_DPAD_LEFT ? pos <= 0 : pos >= items.size() - 1;
                }
                return false;
            });
            card.setOnFocusChangeListener((v, focused) -> {
                card.animate().cancel();
                card.setPivotX(0f);
                card.setPivotY(cardH / 2f);
                card.animate().scaleX(focused ? 1.1f : 1f).scaleY(focused ? 1.1f : 1f)
                        .translationZ(focused ? dp(8) : 0f).setDuration(focused ? 180 : 120)
                        .setInterpolator(new DecelerateInterpolator()).start();
                card.setForeground(focused ? focusRing() : null);
                meta.animate().cancel();
                meta.animate().alpha(focused ? 1f : 0f).setDuration(focused ? 200 : 100).start();
                if (focused && bound != null) {
                    lastPosition = getBindingAdapterPosition();
                    host.onContinueFocused(bound.title);
                    showBackdrop(bound);
                }
            });
        }

        private Drawable focusRing() {
            GradientDrawable ring = new GradientDrawable();
            ring.setColor(Color.TRANSPARENT);
            ring.setCornerRadius(dp(12));
            ring.setStroke(dp(2), 0xF2FFFFFF);
            return ring;
        }

        void bind(WatchNextRows.Row r) {
            bound = r;
            PackageManager pm = activity.getPackageManager();
            CharSequence appName = r.pkg;
            Drawable icon = null;
            try {
                ApplicationInfo info = pm.getApplicationInfo(r.pkg, 0);
                appName = pm.getApplicationLabel(info);
                icon = pm.getApplicationIcon(info);
            } catch (PackageManager.NameNotFoundException ignored) {
                // gone since the read: the next refresh drops it
            }
            appIcon.setImageDrawable(icon);
            double p = r.progress();
            if (p > 0) {
                progressTrack.setVisibility(View.VISIBLE);
                progress.setVisibility(View.VISIBLE);
                ViewGroup.LayoutParams lp = progress.getLayoutParams();
                lp.width = Math.max(dp(4), (int) Math.round(cardW * p));
                progress.setLayoutParams(lp);
            } else {
                progressTrack.setVisibility(View.GONE);
                progress.setVisibility(View.GONE);
            }
            StringBuilder m = new StringBuilder(appName);
            if (!r.episodeLabel().isEmpty()) m.append("  ·  ").append(r.episodeLabel());
            if (r.type == MORNING_SONG) m = new StringBuilder(activity.getString(R.string.morning_song_label));
            else if (r.type == DINNER_SHOW) m = new StringBuilder(activity.getString(R.string.dinner_show_label));
            else if (r.type == 2) m.append("  ·  ").append(activity.getString(R.string.cw_new_episode));
            else if (p > 0) m.append("  ·  ").append(activity.getString(R.string.cw_watched, (int) Math.round(p * 100)));
            meta.setText(m);

            boolean logo = r.type == DINNER_SHOW;
            poster.setScaleType(logo ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
            int pad = logo ? dp(22) : 0;
            poster.setPadding(pad, pad, pad, pad);
            fallback.setText(r.title);
            fallback.setVisibility(View.VISIBLE);
            poster.setImageDrawable(null);
            Bitmap cached = cards.get(r.poster);
            if (cached != null) {
                poster.setImageBitmap(cached);
                fallback.setVisibility(View.GONE);
                return;
            }
            String url = r.poster;
            io.execute(() -> {
                Bitmap b = decode(fetch(url), cardW, Bitmap.Config.ARGB_8888);
                if (b == null) return;
                main.post(() -> {
                    cards.put(url, b);
                    if (bound != null && url.equals(bound.poster)) {
                        poster.setImageBitmap(b);
                        fallback.setVisibility(View.GONE);
                    }
                });
            });
        }
    }
}
