package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the health graph (1.8.0) with nothing but rectangles and text, so every Minecraft version's screen shows the
 * same one: time from left to right, health as the filled area, gold hearts on top of it, a line for every hit and a
 * green cap where health came back.
 */
public final class HealthGraph {
    private HealthGraph() {}

    /** What the game's screen has to be able to do. Colors: 0xAARRGGBB for fill, 0xRRGGBB for text. */
    public interface Pen {
        void fill(int x0, int y0, int x1, int y1, int argb);
        void text(String s, int x, int y, int rgb);
        int width(String s);
    }

    /** The moment shown at this place, for the mouse. */
    static long timeAt(Recap r, int x0, int x1, int x) {
        long from = r.health.get(0).timeMs;
        return from + Math.round((r.timeMs - from) * (double) (Math.max(x0, Math.min(x1, x)) - x0) / Math.max(1, x1 - x0));
    }

    static int xOf(Recap r, int x0, int x1, long timeMs) {
        long from = r.health.get(0).timeMs, span = Math.max(1, r.timeMs - from);
        return x0 + (int) Math.round((x1 - x0) * (double) Math.max(0, Math.min(span, timeMs - from)) / span);
    }

    /**
     * Draws the graph between the corners (the labels go left of and under it: leave 34 and 12 pixels) and returns the
     * lines to show at the mouse, empty when it isn't on the graph.
     */
    public static List<String> draw(Pen pen, Recap r, boolean hearts, Palette pal, int x0, int y0, int x1, int y1, int mx, int my) {
        List<String> tip = new ArrayList<String>();
        List<HealthLine.Point> line = r.health;
        if (line.size() < 2 || x1 - x0 < 20 || y1 - y0 < 20) return tip;
        float top = HealthLine.top(line);
        int health = pal.get(Palette.Slot.DAMAGE) & 0xFFFFFF, gold = pal.get(Palette.Slot.FINAL_BLOW) & 0xFFFFFF, muted = pal.get(Palette.Slot.MUTED);
        pen.fill(x0, y0, x1, y1, 0x70000000);
        // a thin line and a number at every quarter
        for (int q = 0; q <= 4; q++) {
            int y = y1 - (y1 - y0) * q / 4;
            pen.fill(x0, y, x1, y + 1, 0x30FFFFFF);
            String s = RecapText.amount(Math.round(top * q / 4 * 2) / 2F, hearts);
            pen.text(s, x0 - 4 - pen.width(s), y - 4, muted);
        }
        for (int i = 0; i < line.size() - 1; i++) {
            HealthLine.Point p = line.get(i);
            int a = xOf(r, x0, x1, p.timeMs), b = Math.max(a + 1, xOf(r, x0, x1, line.get(i + 1).timeMs));
            int h = y1 - Math.round((y1 - y0) * Math.min(top, p.health) / top);
            int g = h - Math.round((y1 - y0) * Math.min(top - Math.min(top, p.health), p.gold) / top);
            if (h < y1) {
                pen.fill(a, h, b, y1, 0x90000000 | health);
                boolean up = i > 0 && p.health - line.get(i - 1).health >= HealthLine.REAL;
                pen.fill(a, h, b, h + 2, 0xFF000000 | (up ? RecapText.GREEN : health));
            }
            if (g < h) pen.fill(a, g, b, h, 0xB0000000 | gold);
        }
        Hit near = null;
        boolean on = mx >= x0 - 3 && mx <= x1 + 3 && my >= y0 && my <= y1;
        for (Hit h : r.hits) {
            int x = Math.min(x1 - 1, xOf(r, x0, x1, h.timeMs));
            pen.fill(x, y0, x + 1, y1, 0xC0000000 | RecapText.kindColor(h.kind, pal) & 0xFFFFFF);
            pen.fill(x - 1, y0 - 3, x + 2, y0, 0xFF000000 | RecapText.kindColor(h.kind, pal) & 0xFFFFFF);
            if (on && Math.abs(mx - x) <= 3 && (near == null || Math.abs(mx - x) <= Math.abs(mx - xOf(r, x0, x1, near.timeMs)))) near = h;
        }
        // seconds under it: about one label for every 50 pixels
        long from = line.get(0).timeMs;
        double seconds = (r.timeMs - from) / 1000.0;
        int step = 1;
        while (seconds / step * 50 > x1 - x0) step = step == 1 ? 2 : step == 2 ? 5 : step * 2;
        for (int s = 0; s <= seconds; s += step) {
            String l = s == 0 ? "0s" : "-" + s + "s";
            int x = xOf(r, x0, x1, r.timeMs - s * 1000L);
            pen.text(l, Math.min(x1 - pen.width(l), x - pen.width(l) / 2), y1 + 4, muted);
        }
        if (on) {
            if (near != null) {
                tip.addAll(RecapText.details(near, r, hearts));
            } else {
                tip.addAll(HealthLine.moment(r, timeAt(r, x0, x1, mx), hearts));
            }
            int x = Math.max(x0, Math.min(x1 - 1, mx));
            pen.fill(x, y0, x + 1, y1, 0x60FFFFFF);
        }
        return tip;
    }

    /** Under the graph. */
    public static final String LEGEND = "Lines = hits   Green = healing   Hover for details";
}
