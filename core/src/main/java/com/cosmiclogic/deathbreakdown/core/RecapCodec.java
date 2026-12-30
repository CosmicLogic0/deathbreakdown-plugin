package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Turns a recap into one string and back. The server sends this string to the client in a single packet, so the
 * network code is the same tiny "send a String" on every loader and version.
 * Format: header line "DB1", recap line, then one line per hit; fields separated by tabs, with \t \n \\ escaped.
 * Since 1.1.0 the recap line has a 5th field: "D" for a death that just happened, "R" for a replay (/deathbreakdown,
 * history). 1.0.0 readers ignore it, and a missing flag reads as "unknown".
 * Since 1.3.0 a 6th field holds the gear (see {@link Gear}); older readers ignore it.
 * Since 1.4.0 a 7th field holds "death number,deaths since joining,deaths by this killer".
 * Since 1.7.0 an 8th field holds the items that were lost (see {@link Drop}), and a 9th the experience level.
 * Since 1.8.0 a 10th field holds the health line (see {@link HealthLine}), since 1.9.0 an 11th the potion effects.
 * Since 1.11.0 a 12th field says "O" for someone else's death; older readers show it like one of the player's own.
 * Since 1.12.0 a 13th field is always there ("P" = pinned, "-" = not): it also tells the client that this server knows
 * "/deathbreakdown list", which sends every saved death with the flag "L" (for the list, don't open it).
 */
public final class RecapCodec {
    private RecapCodec() {}

    public static final String HEADER = "DB1";
    /** Packets bigger than this are cut (oldest hits first) so a weird modded spam can't build a huge packet. */
    public static final int MAX_CHARS = 30000;

    /** A recap of a death that just happened (the client shows the death summary). */
    public static String encodeDeath(Recap r) { return encode(r, "D"); }

    /** A recap asked for again (/deathbreakdown, history): the client just opens it. */
    public static String encodeReplay(Recap r) { return encode(r, "R"); }

    /** One of all the saved deaths, for the list screen (1.12.0). */
    public static String encodeList(Recap r) { return encode(r, "L"); }

    /** True for a recap that belongs in the list and shouldn't open. */
    public static boolean isList(String s) { return "L".equals(flag(s)); }

    /** True if the server that sent this has "/deathbreakdown list" (1.12.0 or newer). */
    public static boolean knowsList(String s) { return field(s, 12) != null; }

    /** True if that server also has "/deathbreakdown charts" (1.13.0 or newer): it says so with an "S" in a 14th field. */
    public static boolean knowsCharts(String s) { return "S".equals(field(s, 13)); }

    /** 1.0.0 format (no flag). */
    public static String encode(Recap r) { return encode(r, null); }

    /** true = fresh death, false = replay, null = unknown (sent by Death Breakdown 1.0.0). */
    public static Boolean isDeath(String s) {
        String f = flag(s);
        return "D".equals(f) ? Boolean.TRUE : "R".equals(f) || "L".equals(f) ? Boolean.FALSE : null;
    }

    private static String flag(String s) { return field(s, 4); }

    /** Field {@code n} of the recap line, or null. */
    private static String field(String s, int n) {
        int a = s == null ? -1 : s.indexOf('\n');
        if (a < 0) return null;
        int b = s.indexOf('\n', a + 1);
        String[] top = s.substring(a + 1, b < 0 ? s.length() : b).split("\t", -1);
        return top.length > n ? top[n] : null;
    }

    static String encode(Recap r, String flag) {
        List<Hit> hits = new ArrayList<Hit>(r.hits);
        while (true) {
            StringBuilder b = new StringBuilder();
            b.append(HEADER).append('\n');
            b.append(esc(r.victim)).append('\t').append(esc(r.deathMessage)).append('\t').append(r.timeMs).append('\t').append(r.windowMs);
            if (flag != null) b.append('\t').append(flag);
            if (flag != null) {
                b.append('\t').append(esc(Gear.encode(r.gear)));
                b.append('\t').append(r.deathNumber).append(',').append(r.sessionDeaths).append(',').append(r.killerDeaths);
                b.append('\t').append(esc(Drop.encode(r.drops))).append('\t').append(r.level);
                b.append('\t').append(HealthLine.encode(r.health, r.timeMs));
                b.append('\t').append(esc(Effects.encode(r.effects)));
                b.append(r.foreign ? "\tO" : "\t").append(r.pinned ? "\tP" : "\t-").append("\tS");
            }
            b.append('\n');
            for (Hit h : hits) {
                b.append(h.timeMs).append('\t').append(esc(h.source)).append('\t').append(esc(h.weapon)).append('\t')
                        .append(h.kind.name()).append('\t').append(esc(h.typeId)).append('\t')
                        .append(f(h.raw)).append('\t').append(f(h.armor)).append('\t').append(f(h.enchants)).append('\t')
                        .append(f(h.effects)).append('\t').append(f(h.absorbed)).append('\t').append(f(h.blocked)).append('\t')
                        .append(f(h.dealt)).append('\t').append(f(h.healthAfter)).append('\t').append(h.finalBlow ? '1' : '0').append('\n');
            }
            if (b.length() <= MAX_CHARS || hits.size() <= 1) return b.toString();
            hits.remove(0);
        }
    }

    /** Returns null for anything that isn't a valid recap (never throws). */
    public static Recap decode(String s) {
        try {
            if (s == null) return null;
            String[] lines = s.split("\n", -1);
            if (lines.length < 2 || !HEADER.equals(lines[0])) return null;
            String[] top = lines[1].split("\t", -1);
            List<Hit> hits = new ArrayList<Hit>();
            for (int i = 2; i < lines.length; i++) {
                if (lines[i].isEmpty()) continue;
                String[] p = lines[i].split("\t", -1);
                if (p.length < 14) continue;
                Hit.Kind kind;
                try { kind = Hit.Kind.valueOf(p[3]); } catch (IllegalArgumentException e) { kind = Hit.Kind.OTHER; }
                hits.add(new Hit(Long.parseLong(p[0]), un(p[1]), un(p[2]), kind, un(p[4]),
                        Float.parseFloat(p[5]), Float.parseFloat(p[6]), Float.parseFloat(p[7]), Float.parseFloat(p[8]),
                        Float.parseFloat(p[9]), Float.parseFloat(p[10]), Float.parseFloat(p[11]), Float.parseFloat(p[12]),
                        "1".equals(p[13])));
            }
            Recap r = new Recap(un(top[0]), un(top[1]), Long.parseLong(top[2]), Long.parseLong(top[3]),
                    Collections.unmodifiableList(hits), top.length > 5 ? Gear.decode(un(top[5])) : null,
                    top.length > 7 ? Drop.decode(un(top[7])) : null);
            if (top.length > 6) counts(r, top[6]);
            if (top.length > 8) r.level = level(top[8]);
            if (top.length > 9) r.health = HealthLine.decode(top[9], r.timeMs);
            if (top.length > 10) r.effects = Effects.decode(un(top[10]));
            r.foreign = top.length > 11 && "O".equals(top[11]);
            r.pinned = top.length > 12 && "P".equals(top[12]);
            return r;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String f(float v) { return String.format(Locale.ROOT, "%.3f", v); }

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') b.append("\\\\");
            else if (c == '\t') b.append("\\t");
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') { /* drop */ }
            else b.append(c);
        }
        return b.toString();
    }

    static String un(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
            } else b.append(c);
        }
        return b.toString();
    }

    private static int level(String s) {
        try { return Math.max(0, Integer.parseInt(s)); } catch (NumberFormatException e) { return 0; }
    }

    /** Numbers that can't be read leave the counts unknown; the recap itself still opens. */
    private static void counts(Recap r, String s) {
        String[] p = s.split(",", -1);
        if (p.length < 3) return;
        try {
            int a = Integer.parseInt(p[0]), b = Integer.parseInt(p[1]), c = Integer.parseInt(p[2]);
            if (a <= 0 || b < 0 || c < 0) return;
            r.deathNumber = a;
            r.sessionDeaths = b;
            r.killerDeaths = c;
        } catch (NumberFormatException ignored) {
            // some other version's format
        }
    }
}
