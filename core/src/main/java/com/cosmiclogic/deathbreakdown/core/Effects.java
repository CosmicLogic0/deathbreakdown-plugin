package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The potion effects of a death (1.9.0): which ones the player had, which ones had just ended, and whether something
 * they carried would have helped. Same words on every loader and in the plugin.
 */
public final class Effects {
    private Effects() {}

    /** Most effects kept for one death. */
    static final int MAX = 40;

    /** Watches one living player: which effects they have, and when each one ended. */
    static final class Watch {
        private final Map<String, Effect> now = new LinkedHashMap<String, Effect>();
        private final Map<String, Effect> gone = new LinkedHashMap<String, Effect>();
        private final Map<String, Long> goneAt = new LinkedHashMap<String, Long>();

        void see(long nowMs, List<Effect> effects, long windowMs) {
            if (effects.isEmpty() && now.isEmpty() && gone.isEmpty()) return;
            Map<String, Effect> before = new LinkedHashMap<String, Effect>(now);
            now.clear();
            for (Effect e : effects) {
                now.put(e.id, e);
                before.remove(e.id);
                gone.remove(e.id);
                goneAt.remove(e.id);
            }
            for (Effect e : before.values()) {
                gone.put(e.id, e);
                goneAt.put(e.id, nowMs);
            }
            for (java.util.Iterator<Map.Entry<String, Long>> it = goneAt.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Long> g = it.next();
                if (g.getValue() < nowMs - windowMs) {
                    gone.remove(g.getKey());
                    it.remove();
                }
            }
        }

        /** What helps first, then what hurts, then the ones that had ended (the last one first). */
        List<Effect> atDeath(long deathMs) {
            List<Effect> out = new ArrayList<Effect>(now.values());
            for (Effect e : gone.values()) out.add(e.ended(deathMs - goneAt.get(e.id)));
            Collections.sort(out, new Comparator<Effect>() {
                @Override public int compare(Effect a, Effect b) {
                    if ((a.endedMs > 0) != (b.endedMs > 0)) return a.endedMs > 0 ? 1 : -1;
                    return a.endedMs > 0 ? Long.compare(a.endedMs, b.endedMs) : b.kind() - a.kind();
                }
            });
            return Collections.unmodifiableList(out.size() > MAX ? new ArrayList<Effect>(out.subList(0, MAX)) : out);
        }
    }

    /** "You had Strength II (1:20), Poison (0:04). Fire Resistance ran out 2.4s before you died.", or "". */
    public static String line(Recap r) {
        StringBuilder had = new StringBuilder(), ended = new StringBuilder();
        for (Effect e : r.effects) {
            if (e.endedMs > 0) ended.append(ended.length() == 0 ? "" : " ").append(e.title()).append(' ').append(e.endedText()).append('.');
            else had.append(had.length() == 0 ? "You had " : ", ").append(e.text());
        }
        if (had.length() > 0) had.append('.');
        return RecapText.who(r, had + (had.length() > 0 && ended.length() > 0 ? " " : "") + ended);
    }

    /** The tooltip of one effect. */
    public static List<String> lines(Effect e) {
        List<String> out = new ArrayList<String>();
        out.add(e.title());
        if (!e.help().isEmpty()) out.add(e.help());
        if (e.endedMs > 0) out.add(Character.toUpperCase(e.endedText().charAt(0)) + e.endedText().substring(1));
        else out.add(e.time().isEmpty() ? "No time limit" : e.time() + " left");
        return out;
    }

    /** One piece of the row in the recap: an effect, or "+3" for the ones that didn't fit. */
    public static final class Piece {
        public final String text;
        public final int x, width;
        /** 1 helps, -1 hurts, 0 = neither, 2 = ended. */
        public final int kind;
        public final List<String> tip;

        Piece(String text, int x, int width, int kind, List<String> tip) {
            this.text = text;
            this.x = x;
            this.width = width;
            this.kind = kind;
            this.tip = tip;
        }
    }

    /** The effects next to each other, centered on 0, at most {@code max} pixels wide. */
    public static List<Piece> row(Recap r, RecapText.Width w, int max) {
        int gap = w.of("   "), used = 0, n = 0;
        for (Effect e : r.effects) {
            int next = used + (n == 0 ? 0 : gap) + w.of(e.text());
            boolean last = n == r.effects.size() - 1;
            if (next + (last ? 0 : gap + w.of("+99")) > max) break;
            used = next;
            n++;
        }
        List<String> rest = new ArrayList<String>();
        for (int i = n; i < r.effects.size(); i++) rest.add(r.effects.get(i).text());
        String more = "+" + rest.size();
        if (!rest.isEmpty()) used += (n == 0 ? 0 : gap) + w.of(more);
        List<Piece> out = new ArrayList<Piece>();
        int x = -used / 2;
        for (int i = 0; i < n; i++) {
            Effect e = r.effects.get(i);
            int width = w.of(e.text());
            out.add(new Piece(e.text(), x, width, e.endedMs > 0 ? 2 : e.kind(), lines(e)));
            x += width + gap;
        }
        if (!rest.isEmpty()) out.add(new Piece(more, x, w.of(more), 0, rest));
        return out;
    }

