package com.cosmiclogic.deathbreakdown.core;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

/**
 * More about a player's deaths than how many (1.13.0): which kinds, on which days, how long they stayed alive, and
 * their records. Part of {@link DeathStats.Counts}, saved in the same file in lines that start with "+", which older
 * versions skip. What happened before 1.13.0 comes from the saved recaps.
 */
public final class DeathNumbers {
    /** How many days back single days are kept, and how many the chart shows. */
    static final int KEEP_DAYS = 90;
    public static final int DAYS = 14;
    /** The most bars in a chart of killers. */
    static final int KILLERS = 10;

    /** The charts. */
    public enum View {
        KILLERS("What killed you"), KINDS("Kinds of death"), DAYS("The last 14 days");

        public final String title;

        View(String title) { this.title = title; }

        /** The word after "/db stats". */
        public String word() { return name().toLowerCase(Locale.ROOT); }

        /** The view for a typed word, or null. */
        public static View of(String word) {
            for (View v : values()) if (v.word().equalsIgnoreCase(word.trim())) return v;
            return null;
        }
    }

    /** One bar of a chart. */
    public static final class Bar {
        public final String label;
        public final int count;
        /** 0 to 1: how long the bar is, the longest one is 1. */
        public final float size;
        /** 0 to 100 */
        public final int percent;

        Bar(String label, int count, int most, int all) {
            this.label = label;
            this.count = count;
            this.size = most == 0 ? 0 : count / (float) most;
            this.percent = all == 0 ? 0 : Math.round(count * 100F / all);
        }

        /** "8 (53%)" */
        public String amount() { return count + (count == 0 ? "" : " (" + percent + "%)"); }

