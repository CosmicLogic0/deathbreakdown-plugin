package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * How the player's health went up and down before they died (1.8.0): a list of points, each valid until the next one.
 * They come from looking at the player's health a few times a second, plus one for every recorded hit, so healing shows
 * too. All values are in health points (1 heart = 2 points); food is 0 to 20 like the game counts it, -1 = not known.
 */
public final class HealthLine {
    private HealthLine() {}

    /** Points kept per death; the oldest are dropped first. */
    public static final int MAX_POINTS = 120;
    /** Smaller jumps up are rounding in the damage formulas, not healing. */
    static final float REAL = 0.3F;
    /** Natural healing needs this much food. */
    static final int HEAL_FOOD = 18;

    public static final class Point {
        public final long timeMs;
        public final float health, gold;
        public final int food;

        public Point(long timeMs, float health, float gold, int food) {
            this.timeMs = timeMs;
            this.health = clean(health);
            this.gold = clean(gold);
            this.food = food < 0 || food > 100 ? -1 : food;
        }

        boolean same(Point o) { return Math.abs(health - o.health) < 0.01F && Math.abs(gold - o.gold) < 0.01F && food == o.food; }
    }

    private static float clean(float v) { return v > 0 && v < 1.0E6F ? v : 0; }

    /** Samples and hits as one line from the start of the window to the death, ending at 0. */
    static List<Point> build(List<Point> samples, List<Hit> hits, long deathMs, long windowMs) {
        return build(samples, hits, deathMs, windowMs, 0, 0);
    }

    /** The same for someone who still has {@code endHealth} (1.10.0). */
    static List<Point> build(List<Point> samples, List<Hit> hits, long deathMs, long windowMs, float endHealth, float endGold) {
        List<Point> out = new ArrayList<Point>();
        long from = deathMs - windowMs;
        // the last sample before the window is what the player had when it began
        for (Point p : samples) out.add(p.timeMs < from ? new Point(from, p.health, p.gold, p.food) : p);
        if (samples.isEmpty()) {
            if (hits.isEmpty()) return out;
            Hit first = hits.get(0); // nobody looked: what they had before the first hit
            out.add(new Point(Math.min(first.timeMs, deathMs) - 1, first.healthAfter + first.dealt, first.absorbed, -1));
        }
        for (Hit h : hits) {
            Point before = at(samples, h.timeMs);
            float gold = before == null ? 0 : before.gold - h.absorbed;
            out.add(new Point(h.timeMs, h.finalBlow ? 0 : h.healthAfter, h.finalBlow ? 0 : gold, before == null ? -1 : before.food));
        }
        Collections.sort(out, new Comparator<Point>() { // stable: a hit after the sample of the same moment
            @Override public int compare(Point a, Point b) { return a.timeMs < b.timeMs ? -1 : a.timeMs == b.timeMs ? 0 : 1; }
        });
        Point end = out.get(out.size() - 1);
        out.add(new Point(Math.max(deathMs, end.timeMs), endHealth, endGold, end.food));
        List<Point> tidy = new ArrayList<Point>();
        for (Point p : out) {
            int n = tidy.size();
            if (n > 0 && tidy.get(n - 1).same(p)) continue;
            // two points of the same moment: the last one counts, unless the player was healed and hit in that moment
            if (n > 0 && tidy.get(n - 1).timeMs == p.timeMs && !(n > 1 && tidy.get(n - 1).health > Math.max(p.health, tidy.get(n - 2).health))) tidy.remove(n - 1);
            tidy.add(p);
        }
        return tidy.size() > MAX_POINTS ? new ArrayList<Point>(tidy.subList(tidy.size() - MAX_POINTS, tidy.size())) : tidy;
    }

    /** What the player had at this moment, or null before the first point. */
    public static Point at(List<Point> line, long timeMs) {
        Point out = null;
        for (Point p : line) {
            if (p.timeMs > timeMs) break;
            out = p;
        }
        return out;
    }

    /** The most health plus gold hearts on the line, at least the normal 10 hearts: the top of the graph. */
    public static float top(List<Point> line) {
        float t = 20;
        for (Point p : line) t = Math.max(t, p.health + p.gold);
        return t;
    }

    /** Health that came back between {@code fromMs} (not included) and {@code toMs}. */
    public static float healed(List<Point> line, long fromMs, long toMs) {
        float sum = 0;
        for (int i = 1; i < line.size(); i++) {
            Point p = line.get(i);
            float up = p.health - line.get(i - 1).health;
            if (up >= REAL && p.timeMs > fromMs && p.timeMs <= toMs) sum += up;
        }
        return sum;
    }

    public static float healed(List<Point> line) { return healed(line, Long.MIN_VALUE, Long.MAX_VALUE); }

    /** The moment the player last had their most health (with gold hearts): the fight starts right after it. -1 = none. */
    private static int peak(List<Point> line) {
        int best = -1;
        for (int i = 0; i < line.size() - 1; i++) {
            Point p = line.get(i);
            if (best < 0 || p.health + p.gold >= line.get(best).health + line.get(best).gold - 0.01F) best = i;
        }
        return best;
    }

