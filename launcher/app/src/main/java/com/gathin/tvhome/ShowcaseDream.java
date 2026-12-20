package com.gathin.tvhome;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.text.Html;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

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
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * This fork's screensaver, a showcase: Wikimedia Commons landscape photos (res/raw/showcase_photos.txt) that
 * crossfade and slowly pan and zoom, under the time and date, the weather, the Nifty 50 and S&P 500 (Feeds), and a
 * rotating quote (QuoteFeed: Wikiquote, plus res/raw/showcase_quotes.txt) with a small, gently breathing sketch of who
 * said it. Every photo
 * shows its place, author and licence; a portrait shows its Commons author and licence. Photos and portraits are
 * fetched once and cached; the overlay drifts a few pixels each minute so nothing burns in.
 *
 * Inspired by the photo screensaver of github.com/samuel-fonseca/google-tv-home (MIT), whose photo list this uses.
 */
public class ShowcaseDream extends DreamService {
    private static final String TAG = "ShowcaseDream";
    private static final long PHOTO_MS = 180_000;
    private static final long FADE_MS = 2_200;
    private static final long QUOTE_MS = 60_000;
    private static final long TICK_MS = 60_000;
    private static final String UA = "TvHomeScreensaver/1.0 (personal Android TV launcher)";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Random random = new Random();
    private float density;
    private File cacheDir;

    private final ImageView[] photo = new ImageView[2];
    private final ValueAnimator[] drifts = new ValueAnimator[2];
    private int front = -1;
    private FrameLayout content;
    private TextView photoCredit;
    private ImageView wxIcon;
    private TextView wxTemp, wxLine, wxRange;
    private LinearLayout markets;
    private LinearLayout quoteCard;
    private LinearLayout tweetCard;
    private ImageView tweetAvatar, tweetBadge;
    private TextView tweetName, tweetHandle, tweetText, tweetMeta;
    private List<TweetFeed.Tweet> tweets = new ArrayList<>();
    private int tweetAt;
    private ImageView portrait;
    private TextView quoteText, quoteWho, quoteCredit;
    private ObjectAnimator breathing;

    private final List<String[]> photos = new ArrayList<>();
    private List<QuoteFeed.Quote> quotes = new ArrayList<>();
    private int photoAt, quoteAt, ticks;
    private String lastWho = "";
    private int slot, occasionAt;
    private TextView tamil;
    /** Wikiquote fetches wait between pages, so they get their own thread instead of holding up the photos. */
    private final ExecutorService feed = Executors.newSingleThreadExecutor();
    private boolean running;

