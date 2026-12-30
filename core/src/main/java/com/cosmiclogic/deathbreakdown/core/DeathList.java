package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * All saved deaths in one list (1.12.0): search by killer, weapon, message or anything that was dropped, several ways to
 * sort, and pins. A pinned death stays saved while newer ones push the others out. Shared by the screen, "/db find",
 * "/db pin" and the plugin.
 */
public final class DeathList {
    private DeathList() {}

    /** The most deaths "Deaths kept" can be set to, how many can be pinned on top of that, and both together. */
    public static final int MAX_KEPT = 50, MAX_PINS = 10, MAX_ALL = MAX_KEPT + MAX_PINS;
    /** The longest search. */
    public static final int MAX_QUERY = 60;
    /** The most deaths listed in chat at once. */
    public static final int MAX_LINES = 20;

    public static final String NO_PINS = "You haven't pinned a death yet. /db pin keeps your last one.";

    /** How the list is sorted. */
    public enum Sort {
        NEWEST("Newest first"), OLDEST("Oldest first"), ITEMS("Most items lost"), HITS("Most hits"), KILLER("By killer");

        public final String label;

        Sort(String label) { this.label = label; }

        public Sort next() { return values()[(ordinal() + 1) % values().length]; }
    }

    /** Drops the oldest deaths that aren't pinned until {@code size} of those are left. {@code deaths} is oldest first. */
    public static void trim(Collection<Recap> deaths, int size) {
        int free = 0;
        for (Recap r : deaths) if (!r.pinned) free++;
        for (Iterator<Recap> it = deaths.iterator(); free > size && it.hasNext(); ) {
            if (it.next().pinned) continue;
            it.remove();
            free--;
        }
    }

    public static int pins(Collection<Recap> deaths) {
        int n = 0;
        for (Recap r : deaths) if (r.pinned) n++;
        return n;
    }

    /** The whole search fits the final blow, or every word of it fits something: the final blow, the message or an item. */
    public static boolean matches(Recap r, String query) {
        String q = clean(query);
        if (q.isEmpty() || DeathFilter.matches(r, q)) return true;
        String text = text(r);
        for (String word : q.split("\\s+")) if (!text.contains(word) && !DeathFilter.matches(r, word)) return false;
        return true;
    }

    private static String clean(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return q.length() > MAX_QUERY ? q.substring(0, MAX_QUERY).trim() : q;
    }

    private static String text(Recap r) {
        StringBuilder b = new StringBuilder(r.deathMessage);
        for (Drop d : r.drops) b.append('\n').append(d.item.text()).append('\n').append(d.inside);
        return b.toString().toLowerCase(Locale.ROOT);
    }

    /** The lost items the search was about ("Dropped 12x Diamond, Diamond Pickaxe"), or "" when it wasn't about items. */
    public static String found(Recap r, String query) {
        String q = clean(query);
        if (q.isEmpty() || DeathFilter.matches(r, q)) return "";
        List<String> out = new ArrayList<String>();
        for (Drop d : r.drops) {
            String name = d.item.text().toLowerCase(Locale.ROOT), in = d.inside.toLowerCase(Locale.ROOT);
            boolean itself = false, inside = false;
            for (String word : q.split("\\s+")) {
                itself |= name.contains(word);
                inside |= in.contains(word);
            }
            if (itself) out.add(d.label());
            else if (inside) out.add(d.label() + " with it inside");
        }
        if (out.isEmpty()) return "";
        StringBuilder b = new StringBuilder("Dropped ");
        for (int i = 0; i < out.size() && i < 3; i++) b.append(i == 0 ? "" : ", ").append(out.get(i));
        return b.append(out.size() > 3 ? " and " + (out.size() - 3) + " more" : "").toString();
    }

    /** The places in the history (0 = newest) to show, in order. {@code history} is oldest first, as saved. */
    public static List<Integer> rows(final List<Recap> history, String query, boolean pinnedOnly, final Sort sort) {
        List<Integer> out = new ArrayList<Integer>();
        for (int i = 0; i < history.size(); i++) {
            Recap r = history.get(history.size() - 1 - i);
            if ((!pinnedOnly || r.pinned) && matches(r, query)) out.add(i);
        }
        if (sort == Sort.OLDEST) Collections.reverse(out);
        if (sort == Sort.NEWEST || sort == Sort.OLDEST) return out;
        Collections.sort(out, new Comparator<Integer>() { // stable: the newest first when it's the same
            @Override public int compare(Integer x, Integer y) {
                Recap a = history.get(history.size() - 1 - x), b = history.get(history.size() - 1 - y);
                if (sort == Sort.KILLER) return DeathStats.killer(a).compareToIgnoreCase(DeathStats.killer(b));
                int m = sort == Sort.ITEMS ? a.dropCount() : a.hits.size(), n = sort == Sort.ITEMS ? b.dropCount() : b.hits.size();
                return m > n ? -1 : m == n ? 0 : 1;
            }
        });
        return out;
    }

