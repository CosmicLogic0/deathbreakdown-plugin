package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.List;

/** Draws the statistics screen (1.13.0): the bars, and the times and records next to or under them. */
public final class ChartLayout {
    private ChartLayout() {}

    /** What the screen of each Minecraft version can do. */
    public interface Pen {
        void fill(int x0, int y0, int x1, int y1, int argb);
        void text(String s, int x, int y, int rgb);
        int width(String s);
        /** The start of the text that fits. */
        String cut(String s, int max);
    }

    private static final int GAP = 12, LINE = 10;

    /** Returns how many bars were drawn. {@code c} null = the server hasn't sent them yet. */
    public static int draw(Pen g, DeathStats.Counts c, DeathNumbers.View view, boolean hearts, Palette pal, int width, int top, int bottom, long nowMs) {
        if (c == null) {
            center(g, "Asking the server...", width, top + 20, pal.get(Palette.Slot.MUTED));
            return 0;
        }
        List<DeathNumbers.Bar> bars = c.chart(view, nowMs);
        boolean wide = width >= 420;
        int w = Math.min(wide ? width - 24 : width - 12, 560), left = (width - w) / 2;
        int factsW = wide ? Math.min(190, w * 2 / 5) : w, chartW = wide ? w - factsW - GAP : w;
        List<String> facts = new ArrayList<String>();
        for (String s : c.facts(hearts)) facts.addAll(wrap(g, s, factsW));
        int factsTop = wide ? top : Math.max(top + 40, bottom - facts.size() * LINE);
        int chartBottom = wide ? bottom : factsTop - 4;
        for (int i = 0; i < facts.size() && factsTop + (i + 1) * LINE <= bottom; i++) {
            g.text(facts.get(i), wide ? left + chartW + GAP : left, factsTop + i * LINE, pal.get(i == 0 ? Palette.Slot.SUMMARY : Palette.Slot.INFO));
        }
        if (bars.isEmpty()) {
            String none = c.total == 0 ? "No deaths yet. Well done!" : view == DeathNumbers.View.DAYS ? "You didn't die in the last 14 days. Well done!" : "Nothing here yet.";
            int y = top + 10;
            for (String s : wrap(g, none, chartW)) {
                g.text(s, left + (chartW - g.width(s)) / 2, y, pal.get(Palette.Slot.MUTED));
                y += LINE;
            }
            return 0;
        }
        int row = Math.max(LINE, Math.min(18, (chartBottom - top) / bars.size())), labelW = 0, amountW = 0, drawn = 0;
        for (DeathNumbers.Bar b : bars) {
            labelW = Math.max(labelW, g.width(b.label));
            amountW = Math.max(amountW, g.width(b.amount()));
        }
        labelW = Math.min(labelW, chartW * 2 / 5);
        int x0 = left + labelW + 4, most = Math.max(10, chartW - labelW - amountW - 10);
        for (DeathNumbers.Bar b : bars) {
            int y = top + drawn * row;
            if (y + LINE > chartBottom) break; // a small window: the longest bars are at the top
            String label = g.width(b.label) <= labelW ? b.label : g.cut(b.label, labelW - g.width("...")) + "...";
            g.text(label, left, y + 1, pal.get(b.count == 0 ? Palette.Slot.MUTED : Palette.Slot.SOURCE));
            int len = b.count == 0 ? 1 : Math.max(2, Math.round(most * b.size));
            g.fill(x0, y, x0 + len, y + row - 2, 0xFF000000 | pal.get(b.count == 0 ? Palette.Slot.MUTED : Palette.Slot.DAMAGE));
            g.text(b.amount(), x0 + len + 4, y + 1, pal.get(b.count == 0 ? Palette.Slot.MUTED : Palette.Slot.SUMMARY));
            drawn++;
        }
        return drawn;
    }

    private static void center(Pen g, String s, int width, int y, int rgb) { g.text(s, (width - g.width(s)) / 2, y, rgb); }

    static List<String> wrap(Pen g, String s, int max) {
        List<String> out = new ArrayList<String>();
        String line = "";
        for (String word : s.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && g.width(next) > max) {
                out.add(line);
                line = word;
            } else line = next;
        }
        if (!line.isEmpty()) out.add(line);
        return out;
    }
}