    private final Runnable nextPhoto = this::showNextPhoto;
    private final Runnable nextQuote = this::showNextQuote;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            updateCards();
            Feeds.refresh(ShowcaseDream.this, main, ShowcaseDream.this::updateCards);
            if (ticks++ % 15 == 0) feed.execute(() -> {   // every 15 minutes
                QuoteFeed.refresh(ShowcaseDream.this);
                TweetFeed.refresh(ShowcaseDream.this);
                List<TweetFeed.Tweet> fresh = TweetFeed.load(ShowcaseDream.this);
                main.post(() -> tweets = fresh);
            });
            content.animate().translationX(dp(random.nextInt(21) - 10)).translationY(dp(random.nextInt(15) - 7))
                    .setDuration(1500).start();
            main.postDelayed(this, TICK_MS);
        }
    };

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);   // any key wakes the TV back to where it was
        setFullscreen(true);
        setScreenBright(true);
        density = getResources().getDisplayMetrics().density;
        cacheDir = new File(getCacheDir(), "showcase");
        //noinspection ResultOfMethodCallIgnored
        cacheDir.mkdirs();
        readList(R.raw.showcase_photos, 4, photos);
        Collections.shuffle(photos, random);
        reloadQuotes();
        tweets = TweetFeed.load(this);
        setContentView(build());
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        MorningSong.idle();   // the screensaver is not "something else watched"
        running = true;
        updateCards();
        showNextPhoto();
        showNextQuote();
        main.post(tick);
    }

    @Override
    public void onDreamingStopped() {
        stopAll();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        stopAll();
        io.shutdownNow();
        feed.shutdownNow();
        super.onDetachedFromWindow();
    }

    private void stopAll() {
        running = false;
        main.removeCallbacksAndMessages(null);
        if (breathing != null) breathing.cancel();
        for (ImageView v : photo) if (v != null) v.animate().cancel();
        for (ValueAnimator d : drifts) if (d != null) d.cancel();
    }

    private int dp(float v) { return Math.round(v * density); }

    // ---- layout ----------------------------------------------------------------------------------

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0B1220, 0xFF020306}));
        for (int i = 0; i < 2; i++) {
            photo[i] = new ImageView(this);
            photo[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo[i].setAlpha(0f);
            root.addView(photo[i], new FrameLayout.LayoutParams(-1, -1));
        }
        View top = new View(this);
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xA6000000, 0x00000000}));
        root.addView(top, new FrameLayout.LayoutParams(-1, dp(230), Gravity.TOP));
        View bottom = new View(this);
        bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xC7000000}));
        root.addView(bottom, new FrameLayout.LayoutParams(-1, dp(260), Gravity.BOTTOM));

        content = new FrameLayout(this);
        content.setPadding(dp(56), dp(40), dp(56), dp(36));
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        // Time and date, top left.
        LinearLayout clock = new LinearLayout(this);
        clock.setOrientation(LinearLayout.VERTICAL);
        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        style(time, 92, R.string.font_light, 0xFFFFFFFF);
        time.setLetterSpacing(-0.03f);
        time.setIncludeFontPadding(false);
        clock.addView(time);
        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE d MMMM");
        date.setFormat24Hour("EEEE d MMMM");
        style(date, 17, R.string.font_regular, 0xCCFFFFFF);
        date.setLetterSpacing(0.14f);
        date.setAllCaps(true);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
        dlp.topMargin = dp(10);
        dlp.leftMargin = dp(4);
        if (getResources().getBoolean(R.bool.day_outlook)) TopStrip.smallMonth(date);
        clock.addView(date, dlp);
        tamil = new TextView(this);
        style(tamil, 17, R.string.font_regular, 0xCCFFFFFF);
        tamil.setLetterSpacing(0.14f);
        tamil.setAllCaps(true);
        tamil.setVisibility(View.GONE);
        LinearLayout.LayoutParams tamilLp = new LinearLayout.LayoutParams(dlp);
        tamilLp.topMargin = dp(4);
        clock.addView(tamil, tamilLp);
        content.addView(clock, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));

        // Weather and markets, top right.
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        LinearLayout wx = card(true);
        LinearLayout wxRow = new LinearLayout(this);
        wxRow.setGravity(Gravity.CENTER_VERTICAL);
        wxIcon = new ImageView(this);
        wxRow.addView(wxIcon, new LinearLayout.LayoutParams(dp(34), dp(34)));
        wxTemp = new TextView(this);
        style(wxTemp, 40, R.string.font_light, 0xFFFFFFFF);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.leftMargin = dp(12);
        wxRow.addView(wxTemp, tlp);
        wx.addView(wxRow);
        wxLine = new TextView(this);
        style(wxLine, 15, R.string.font_medium, 0xE6FFFFFF);
        wx.addView(wxLine);
        wxRange = new TextView(this);
        style(wxRange, 13, R.string.font_regular, 0x99FFFFFF);
        wx.addView(wxRange);
        right.addView(wx, new LinearLayout.LayoutParams(dp(250), -2));
        markets = card(true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(250), -2);
        mlp.topMargin = dp(14);
        right.addView(markets, mlp);
        content.addView(right, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));

        // The quote, bottom left.
        quoteCard = new LinearLayout(this);
        quoteCard.setOrientation(LinearLayout.HORIZONTAL);
        quoteCard.setGravity(Gravity.CENTER_VERTICAL);
        quoteCard.setBackground(glass());
        quoteCard.setPadding(dp(20), dp(18), dp(26), dp(18));
        quoteCard.setAlpha(0f);
        portrait = new ImageView(this);
        portrait.setScaleType(ImageView.ScaleType.CENTER_CROP);
        portrait.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
        });
        portrait.setClipToOutline(true);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(0x40101828);
        portrait.setBackground(ring);
        quoteCard.addView(portrait, new LinearLayout.LayoutParams(dp(76), dp(76)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        quoteText = new TextView(this);
        style(quoteText, 21, R.string.font_light, 0xFFFFFFFF);
        quoteText.setLineSpacing(dp(3), 1f);
        quoteText.setMaxLines(5);
        quoteText.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(quoteText);
        quoteWho = new TextView(this);
        style(quoteWho, 14, R.string.font_medium, 0xD9FFFFFF);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-2, -2);
        wlp.topMargin = dp(10);
        words.addView(quoteWho, wlp);
        quoteCredit = new TextView(this);
        style(quoteCredit, 10, R.string.font_regular, 0x80FFFFFF);
        quoteCredit.setSingleLine(true);
        quoteCredit.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = dp(4);
        words.addView(quoteCredit, clp);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.leftMargin = dp(20);
        quoteCard.addView(words, wl);
        content.addView(quoteCard, new FrameLayout.LayoutParams(dp(600), -2, Gravity.BOTTOM | Gravity.START));
        tweetCard = buildTweetCard();
        content.addView(tweetCard, new FrameLayout.LayoutParams(dp(560), -2, Gravity.BOTTOM | Gravity.START));

        // Photo credit, bottom right.
        photoCredit = new TextView(this);
        style(photoCredit, 11, R.string.font_regular, 0x99FFFFFF);
        photoCredit.setGravity(Gravity.END);
        photoCredit.setMaxWidth(dp(300));
        content.addView(photoCredit, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END));
        return root;
    }

    private void style(TextView t, float sp, int font, int color) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        Typeface f = UiFont.get(this, font);
        t.setTypeface(f);
        t.setTextColor(color);
        t.setShadowLayer(dp(6), 0, dp(1), 0x66000000);
    }

    private GradientDrawable glass() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x75000000);
        g.setStroke(Math.max(1, dp(1)), 0x2EFFFFFF);
        g.setCornerRadius(dp(22));
        return g;
    }

    private LinearLayout card(boolean vertical) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        c.setBackground(glass());
        c.setPadding(dp(20), dp(16), dp(20), dp(16));
        return c;
    }

    // ---- weather and markets ---------------------------------------------------------------------

    private void updateCards() {
        DayCards.Day today = DayCards.outlook(this).get(0);
        boolean showTamil = getResources().getBoolean(R.bool.day_outlook) && !today.tamilDate.isEmpty();
        tamil.setVisibility(showTamil ? View.VISIBLE : View.GONE);
        if (showTamil) tamil.setText(TopStrip.tamilLine(today, tamil, 0xFFFFD08A));
        Feeds.Weather w = Feeds.weather(this);
        if (w != null) {
            wxIcon.setImageResource(w.icon());
            wxTemp.setText(Math.round(w.tempC) + "°");
            wxLine.setText(getString(R.string.weather_city) + (w.condition().isEmpty() ? "" : " · " + w.condition()));
            wxRange.setText(Double.isNaN(w.maxC) ? "" : "H " + Math.round(w.maxC) + "°   L " + Math.round(w.minC) + "°");
            ((View) wxIcon.getParent().getParent()).setVisibility(View.VISIBLE);
        } else {
            ((View) wxIcon.getParent().getParent()).setVisibility(View.GONE);
        }
        markets.removeAllViews();
        List<Feeds.Quote> q = Feeds.quotes(this);
        Feeds.Gold gold = Feeds.gold(this);
        markets.setVisibility(q.isEmpty() && gold == null ? View.GONE : View.VISIBLE);
        if (gold != null) {
            addMarket(R.drawable.market_gold, 0xFFFFD08A, getString(R.string.gold_label), gold.rate(), gold.move(), gold.change > 0);
        }
        for (int i = 0; i < q.size(); i++) {
            Feeds.Quote x = q.get(i);
            android.text.SpannableStringBuilder label = new android.text.SpannableStringBuilder("● " + x.name);
            label.setSpan(new android.text.style.ForegroundColorSpan(x.live(System.currentTimeMillis()) ? TopStrip.LIVE
                    : TopStrip.CLOSED), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            addMarket(x.name.startsWith("NIFTY") ? R.drawable.market_nifty : R.drawable.market_spx, 0xD9FFFFFF, label, x.last, (x.up() ? "▲ " : "▼ ") + x.pct(), x.up());
        }
    }

    /** One figure on the markets card: its name, then the value and how far it has moved. */
    private void addMarket(int iconRes, int iconColor, CharSequence label, String last, String move, boolean up) {
        TextView name = new TextView(this);
        style(name, 12, R.string.font_medium, 0x99FFFFFF);
        name.setLetterSpacing(0.14f);
        name.setText(label);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2);
        if (markets.getChildCount() > 0) nlp.topMargin = dp(12);
        markets.addView(name, nlp);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.BOTTOM);
        TextView value = new TextView(this);
        style(value, 22, R.string.font_regular, 0xFFFFFFFF);
        value.setText(last);
        CharSequence icon = TopStrip.icon(value, iconRes, iconColor, 1f);
        if (icon != null) value.setText(new android.text.SpannableStringBuilder(icon).append("  ").append(last));
        row.addView(value);
        TextView change = new TextView(this);
        style(change, 15, R.string.font_medium, up ? TopStrip.UP : TopStrip.DOWN);
        change.setText(move);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.leftMargin = dp(10);
        clp.bottomMargin = dp(2);
        row.addView(change, clp);
        markets.addView(row);
    }

    // ---- photos ----------------------------------------------------------------------------------

    private void showNextPhoto() {
        if (!running || photos.isEmpty()) return;
        String[] p = photos.get(photoAt++ % photos.size());
        String url = "https://commons.wikimedia.org/wiki/Special:FilePath/" + p[3] + "?width=1920";
        io.execute(() -> {
            Bitmap b = decode(fetch(url, "photo-" + Integer.toHexString(p[3].hashCode())), 1920);
            main.post(() -> {
                if (!running) return;
                if (b == null) {          // offline or refused: try the next one soon
                    main.postDelayed(nextPhoto, 4000);
                    return;
                }
                crossfadeTo(b);
                photoCredit.setText(p[0] + "\n" + getString(R.string.showcase_photo_credit, p[1], p[2]));
                main.postDelayed(nextPhoto, PHOTO_MS);
            });
        });
    }

    /** The new photo fades in over the old on the other layer, and starts its slow pan and zoom. */
    private void crossfadeTo(Bitmap b) {
        int back = front < 0 ? 0 : 1 - front;
        ImageView in = photo[back];
        in.animate().cancel();
        in.setImageBitmap(b);
        in.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        float zoomFrom = 1.04f + random.nextFloat() * 0.04f;
        float zoomTo = 1.14f + random.nextFloat() * 0.04f;
        float dx = dp(18 + random.nextInt(22)) * (random.nextBoolean() ? 1 : -1);
        float dy = dp(8 + random.nextInt(12)) * (random.nextBoolean() ? 1 : -1);
        in.setScaleX(zoomFrom);
        in.setScaleY(zoomFrom);
        in.setTranslationX(-dx);
        in.setTranslationY(-dy);
        in.setAlpha(0f);
        // The incoming photo draws above the outgoing one, and both stay under the scrims and the overlay.
        in.setTranslationZ(0f);
        if (front >= 0) photo[front].setTranslationZ(-1f);
        in.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(new AccelerateDecelerateInterpolator()).start();
        ValueAnimator drift = ValueAnimator.ofFloat(0f, 1f).setDuration(PHOTO_MS + FADE_MS * 2);
        drift.setInterpolator(new LinearInterpolator());
        drift.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            float s = zoomFrom + (zoomTo - zoomFrom) * f;
            in.setScaleX(s);
            in.setScaleY(s);
            in.setTranslationX(-dx + 2 * dx * f);
            in.setTranslationY(-dy + 2 * dy * f);
        });
        drift.start();
        drifts[back] = drift;
        if (front >= 0) {
            ImageView out = photo[front];
            out.animate().alpha(0f).setStartDelay(FADE_MS / 2).setDuration(FADE_MS).withEndAction(() -> {
                out.setImageDrawable(null);
                out.setLayerType(View.LAYER_TYPE_NONE, null);
            }).start();
        }
        front = back;
    }

    // ---- quotes ----------------------------------------------------------------------------------

    /** The whole pool, shuffled, with today's Quote of the day (when there is one) first. */
    private void reloadQuotes() {
        List<QuoteFeed.Quote> all = QuoteFeed.load(this);
        QuoteFeed.Quote qotd = !all.isEmpty() && all.get(0).source.endsWith("quote of the day") ? all.remove(0) : null;
        Collections.shuffle(all, random);
        if (qotd != null) all.add(0, qotd);
        quotes = all;
        quoteAt = 0;
    }

    private void showNextQuote() {
        if (!running) return;
        int n = slot++;
        // Today's occasion (Pradosham, a festival) comes first, then every fourth card; a tweet every third.
        // With day_outlook, tomorrow's and the day after's too, every second card.
        List<DayCards.Day> days = DayCards.outlook(this);
        List<DayCards.Occasion> occasions = new ArrayList<>();
        List<Integer> titles = new ArrayList<>();
        int[] title = {R.string.day_card_title, R.string.day_card_title_tomorrow, R.string.day_card_title_after};
        for (int i = 0; i < days.size(); i++) {
            for (DayCards.Occasion o : days.get(i).occasions) {
                occasions.add(o);
                titles.add(title[i]);
            }
        }
        if (!occasions.isEmpty() && n % (days.size() > 1 ? 2 : 4) == 0) {
            int at = occasionAt++ % occasions.size();
            showOccasion(occasions.get(at), titles.get(at));
            main.postDelayed(nextQuote, QUOTE_MS);
            return;
        }
        if (!tweets.isEmpty() && n % 3 == 2) {
            showTweet(tweets.get(tweetAt++ % tweets.size()));
            main.postDelayed(nextQuote, QUOTE_MS);
            return;
        }
        if (quoteAt >= quotes.size()) reloadQuotes();   // a round is over: new pages fetched meanwhile join in
        if (quotes.isEmpty()) return;
        // Never the same person twice in a row: take the next quote by someone else, if there is one.
        for (int i = quoteAt; i < quotes.size(); i++) {
            if (!quotes.get(i).who.equals(lastWho)) {
                Collections.swap(quotes, quoteAt, i);
                break;
            }
        }
        QuoteFeed.Quote q = quotes.get(quoteAt++);
        lastWho = q.who;
        hide(tweetCard);
        quoteCard.animate().cancel();
        quoteCard.animate().alpha(0f).setDuration(quoteCard.getAlpha() > 0 ? 450 : 0).withEndAction(() -> {
            quoteText.setText("\u201C" + q.text + "\u201D");
            quoteWho.setText(q.source.isEmpty() ? "— " + q.who : "— " + q.who + "  ·  " + q.source);
            quoteWho.setTextColor(0xD9FFFFFF);
            quoteCredit.setText(q.fromWikiquote ? getString(R.string.showcase_quote_credit) : "");
            portrait.setImageDrawable(null);
            loadPortrait(q.wiki, q.fromWikiquote);
            quoteCard.setTranslationY(dp(10));
            quoteCard.animate().alpha(1f).translationY(0f).setDuration(650).start();
        }).start();
        main.postDelayed(nextQuote, QUOTE_MS);
    }

    private void hide(View card) {
        if (card.getAlpha() == 0f) return;
        card.animate().cancel();
        card.animate().alpha(0f).setDuration(450).start();
    }

    /** A tweet in X's own layout: avatar, name, blue check, @handle and the X mark, the text, the date and likes. */
    private LinearLayout buildTweetCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2000000);
        bg.setStroke(Math.max(1, dp(1)), 0xFF2F3336);
        bg.setCornerRadius(dp(16));
        card.setBackground(bg);
        card.setPadding(dp(20), dp(16), dp(20), dp(16));
        card.setAlpha(0f);
        Typeface sans = Typeface.create("sans-serif", Typeface.NORMAL);
        Typeface sansBold = Typeface.create("sans-serif", Typeface.BOLD);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        tweetAvatar = new ImageView(this);
        tweetAvatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFF1D9BF0);
        tweetAvatar.setBackground(dot);
        tweetAvatar.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
        });
        tweetAvatar.setClipToOutline(true);
        head.addView(tweetAvatar, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout who = new LinearLayout(this);
        who.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        tweetName = new TextView(this);
        tweetName.setTypeface(sansBold);
        tweetName.setTextColor(0xFFE7E9EA);
        tweetName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        nameRow.addView(tweetName);
        tweetBadge = new ImageView(this);
        tweetBadge.setImageResource(R.drawable.ic_verified);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(17), dp(17));
        blp.leftMargin = dp(3);
        nameRow.addView(tweetBadge, blp);
        who.addView(nameRow);
        tweetHandle = new TextView(this);
        tweetHandle.setTypeface(sans);
        tweetHandle.setTextColor(0xFF71767B);
        tweetHandle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        who.addView(tweetHandle);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, -2, 1f);
        wlp.leftMargin = dp(12);
        head.addView(who, wlp);
        ImageView x = new ImageView(this);
        x.setImageResource(R.drawable.ic_x_logo);
        head.addView(x, new LinearLayout.LayoutParams(dp(20), dp(20)));
        card.addView(head);

        tweetText = new TextView(this);
        tweetText.setTypeface(sans);
        tweetText.setTextColor(0xFFE7E9EA);
        tweetText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        tweetText.setLineSpacing(dp(3), 1f);
        tweetText.setMaxLines(6);
        tweetText.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(12);
        card.addView(tweetText, tlp);
        tweetMeta = new TextView(this);
        tweetMeta.setTypeface(sans);
        tweetMeta.setTextColor(0xFF71767B);
        tweetMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-2, -2);
        mlp.topMargin = dp(12);
        card.addView(tweetMeta, mlp);
        return card;
    }

    private void showTweet(TweetFeed.Tweet t) {
        hide(quoteCard);
        tweetCard.animate().cancel();
        tweetCard.animate().alpha(0f).setDuration(tweetCard.getAlpha() > 0 ? 450 : 0).withEndAction(() -> {
            tweetName.setText(t.name);
            tweetBadge.setVisibility(t.verified ? View.VISIBLE : View.GONE);
            tweetHandle.setText("@" + t.handle);
            tweetText.setText(t.text);
            tweetMeta.setText(t.likes > 0 ? t.date + "  ·  \u2665 " + t.likesLabel() : t.date);
            tweetAvatar.setImageDrawable(null);
            if (!t.avatar.isEmpty()) {
                String url = t.avatar;
                io.execute(() -> {
                    Bitmap b = sketch(decode(fetch(url, "avatar-" + Integer.toHexString(url.hashCode())), 200));
                    main.post(() -> { if (running) tweetAvatar.setImageBitmap(b); });
                });
            }
            tweetCard.setTranslationY(dp(10));
            tweetCard.animate().alpha(1f).translationY(0f).setDuration(650).start();
        }).start();
    }

    /** "Today is Pradosham", the wish, and the day's picture (Sivan for Pradosham) as a coloured sketch. */
    private void showOccasion(DayCards.Occasion o, int titleRes) {
        hide(tweetCard);
        quoteCard.animate().cancel();
        quoteCard.animate().alpha(0f).setDuration(quoteCard.getAlpha() > 0 ? 450 : 0).withEndAction(() -> {
            quoteText.setText(TopStrip.withMoon(getString(titleRes, o.name), quoteText, 0xFFFFD08A));
            quoteWho.setText(o.wish);
            quoteWho.setTextColor(0xFFFFD08A);
            quoteCredit.setText("");
            portrait.setImageDrawable(null);
            loadPortrait(o.wiki, false, R.string.showcase_image_credit);
            quoteCard.setTranslationY(dp(10));
            quoteCard.animate().alpha(1f).translationY(0f).setDuration(650).start();
        }).start();
    }

    /** The person's Wikipedia lead photo, if it is on Commons (free licences only), with its author and licence. */
    private void loadPortrait(String title, boolean fromWikiquote) {
        loadPortrait(title, fromWikiquote, R.string.showcase_portrait_credit);
    }

    private void loadPortrait(String title, boolean fromWikiquote, int creditRes) {
        String key = "portrait-" + Integer.toHexString(title.hashCode());
        io.execute(() -> {
            String credit = "";
            byte[] bytes = null;
            File meta = new File(cacheDir, key + ".txt");
            try {
                String[] cached = meta.isFile() ? readFile(meta).split("\n", 2) : null;
                String imageUrl;
                if (cached != null && cached.length == 2) {
                    imageUrl = cached[0];
                    credit = cached[1];
                } else {
                    JSONObject summary = new JSONObject(get("https://en.wikipedia.org/api/rest_v1/page/summary/" + title));
                    JSONObject thumb = summary.optJSONObject("thumbnail");
                    imageUrl = thumb == null ? "" : thumb.optString("source");
                    if (!imageUrl.contains("/wikipedia/commons/")) imageUrl = "";   // a local, possibly non-free file
                    if (!imageUrl.isEmpty()) credit = commonsCredit(imageUrl);
                    try (FileOutputStream out = new FileOutputStream(meta)) {
                        out.write((imageUrl + "\n" + credit).getBytes(StandardCharsets.UTF_8));
                    }
                }
                if (!imageUrl.isEmpty()) bytes = fetch(imageUrl, key);
            } catch (Exception e) {
                Log.w(TAG, "portrait " + title + ": " + e);
            }
            Bitmap b = sketch(decode(bytes, 240));
            String c = credit;
            main.post(() -> {
                if (!running) return;
                portrait.setImageBitmap(b);
                String portraitCredit = b == null || c.isEmpty() ? "" : getString(creditRes, c);
                String quoteCredit2 = fromWikiquote ? getString(R.string.showcase_quote_credit) : "";
                quoteCredit.setText(portraitCredit.isEmpty() ? quoteCredit2
                        : quoteCredit2.isEmpty() ? portraitCredit : portraitCredit + "  ·  " + quoteCredit2);
                if (breathing != null) breathing.cancel();
                if (b != null) {
                    breathing = ObjectAnimator.ofFloat(portrait, View.SCALE_X, 1f, 1.07f);
                    breathing.setRepeatCount(ValueAnimator.INFINITE);
                    breathing.setRepeatMode(ValueAnimator.REVERSE);
                    breathing.setDuration(2600);
                    breathing.addUpdateListener(a -> portrait.setScaleY(portrait.getScaleX()));
                    breathing.start();
                }
            });
        });
    }

    /** "Matthew Yohe, CC BY-SA 3.0" from the Commons file page of an upload.wikimedia.org thumbnail URL. */
    private static String commonsCredit(String imageUrl) throws Exception {
        String path = imageUrl.substring(imageUrl.indexOf("/commons/") + "/commons/".length());
        String[] parts = path.split("/");
        String file = parts[0].equals("thumb") ? parts[3] : parts[2];
        JSONObject pages = new JSONObject(get("https://commons.wikimedia.org/w/api.php?action=query&format=json"
                + "&prop=imageinfo&iiprop=extmetadata&titles=File:" + file)).getJSONObject("query").getJSONObject("pages");
        JSONObject meta = pages.getJSONObject(pages.keys().next()).getJSONArray("imageinfo").getJSONObject(0)
                .getJSONObject("extmetadata");
        String artist = Html.fromHtml(meta.optJSONObject("Artist") == null ? ""
                : meta.getJSONObject("Artist").optString("value"), Html.FROM_HTML_MODE_LEGACY).toString().trim();
        String license = meta.optJSONObject("LicenseShortName") == null ? ""
                : meta.getJSONObject("LicenseShortName").optString("value");
        if (artist.length() > 60) artist = artist.substring(0, 60) + "…";
        return artist.isEmpty() ? license : artist + ", " + license;
    }

    // ---- files and network -----------------------------------------------------------------------

    private void readList(int raw, int fields, List<String[]> out) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getResources().openRawResource(raw),
                StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("#") || line.trim().isEmpty()) continue;
                String[] f = line.split("\\|", -1);
                if (f.length >= fields) out.add(f);
            }
        } catch (Exception e) {
            Log.w(TAG, "list " + raw + ": " + e);
        }
    }

    private byte[] fetch(String url, String cacheKey) {
        File f = new File(cacheDir, cacheKey + ".img");
        if (f.isFile() && f.length() > 0) {
            try (InputStream in = new FileInputStream(f)) {
                return readAll(in, 8 << 20);
            } catch (Exception ignored) {
                // fetch it again
            }
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", UA);
            if (c.getResponseCode() != 200) return null;
            byte[] bytes;
            try (InputStream in = c.getInputStream()) {
                bytes = readAll(in, 8 << 20);
            }
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(bytes);
            }
            return bytes;
        } catch (Exception e) {
            Log.w(TAG, "fetch " + url + ": " + e);
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", UA);
            if (c.getResponseCode() != 200) throw new java.io.IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                return new String(readAll(in, 1 << 20), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    private static String readFile(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            return new String(readAll(in, 1 << 16), StandardCharsets.UTF_8);
        }
    }

    private static byte[] readAll(InputStream in, int max) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new java.io.IOException("too large");
        }
        return out.toByteArray();
    }

    /** The portrait as a coloured sketch (Sketch), so a face reads as an illustration, not a photograph. */
    private static Bitmap sketch(Bitmap photo) {
        if (photo == null) return null;
        int w = photo.getWidth(), h = photo.getHeight();
        int[] px = new int[w * h];
        photo.getPixels(px, 0, w, 0, 0, w, h);
        return Bitmap.createBitmap(Sketch.colour(px, w, h), w, h, Bitmap.Config.ARGB_8888);
    }

    private static Bitmap decode(byte[] bytes, int targetW) {
        if (bytes == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        if (o.outWidth <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= targetW) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        d.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, d);
    }
}