    /** The color of a piece, from the player's palette. */
    public static int color(int kind, Palette p) {
        return p.get(kind == 1 ? Palette.Slot.HEALTH : kind == -1 ? Palette.Slot.DAMAGE : kind == 2 ? Palette.Slot.MUTED : Palette.Slot.INFO);
    }

    // ---- tips: something that ended too soon, or was carried but not used ----

    private static final java.util.Set<String> FIRE = new java.util.HashSet<String>(java.util.Arrays.asList("Fire", "Burning", "Lava", "Magma Block", "Campfire", "Fireball"));

    /** Health lost to these kinds of damage. */
    private static float lost(Recap r, java.util.Set<String> labels) {
        float sum = 0;
        for (Hit h : r.hits) if (labels.contains(DamageLabels.label(h.typeId))) sum += h.dealt;
        return sum;
    }

    /** What matters most: "Your Fire Resistance ran out 2.4s before you died.", a totem that wasn't in a hand... or "". */
    static String tip(Recap r) {
        Hit last = r.finalBlow();
        if (last == null) return "";
        float all = Math.max(0.01F, r.totalDealt());
        boolean fire = lost(r, FIRE) >= Math.max(2F, all * 0.3F);
        String how = DamageLabels.label(last.typeId);
        if (carried(r, "totem_of_undying", null) > 0 && !how.equals("Void") && !how.equals("Killed")) return "You had a Totem of Undying, but not in your hand.";
        for (Effect e : r.effects) {
            if (e.endedMs > 0 && (fire && e.is("fire_resistance") || e.is("resistance") || how.equals("Fall") && e.is("slow_falling")))
                return "Your " + e.title() + " " + e.endedText() + ".";
        }
        if (fire && !has(r, "fire_resistance") && carried(r, "potion", "Fire Resistance") > 0) return "You had a Potion of Fire Resistance you didn't drink.";
        return "";
    }

    /** Smaller help, only when nothing else is worth saying. */
    static String smallTip(Recap r) {
        if (r.hits.size() < 2 || r.finalBlow().timeMs - r.hits.get(0).timeMs < 2000) return ""; // no time to eat or drink
        float magic = lost(r, new java.util.HashSet<String>(java.util.Arrays.asList("Poison", "Wither", "Magic")));
        if (magic >= Math.max(2F, r.totalDealt() * 0.3F) && (has(r, "poison") || has(r, "wither")) && carried(r, "milk_bucket", null) > 0)
            return "You had a Milk Bucket: it takes away " + (has(r, "wither") ? "Wither" : "Poison") + ".";
        int apples = carried(r, "golden_apple", null) + carried(r, "enchanted_golden_apple", null);
        if (apples > 0) return "You still had " + (apples == 1 ? "a golden apple." : apples + " golden apples.");
        return "";
    }

    private static boolean has(Recap r, String key) {
        for (Effect e : r.effects) if (e.endedMs == 0 && e.is(key)) return true;
        return false;
    }

    /** How many of an item were in the inventory. */
    private static int carried(Recap r, String id, String inName) {
        int n = 0;
        for (Drop d : r.drops) {
            if (d.item.id.equals("minecraft:" + id) && (inName == null || d.item.name.contains(inName))) n += d.count;
        }
        for (Gear g : r.gear) { // held: it was in a hand, so it doesn't count as forgotten
            if (id.equals("totem_of_undying") && g.id.equals("minecraft:" + id)) return 0;
        }
        return n;
    }

    // ---- as text ----

    private static final char ITEM = '\u001E', FIELD = '\u001F';

    static String encode(List<Effect> effects) {
        StringBuilder b = new StringBuilder();
        for (Effect e : effects) {
            b.append(b.length() == 0 ? "" : String.valueOf(ITEM)).append(e.id).append(FIELD).append(e.name).append(FIELD).append(e.level).append(FIELD)
                    .append(e.leftMs).append(FIELD).append(e.endedMs).append(FIELD).append(e.early ? '1' : '0');
        }
        return b.toString();
    }

    /** What can't be read is skipped; never throws. */
    static List<Effect> decode(String s) {
        List<Effect> out = new ArrayList<Effect>();
        for (String one : s == null || s.isEmpty() ? new String[0] : s.split(String.valueOf(ITEM), -1)) {
            String[] p = one.split(String.valueOf(FIELD), -1);
            if (p.length < 6 || out.size() >= MAX) continue;
            try {
                out.add(new Effect(p[0], p[1], Integer.parseInt(p[2]), Long.parseLong(p[3]), Long.parseLong(p[4]), "1".equals(p[5])));
            } catch (NumberFormatException ignored) {
                // some other version's format
            }
        }
        return Collections.unmodifiableList(out);
    }
}