    /**
     * "From 10❤ to 0 in 4.2 seconds. You got 3❤ back on the way.", "From 10❤ to 0 in one hit." or "" when it isn't
     * known. Says so when hunger kept the player from healing.
     */
    public static String sentence(Recap r, boolean hearts) {
        List<Point> line = r.health;
        int peak = peak(line);
        if (peak < 0) return "";
        Point p = line.get(peak);
        String full = RecapText.amount(p.health, hearts) + (p.gold > 0.01F ? " and " + RecapText.amount(p.gold, hearts) + " gold" : "");
        int drops = 0;
        for (int i = peak + 1; i < line.size(); i++) {
            if (line.get(i).health + line.get(i).gold < line.get(i - 1).health + line.get(i - 1).gold - 0.01F) drops++;
        }
        float sec = Math.max(0, r.timeMs - line.get(peak + 1).timeMs) / 1000F;
        String out = "From " + full + " to 0 in " + (drops <= 1 ? "one hit." : String.format(Locale.ROOT, "%.1f seconds.", sec));
        float back = healed(line, p.timeMs, Long.MAX_VALUE);
        if (back >= REAL) return out + RecapText.who(r, " You got ") + RecapText.amount(back, hearts) + " back on the way.";
        int food = line.get(line.size() - 1).food;
        if (drops > 1 && food >= 0 && food < HEAL_FOOD) {
            out += " Too hungry to heal: food was at " + RecapText.amount(food / 2F, false) + " of 10, healing starts at 9.";
        }
        return out;
    }

    // ---- the graph in chat ----

    /** One row of the graph in chat: a second or a few. */
    public static final class Row {
        public final String time, events;
        /** Of 10 blocks. */
        public final int filled;
        public final float health, gold;

        Row(String time, int filled, float health, float gold, String events) {
            this.time = time;
            this.filled = filled;
            this.health = health;
            this.gold = gold;
            this.events = events;
        }

        /** "██████████" without the empty part. */
        public String bar() { return repeat('█', filled); }
        public String empty() { return repeat('░', 10 - filled); }

        public String amount(boolean hearts) {
            return RecapText.amount(health, hearts) + (gold > 0.01F ? " + " + RecapText.amount(gold, hearts) + " gold" : "");
        }

        public String text(boolean hearts) {
            return time + " " + bar() + empty() + " " + amount(hearts) + (events.isEmpty() ? "" : "  " + events);
        }
    }

    private static String repeat(char c, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(c);
        return b.toString();
    }

    /** The last seconds as at most 11 rows, oldest first, starting just before the first change. Empty if not known. */
    public static List<Row> rows(Recap r, boolean hearts) {
        List<Row> out = new ArrayList<Row>();
        List<Point> line = r.health;
        if (line.size() < 2) return out;
        long step = Math.max(1000, (r.windowMs + 9999) / 10000 * 1000);
        float top = top(line);
        for (int i = 10; i >= 0; i--) {
            long to = r.timeMs - i * step, from = to - step;
            Point p = i == 0 ? line.get(line.size() - 1) : at(line, to);
            if (p == null) continue;
            StringBuilder ev = new StringBuilder();
            for (Hit h : r.hits) {
                boolean here = h.timeMs > from && (h.timeMs <= to || i == 0);
                if (!here || h.dealt + h.absorbed < 0.005F) continue;
                ev.append(ev.length() == 0 ? "" : ", ").append(h.source).append(" -").append(RecapText.amount(h.dealt + h.absorbed, hearts));
            }
            float back = healed(line, from, i == 0 ? Long.MAX_VALUE : to);
            if (back >= REAL) ev.append(ev.length() == 0 ? "" : ", ").append("healed ").append(RecapText.amount(back, hearts));
            int n = Math.round(10 * p.health / top);
            if (n == 0 && p.health > 0) n = 1;
            Row row = new Row(i == 0 ? "0s" : "-" + i * step / 1000 + "s", Math.min(10, n), p.health, p.gold, ev.toString());
            if (row.events.isEmpty() && out.size() == 1 && out.get(0).events.isEmpty()) out.clear(); // nothing happened yet
            out.add(row);
        }
        return out;
    }

    /** What to say about one moment (the mouse is on the graph there). */
    public static List<String> moment(Recap r, long timeMs, boolean hearts) {
        List<String> out = new ArrayList<String>();
        Point p = at(r.health, timeMs);
        if (p == null) return out;
        out.add(String.format(Locale.ROOT, "%.1fs before", Math.max(0, r.timeMs - timeMs) / 1000F) + ": " + RecapText.amount(p.health, hearts)
                + (p.gold > 0.01F ? " + " + RecapText.amount(p.gold, hearts) + " gold" : ""));
        if (p.food >= 0) out.add("Food: " + RecapText.amount(p.food / 2F, false) + " of 10" + (p.food < HEAL_FOOD ? " (too hungry to heal)" : ""));
        return out;
    }

    // ---- saving: milliseconds before death,health,gold,food;... ----

    static String encode(List<Point> line, long deathMs) {
        StringBuilder b = new StringBuilder();
        for (Point p : line) {
            if (b.length() > 0) b.append(';');
            b.append(deathMs - p.timeMs).append(',').append(num(p.health)).append(',').append(num(p.gold)).append(',').append(p.food);
        }
        return b.toString();
    }

    private static String num(float v) {
        String s = String.format(Locale.ROOT, "%.2f", v);
        return s.endsWith(".00") ? s.substring(0, s.length() - 3) : s;
    }

    /** Bad parts are skipped, never an error. */
    static List<Point> decode(String s, long deathMs) {
        List<Point> out = new ArrayList<Point>();
        for (String part : s.split(";")) {
            String[] p = part.split(",");
            if (p.length < 4 || out.size() >= MAX_POINTS) continue;
            try {
                long t = deathMs - Long.parseLong(p[0]);
                if (!out.isEmpty() && t < out.get(out.size() - 1).timeMs) continue;
                out.add(new Point(t, Float.parseFloat(p[1]), Float.parseFloat(p[2]), Integer.parseInt(p[3])));
            } catch (NumberFormatException ignored) {
                // some other version's format
            }
        }
        return Collections.unmodifiableList(out);
    }
}
