package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One kind of item the player lost when they died, and how many (1.7.0). */
public final class Drop {
    /** More kinds than a full inventory has slots, so nothing a player can carry is left out. */
    static final int MAX_KINDS = 60;
    /** The most room the items take in a recap, so a pile of modded items can't push the hits out of it. */
    static final int MAX_CHARS = 12000;

    public final Gear item;      // its slot means nothing here
    public final int count;
    /** Curse of Vanishing: it's gone, there is nothing to pick up. */
    public final boolean gone;
    /** What was inside a shulker box or bundle: "64x Diamond, 3x Torch"; "" for everything else. */
    public final String inside;
    static final int MAX_INSIDE = 300;

    public Drop(Gear item, int count, boolean gone) { this(item, count, gone, ""); }

    public Drop(Gear item, int count, boolean gone, String inside) {
        this.inside = Gear.clean(inside, MAX_INSIDE);
        this.item = item;
        this.count = Math.max(1, count);
        this.gone = gone;
    }

    /** "84x Dirt", "Iron Helmet" */
    public String label() { return (count > 1 ? count + "x " : "") + item.name; }

    /** The lines of its tooltip. */
    public List<String> lines() {
        List<String> out = new ArrayList<String>(item.lines());
        out.set(0, label());
        for (String l : wrap("Inside: " + inside, 45)) if (!inside.isEmpty()) out.add(l);
        if (gone) out.add("Gone for good (Curse of Vanishing)");
        return out;
    }

    /** "84x Dirt", "Iron Helmet (Protection IV)" */
    String text() { return (count > 1 ? count + "x " : "") + item.text() + (inside.isEmpty() ? "" : " [" + inside + "]"); }

    /** For {@link #inside}: stacks of the same thing added up, the most of something first. */
    public static String list(List<String> names, List<Integer> counts) {
        final Map<String, Integer> by = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < names.size(); i++) {
            Integer old = by.get(names.get(i));
            by.put(names.get(i), (old == null ? 0 : old) + counts.get(i));
        }
        List<String> keys = new ArrayList<String>(by.keySet());
        Collections.sort(keys, new Comparator<String>() {
            @Override public int compare(String a, String b) { return by.get(b) - by.get(a); }
        });
        StringBuilder b = new StringBuilder();
        for (String k : keys) {
            String one = (b.length() == 0 ? "" : ", ") + (by.get(k) > 1 ? by.get(k) + "x " : "") + k;
            if (b.length() + one.length() > MAX_INSIDE - 10) return b.append(" and more").toString();
            b.append(one);
        }
        return b.toString();
    }

    private static List<String> wrap(String s, int max) {
        List<String> out = new ArrayList<String>();
        while (s.length() > max) {
            int cut = s.lastIndexOf(' ', max);
            if (cut <= 0) cut = max;
            out.add(s.substring(0, cut));
            s = s.substring(cut).trim();
        }
        out.add(s);
        return out;
    }

    /**
     * Stacks of the same thing become one line; enchanted things first, then other tools and armor, then the rest with
     * the most of something first: what you'd want to know about at a glance.
     */
    public static List<Drop> merge(List<Drop> stacks) {
        Map<String, Drop> by = new LinkedHashMap<String, Drop>();
        for (Drop d : stacks) {
            String key = d.gone + d.inside + FIELD + Gear.encode(Collections.singletonList(d.item));
            Drop old = by.get(key);
            by.put(key, old == null ? d : new Drop(d.item, old.count + d.count, d.gone, d.inside));
        }
        List<Drop> out = new ArrayList<Drop>(by.values());
        Collections.sort(out, new Comparator<Drop>() {
            @Override public int compare(Drop a, Drop b) {
                int r = rank(a) - rank(b);
                return r != 0 ? r : b.count - a.count;
            }
        });
        return out.size() > MAX_KINDS ? new ArrayList<Drop>(out.subList(0, MAX_KINDS)) : out;
    }

    private static int rank(Drop d) { return !d.item.enchants.isEmpty() || !d.inside.isEmpty() ? 0 : d.item.maxDamage > 0 ? 1 : 2; }

    // ---- as text: like Gear, with the count and "gone" behind it ----

    private static final char ITEM = '\u001E', FIELD = '\u001F';

    static String encode(List<Drop> drops) {
        StringBuilder b = new StringBuilder();
        for (Drop d : drops) {
            String one = Gear.encode(Collections.singletonList(d.item)) + FIELD + d.count + FIELD + (d.gone ? '1' : '0') + FIELD + d.inside;
            if (b.length() + one.length() > MAX_CHARS) break;
            if (b.length() > 0) b.append(ITEM);
            b.append(one);
        }
        return b.toString();
    }

    /** Items that can't be read are skipped; never throws. */
    static List<Drop> decode(String s) {
        List<Drop> out = new ArrayList<Drop>();
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(String.valueOf(ITEM), -1)) {
            if (out.size() >= MAX_KINDS) break;
            String[] p = one.split(String.valueOf(FIELD), -1);
            List<Gear> g = Gear.decode(one);
            if (p.length < 8 || g.isEmpty()) continue;
            try {
                out.add(new Drop(g.get(0), Integer.parseInt(p[6]), "1".equals(p[7]), p.length > 8 ? p[8] : ""));
            } catch (NumberFormatException ignored) {
                // a count from some other version
            }
        }
        return out;
    }
}