    /** "Zombie (Iron Sword), 5 min ago" */
    public static String title(Recap r, long nowMs) {
        Hit fb = r.finalBlow();
        return (fb == null ? "Unknown" : RecapText.source(fb)) + ", " + RecapText.ago(r.timeMs, nowMs);
    }

    /** "4 hits, 23 items lost, 5 levels" */
    public static String info(Recap r) {
        int items = r.dropCount();
        return r.hits.size() + (r.hits.size() == 1 ? " hit" : " hits") + (items == 0 ? "" : ", " + items + (items == 1 ? " item" : " items") + " lost")
                + (r.level == 0 ? "" : ", " + r.level + (r.level == 1 ? " level" : " levels"));
    }

    /** What the mouse shows over a row: when exactly, the message, the summary, what the search found and what was lost. */
    public static List<String> tooltip(Recap r, String query, boolean hearts) {
        List<String> out = new ArrayList<String>();
        out.add(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new java.util.Date(r.timeMs)) + (r.pinned ? " (pinned)" : ""));
        if (!r.deathMessage.isEmpty()) out.addAll(Drop.wrap(r.deathMessage, 45));
        out.addAll(Drop.wrap(RecapText.summary(r, hearts), 45));
        String found = found(r, query), drops = RecapText.dropsLine(r, RecapText.HOVER_DROPS);
        if (!found.isEmpty()) out.addAll(Drop.wrap(found, 45));
        else if (!drops.isEmpty()) out.addAll(Drop.wrap(drops, 45));
        return out;
    }

    /** "12 deaths, 2 pinned" or "3 of 12 deaths" */
    public static String count(int shown, List<Recap> history) {
        int all = history.size(), pins = pins(history);
        String deaths = all == 1 ? " death" : " deaths";
        return shown == all ? all + deaths + (pins == 0 ? "" : ", " + pins + " pinned") : shown + " of " + all + deaths;
    }

    /** What came of "/db pin" and "/db unpin": the text to say, and the death that changed (null = nothing did). */
    public static final class Result {
        public final String text;
        public final Recap changed;

        Result(String text, Recap changed) { this.text = text; this.changed = changed; }
    }

    /** {@code typed}: "" = the last death, "3" = the third newest, "@1700000000000" = the one of that moment (the screen). */
    public static Result pin(HitLog log, UUID player, String typed, boolean on) {
        List<Recap> h = log.history(player);
        if (h.isEmpty()) return new Result("No deaths saved yet.", null);
        String t = typed == null ? "" : typed.trim();
        Recap r = null;
        if (t.isEmpty()) r = h.get(h.size() - 1);
        else if (t.matches("@[0-9]{1,18}")) {
            for (Recap one : h) if (one.timeMs == Long.parseLong(t.substring(1))) r = one;
            if (r == null) return new Result("That death isn't saved any more.", null);
        } else {
            int n = t.matches("[0-9]{1,4}") ? Integer.parseInt(t) : 0;
            if (n < 1 || n > h.size()) {
                return new Result("You have " + h.size() + (h.size() == 1 ? " death" : " deaths") + " saved. /db history lists them.", null);
            }
            r = h.get(h.size() - n);
        }
        String what = title(r, System.currentTimeMillis());
        if (r.pinned == on) return new Result(on ? "Already pinned: " + what + "." : "That one isn't pinned: " + what + ".", null);
        if (on && pins(h) >= MAX_PINS) return new Result("You can pin " + MAX_PINS + " deaths. Unpin one first: /db pins lists them.", null);
        r.pinned = on; // an unpinned one stays until the next death pushes it out
        return new Result(on ? "Pinned: " + what + ". It stays saved until you unpin it." : "Unpinned: " + what + ".", r);
    }

    /** The line above "/db find diamond". */
    public static String findTitle(int shown, List<Recap> history, String query) {
        return shown == 0 ? "None of your " + history.size() + (history.size() == 1 ? " saved death" : " saved deaths") + " match \"" + query.trim() + "\"."
                : count(shown, history) + " (click to open):";
    }

    /** Under a list in chat that was cut at {@link #MAX_LINES}, or "". */
    public static String more(int shown) {
        return shown <= MAX_LINES ? "" : "and " + (shown - MAX_LINES) + " more. /db find <words> narrows it down, /db show <number> opens any of them.";
    }

    /** One line of "/db history", "/db find" and "/db pins" in chat; the number is the one "/db show" takes. */
    public static String chatLine(Recap r, int number, String query, long nowMs, boolean hearts) {
        String found = found(r, query);
        return number + ". " + (r.pinned ? "\u2605 " : "") + RecapText.ago(r.timeMs, nowMs) + ": " + RecapText.summary(r, hearts) + (found.isEmpty() ? "" : " " + found + ".");
    }
}