        /** The bar for chat, 1 to 10 blocks; "" for zero. */
        public String blocks() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; count > 0 && i < Math.max(1, Math.round(size * 10)); i++) b.append('\u2588');
            return b.toString();
        }

        /** The rest of the line in chat. */
        public String text() { return (count == 0 ? "" : " ") + label + ": " + amount(); }
    }

    /** Deaths counted here, and when the first one was (0 = none yet). */
    int counted;
    long since;
    private final int[] kinds = new int[Hit.Kind.values().length];
    private final TreeMap<Integer, Integer> days = new TreeMap<Integer, Integer>();
    /** Time in the world since the last death, over all counted lives, and the longest life. */
    long aliveMs, livesMs, longestMs;
    int lives;
    int items, level;
    float hit;
    String hitBy = "";
    private int lastTick;

    boolean empty() { return counted == 0 && aliveMs == 0; }

    static int day(long ms) { return (int) Math.floorDiv(ms + TimeZone.getDefault().getOffset(ms), 86_400_000L); }

    /** Counts a death; {@code live} = it just happened, so the time alive counts too. */
    void add(Recap r, boolean live) {
        counted++;
        if (since == 0 || r.timeMs < since) since = r.timeMs;
        Hit fb = r.finalBlow();
        if (fb != null) kinds[fb.kind.ordinal()]++;
        int d = day(r.timeMs);
        Integer n = days.get(d);
        days.put(d, n == null ? 1 : n + 1);
        while (days.firstKey() < days.lastKey() - KEEP_DAYS) days.remove(days.firstKey());
        items = Math.max(items, r.dropCount());
        level = Math.max(level, r.level);
        for (Hit h : r.hits) {
            if (h.raw <= hit || h.raw > 100_000) continue; // /kill and the void deal absurd amounts
            hit = h.raw;
            hitBy = DeathStats.clean(h.source);
        }
        if (!live) return;
        longestMs = Math.max(longestMs, aliveMs);
        livesMs += aliveMs;
        lives++;
        aliveMs = 0;
    }

    /** The player is alive; {@code tick} is the game's own counter for them, so a paused game doesn't count. */
    void alive(int tick) {
        int d = tick - lastTick;
        if (lastTick != 0 && d > 0 && d <= 200) aliveMs += d * 50L;
        lastTick = tick;
    }

    /** "3 h 12 min", "12 min", "40 s" */
    public static String time(long ms) {
        long s = ms / 1000;
        if (s < 60) return s + " s";
        if (s < 3600) return s / 60 + " min";
        return s / 3600 + " h" + (s % 3600 / 60 == 0 ? "" : " " + s % 3600 / 60 + " min");
    }

    /** The records and times, one line each. Lines that would say nothing are left out. */
    List<String> facts(boolean hearts) {
        List<String> out = new ArrayList<String>();
        long longest = Math.max(longestMs, aliveMs);
        if (aliveMs >= 1000) out.add("Alive for " + time(aliveMs) + (longest <= aliveMs ? lives == 0 ? "." : ", your longest life yet!" : ". Your longest life: " + time(longest) + "."));
        else if (longest >= 1000) out.add("Your longest life: " + time(longest) + ".");
        if (lives >= 2 && livesMs >= 1000L * lives) out.add("You die about every " + time(livesMs / lives) + ".");
        if (hit > 0) out.add("Biggest hit: " + RecapText.amount(hit, hearts) + (hitBy.isEmpty() ? "" : " by " + hitBy) + ".");
        if (items > 0) out.add("Most items lost at once: " + items + ".");
        if (level > 0) out.add("Highest level lost: " + level + ".");
        return out;
    }

    /** "Records and times since 2027-01-05.", or "" without any. */
    String sinceLine() {
        return since == 0 ? "" : "Charts and records count since " + new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(since)) + ".";
    }

    static String kindName(Hit.Kind k) {
        switch (k) {
            case PLAYER: return "Players";
            case MOB: return "Mobs";
            case PROJECTILE: return "Arrows and other shots";
            case EXPLOSION: return "Explosions";
            case ENVIRONMENT: return "The world (falls, lava...)";
            case MAGIC: return "Magic and potions";
            default: return "Something else";
        }
    }

    List<Bar> kinds() {
        List<Map.Entry<String, Integer>> all = new ArrayList<Map.Entry<String, Integer>>();
        for (Hit.Kind k : Hit.Kind.values()) {
            if (kinds[k.ordinal()] > 0) all.add(new java.util.AbstractMap.SimpleEntry<String, Integer>(kindName(k), kinds[k.ordinal()]));
        }
        java.util.Collections.sort(all, new java.util.Comparator<Map.Entry<String, Integer>>() {
            @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue().compareTo(a.getValue()); }
        });
        return bars(all);
    }

    /** One bar for each of the last {@link #DAYS} days, today first; empty when nobody died in them. */
    List<Bar> days(long nowMs) {
        List<Map.Entry<String, Integer>> all = new ArrayList<Map.Entry<String, Integer>>();
        int today = day(nowMs), sum = 0;
        SimpleDateFormat f = new SimpleDateFormat("EEE d MMM", Locale.ENGLISH);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        for (int i = 0; i < DAYS; i++) {
            Integer n = days.get(today - i);
            sum += n == null ? 0 : n;
            all.add(new java.util.AbstractMap.SimpleEntry<String, Integer>(i == 0 ? "Today" : i == 1 ? "Yesterday" : f.format(new Date((today - i) * 86_400_000L)), n == null ? 0 : n));
        }
        return sum == 0 ? new ArrayList<Bar>() : bars(all);
    }

    static List<Bar> bars(Collection<Map.Entry<String, Integer>> all) {
        int most = 0, sum = 0;
        for (Map.Entry<String, Integer> e : all) {
            most = Math.max(most, e.getValue());
            sum += e.getValue();
        }
        List<Bar> out = new ArrayList<Bar>();
        for (Map.Entry<String, Integer> e : all) out.add(new Bar(e.getKey(), e.getValue(), most, sum));
        return out;
    }

    void encode(StringBuilder b) {
        if (empty()) return;
        b.append("+life\t").append(counted).append('\t').append(since).append('\t').append(aliveMs).append('\t').append(livesMs)
                .append('\t').append(longestMs).append('\t').append(lives).append('\n');
        b.append("+best\t").append(items).append('\t').append(level).append('\t').append(Math.round(hit * 100)).append('\t').append(hitBy).append('\n');
        for (Hit.Kind k : Hit.Kind.values()) if (kinds[k.ordinal()] > 0) b.append("+kind\t").append(k.name()).append('\t').append(kinds[k.ordinal()]).append('\n');
        for (Map.Entry<Integer, Integer> e : days.entrySet()) b.append("+day\t").append(e.getKey()).append('\t').append(e.getValue()).append('\n');
    }

    /** Reads one line made by {@link #encode}; anything else is skipped. */
    void decode(String line) {
        String[] p = line.split("\t", -1);
        try {
            if (p[0].equals("+life") && p.length >= 7) {
                counted = positive(p[1]);
                since = Math.max(0, Long.parseLong(p[2]));
                aliveMs = Math.max(0, Long.parseLong(p[3]));
                livesMs = Math.max(0, Long.parseLong(p[4]));
                longestMs = Math.max(0, Long.parseLong(p[5]));
                lives = positive(p[6]);
            } else if (p[0].equals("+best") && p.length >= 5) {
                items = positive(p[1]);
                level = positive(p[2]);
                hit = positive(p[3]) / 100F;
                hitBy = DeathStats.clean(p[4]);
            } else if (p[0].equals("+kind") && p.length >= 3) {
                kinds[Hit.Kind.valueOf(p[1]).ordinal()] = positive(p[2]);
            } else if (p[0].equals("+day") && p.length >= 3 && days.size() <= KEEP_DAYS) {
                days.put(Integer.parseInt(p[1]), positive(p[2]));
            }
        } catch (IllegalArgumentException ignored) {
            // a line from some other version, or edited by hand
        }
    }

    private static int positive(String s) { return Math.max(0, Integer.parseInt(s)); }
}
