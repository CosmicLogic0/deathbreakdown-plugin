package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Picks deaths out of the history by what caused them (1.5.0): "/db history creeper" and the filter button on the
 * recap screen. A death's cause is its final blow: who or what, with which weapon, and the kind of damage.
 */
public final class DeathFilter {
    private DeathFilter() {}

    /** True if the final blow fits: part of the killer, weapon or damage name, or a group (mobs, players, explosions...). */
    public static boolean matches(Recap r, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return true;
        Hit fb = r.finalBlow();
        if (fb == null) return false;
        String text = (DeathStats.killer(r) + "\n" + fb.weapon + "\n" + DamageLabels.label(fb.typeId)).toLowerCase(Locale.ROOT);
        String kind = fb.kind.name().toLowerCase(Locale.ROOT);
        for (String form : forms(q)) if (text.contains(form) || kind.equals(form)) return true;
        return false;
    }

    /** What was typed, and without a plural ending: "creepers" also means "creeper", "witches" "witch", "endermen" "enderman". */
    private static List<String> forms(String q) {
        List<String> out = new ArrayList<String>();
        out.add(q);
        if (q.length() > 3) {
            if (q.endsWith("s")) out.add(q.substring(0, q.length() - 1));
            if (q.endsWith("es")) out.add(q.substring(0, q.length() - 2));
            if (q.endsWith("men")) out.add(q.substring(0, q.length() - 2) + "an");
        }
        return out;
    }

    /** The places in the history (0 = newest) of the deaths that fit. {@code history} is oldest first, as saved. */
    public static List<Integer> newestFirst(List<Recap> history, String query) {
        List<Integer> out = new ArrayList<Integer>();
        for (int i = 0; i < history.size(); i++) if (matches(history.get(history.size() - 1 - i), query)) out.add(i);
        return out;
    }

    /** Every killer in the history once, the most recent first (for the filter button and tab complete). */
    public static List<String> causes(List<Recap> history) {
        Set<String> out = new LinkedHashSet<String>();
        for (int i = history.size() - 1; i >= 0; i--) {
            String k = DeathStats.killer(history.get(i));
            if (!k.isEmpty()) out.add(k);
        }
        return new ArrayList<String>(out);
    }

    /** Only the deaths by exactly this killer, oldest first; all of them for null. */
    public static List<Recap> by(List<Recap> history, String cause) {
        List<Recap> out = new ArrayList<Recap>();
        for (Recap r : history) if (cause == null || cause.equals(DeathStats.killer(r))) out.add(r);
        return out;
    }

    /** What the filter button switches to next: everything (null), then each killer, then everything again. */
    public static String next(List<Recap> history, String cause) {
        List<String> all = causes(history);
        int at = cause == null ? 0 : all.indexOf(cause) + 1;
        return at < all.size() ? all.get(at) : null;
    }

    /** The line above "/db history": "Your last 5 deaths" or "2 of your last 5 deaths match \"creeper\"". */
    public static String title(int shown, int all, String query) {
        String deaths = all == 1 ? " death" : " deaths";
        String q = query.trim();
        if (q.isEmpty()) return "Your last " + all + deaths;
        String what = " your last " + all + deaths + (shown == 1 ? " matches \"" : " match \"") + q + "\"";
        return (shown == 0 ? "None of" : shown + " of") + what;
    }
}
