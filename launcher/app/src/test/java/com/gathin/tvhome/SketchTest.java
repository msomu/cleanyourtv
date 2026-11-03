package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SketchTest {
    private static int luma(int p) {
        return (299 * ((p >> 16) & 0xFF) + 587 * ((p >> 8) & 0xFF) + 114 * (p & 0xFF)) / 1000;
    }

    @Test public void flatAreasKeepOneWashedColourAndNoLines() {
        int w = 40, h = 40;
        int[] red = new int[w * h];
        java.util.Arrays.fill(red, 0xFFC03030);
        int[] out = Sketch.colour(red, w, h);
        for (int p : out) assertEquals(out[0], p);
        assertTrue("still red", ((out[0] >> 16) & 0xFF) > ((out[0] >> 8) & 0xFF) + 40);
    }

    @Test public void anEdgeBecomesALine() {
        int w = 60, h = 60;
        int[] img = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img[y * w + x] = x < w / 2 ? 0xFFF0F0F0 : 0xFF202020;
        int[] out = Sketch.colour(img, w, h);
        int edge = luma(out[30 * w + w / 2]);
        int light = luma(out[30 * w + 5]);
        assertTrue("an edge is a dark line: " + edge + " vs " + light, edge < light - 60);
        assertEquals(0xFF, out[30 * w + w / 2] >>> 24);
    }

    @Test public void boxBlurKeepsAFlatImage() {
        int[] in = new int[25];
        java.util.Arrays.fill(in, 200);
        for (int v : Sketch.boxBlur(in, 5, 5, 2)) assertEquals(200, v);
    }
}
