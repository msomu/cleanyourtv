package com.gathin.tvhome;

/**
 * Turns a photo into a coloured sketch for the screensaver's portraits (ShowcaseDream), so a face reads as an
 * illustration instead of a photograph: the colours softened, flattened to a few levels and washed with a warm
 * paper tone, with pencil lines on top. The lines are the classic pencil-sketch recipe: grey (softened a little,
 * so JPEG noise in dark clothes does not turn into scribble), invert, blur, colour-dodge the blur over the grey
 * (edges stay, flat areas go to paper). Plain int[] maths on a small bitmap, unit-tested in SketchTest.
 */
final class Sketch {
    private Sketch() {}

    static final int PAPER = 0xFFDED7CA;
    private static final int LEVELS = 5;          // colour steps per channel
    private static final double WASH = 0.35;      // share of paper over the colours
    private static final double SATURATION = 1.3;
    private static final double LINE_CURVE = 2.5; // dodge contrast: higher, darker lines
    private static final double LINE_FLOOR = 0.3; // what a full line multiplies the colour by

    /** ARGB pixels in, opaque ARGB coloured sketch out. */
    static int[] colour(int[] argb, int w, int h) {
        int n = w * h;
        int[] r = new int[n], g = new int[n], b = new int[n], grey = new int[n];
        for (int i = 0; i < n; i++) {
            int p = argb[i];
            r[i] = (p >> 16) & 0xFF;
            g[i] = (p >> 8) & 0xFF;
            b[i] = p & 0xFF;
            grey[i] = (299 * r[i] + 587 * g[i] + 114 * b[i]) / 1000;
        }
        grey = boxBlur(grey, w, h, 1);
        int[] inv = new int[n];
        for (int i = 0; i < n; i++) inv[i] = 255 - grey[i];
        int radius = Math.max(3, Math.min(w, h) / 24);
        int[] blur = boxBlur(boxBlur(boxBlur(inv, w, h, radius), w, h, radius), w, h, radius);
        r = boxBlur(boxBlur(r, w, h, 3), w, h, 3);
        g = boxBlur(boxBlur(g, w, h, 3), w, h, 3);
        b = boxBlur(boxBlur(b, w, h, 3), w, h, 3);
        double step = 255.0 / (LEVELS - 1);
        int pr = (PAPER >> 16) & 0xFF, pg = (PAPER >> 8) & 0xFF, pb = PAPER & 0xFF;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            int bl = blur[i];
            int dodge = bl >= 255 ? 255 : Math.min(255, grey[i] * 255 / (255 - bl));
            double line = LINE_FLOOR + (1 - LINE_FLOOR) * Math.pow(dodge / 255.0, LINE_CURVE);
            double l = 0.299 * r[i] + 0.587 * g[i] + 0.114 * b[i];
            double cr = flat(l + (r[i] - l) * SATURATION, step) * (1 - WASH) + pr * WASH;
            double cg = flat(l + (g[i] - l) * SATURATION, step) * (1 - WASH) + pg * WASH;
            double cb = flat(l + (b[i] - l) * SATURATION, step) * (1 - WASH) + pb * WASH;
            out[i] = 0xFF000000 | (clamp255(cr * line) << 16) | (clamp255(cg * line) << 8) | clamp255(cb * line);
        }
        return out;
    }

    private static double flat(double v, double step) {
        return Math.round(Math.max(0, Math.min(255, v)) / step) * step;
    }

    private static int clamp255(double v) {
        return v < 0 ? 0 : v > 255 ? 255 : (int) Math.round(v);
    }

    /** One horizontal and one vertical box-blur pass of the given radius, on 0..255 values. */
    static int[] boxBlur(int[] in, int w, int h, int r) {
        int[] tmp = new int[in.length];
        int[] out = new int[in.length];
        int span = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int sum = 0;
            for (int x = -r; x <= r; x++) sum += in[y * w + clamp(x, w)];
            for (int x = 0; x < w; x++) {
                tmp[y * w + x] = sum / span;
                sum += in[y * w + clamp(x + r + 1, w)] - in[y * w + clamp(x - r, w)];
            }
        }
        for (int x = 0; x < w; x++) {
            int sum = 0;
            for (int y = -r; y <= r; y++) sum += tmp[clamp(y, h) * w + x];
            for (int y = 0; y < h; y++) {
                out[y * w + x] = sum / span;
                sum += tmp[clamp(y + r + 1, h) * w + x] - tmp[clamp(y - r, h) * w + x];
            }
        }
        return out;
    }

    private static int clamp(int v, int size) {
        return v < 0 ? 0 : v >= size ? size - 1 : v;
    }
}
