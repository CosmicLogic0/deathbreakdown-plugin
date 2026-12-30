package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Deaths that players showed to others (1.11.0): "/db share" for everyone, "/db share Steve" for one player, and
 * "/db shared" to open them. Only the newest ones are kept, and only until the server stops; nothing is written to a file.
 * What was dropped is left out (unless the server allows it), so sharing a death never invites anyone to the loot, and a
 * recap never has the place in it.
 */
public final class Shares {
    /** How many shared deaths can still be opened. */
    public static final int KEPT = 20;

    /** The players who are online, as far as the asking player may know. */
    public interface Players {
        /** The player with this name, or null. */
        UUID id(String name);
        /** Their name as the server writes it. */
        String name(UUID id);
    }

    /** One shared death. {@link #to} null = for everyone. */
    public static final class Share {
        public final int id;
        public final UUID by, to;
        public final String byName, toName;
        public final long atMs;
        /** Someone else's recap ({@link Recap#foreign}), ready to be shown to others. */
        public final Recap recap;

        Share(int id, UUID by, String byName, UUID to, String toName, long atMs, Recap recap) {
            this.id = id; this.by = by; this.byName = byName; this.to = to; this.toName = toName; this.atMs = atMs; this.recap = recap;
        }

        public boolean visibleTo(UUID player) { return to == null || to.equals(player) || by.equals(player); }

        /** "Steve shared a death: Killed by Zombie: 9❤ in 4 hits." */
        public String line(boolean hearts) {
            String old = atMs - recap.timeMs < 60_000L ? "" : " (" + RecapText.ago(recap.timeMs, atMs) + ")";
            return byName + " shared a death" + (to == null ? "" : " with you") + old + ": " + RecapText.summary(recap, hearts);
        }

        /** For the list: "Steve, 2 min ago: Killed by Zombie: 9❤ in 4 hits." */
        public String listLine(long nowMs, boolean hearts) {
            return byName + ", " + RecapText.ago(atMs, nowMs) + (to == null ? "" : ", only for " + toName) + ": " + RecapText.summary(recap, hearts);
        }

        /** What a click on it runs. */
        public String command() { return "/deathbreakdown shared " + id; }
    }

    /** What came of "/db share ...": the new share, or why there is none. */
    public static final class Result {
        public final Share share;
        public final String problem;

        Result(Share share, String problem) { this.share = share; this.problem = problem; }
    }

    private final List<Share> shares = new ArrayList<Share>();
    private final Map<UUID, Long> last = new HashMap<UUID, Long>();
    private final Set<UUID> hidden = new HashSet<UUID>();
    private int nextId = 1;
    private java.lang.ref.WeakReference<Object> server = new java.lang.ref.WeakReference<Object>(null);

    /** Forgets everything when this is another server than before (another single player world, for example). */
    public synchronized Shares on(Object theServer) {
        if (server.get() != theServer) {
            shares.clear();
            last.clear();
            hidden.clear();
            nextId = 1;
            server = new java.lang.ref.WeakReference<Object>(theServer);
        }
        return this;
    }

    private static Result no(String why) { return new Result(null, why); }

    /**
     * "/db share {@code typed}": nothing (the last death, for everyone), "3" (an older one), "Steve", "Steve 3", or
     * "@1700000000000" (the death of that moment, from the button in the recap).
     */
    public synchronized Result share(UUID by, String byName, List<Recap> history, String typed, Players players, RecapConfig c, long nowMs) {
        if (!c.shareDeaths) return no("Sharing deaths is turned off here.");
        if (history.isEmpty()) return no("No death to share yet.");
        Recap r = history.get(history.size() - 1);
        UUID to = null;
        for (String word : typed == null || typed.trim().isEmpty() ? new String[0] : typed.trim().split("\\s+")) {
            String low = word.toLowerCase(Locale.ROOT);
            UUID named = players.id(word); // a name first: a player can be called "3"... or "All"
            if (named != null && to == null) {
                if (named.equals(by)) return no("That's you. /db share shows it to everyone.");
                to = named;
            } else if (word.matches("[0-9]{1,4}")) {
                int n = Integer.parseInt(word);
                if (n < 1 || n > history.size()) {
                    return no("You have " + history.size() + (history.size() == 1 ? " death" : " deaths") + " saved. /db history lists them.");
                }
                r = history.get(history.size() - n);
            } else if (word.matches("@[0-9]{1,18}")) {
                r = null;
                for (Recap one : history) if (one.timeMs == Long.parseLong(word.substring(1))) r = one;
                if (r == null) return no("That death isn't saved any more.");
            } else if (!low.equals("with") && !low.equals("everyone") && !low.equals("all")) {
                return no(word + " isn't online.");
            }
        }
        Long before = last.get(by);
        long wait = before == null ? 0 : before + c.shareSeconds * 1000L - nowMs;
        if (wait > 0) {
            long s = (wait + 999) / 1000;
            return no("You just shared a death. Wait " + s + (s == 1 ? " second." : " seconds."));
        }
        if (to != null && hidden.contains(to)) return no(players.name(to) + " doesn't want to see shared deaths right now.");
        last.put(by, nowMs);
        Share out = new Share(nextId++, by, byName, to, to == null ? "" : players.name(to), nowMs, forOthers(r, c.shareItems));
        shares.add(out);
        if (shares.size() > KEPT) shares.remove(0);
        return new Result(out, "");
    }

    /** The share with this number, or null when it's gone or not for this player. */
    public synchronized Share get(int id, UUID viewer) {
        for (Share s : shares) if (s.id == id && s.visibleTo(viewer)) return s;
        return null;
    }

    /** What this player may open, newest first. */
    public synchronized List<Share> visible(UUID viewer) {
        List<Share> out = new ArrayList<Share>();
        for (int i = shares.size() - 1; i >= 0; i--) if (shares.get(i).visibleTo(viewer)) out.add(shares.get(i));
        return out;
    }

    /** "/db shared off": no more lines about other players' deaths until they leave, or type "/db shared on". */
    public synchronized void hide(UUID player, boolean hide) {
        if (hide) hidden.add(player); else hidden.remove(player);
    }

    /** Does this player get the chat line? The one who shared it always does. */
    public synchronized boolean tells(Share s, UUID player) {
        return s.by.equals(player) || (s.visibleTo(player) && !hidden.contains(player));
    }

    /** They left. The wait stays, so leaving and coming back doesn't get around it. */
    public synchronized void forget(UUID player) { hidden.remove(player); }

    public static final String HIDDEN = "You won't see shared deaths until you rejoin. /db shared on brings them back.",
            SHOWN = "You see shared deaths again.", GONE = "That shared death is gone. /db shared lists the ones you can still open.",
            NONE = "Nobody shared a death yet. /db share shows your last one to everyone.";

    /** A copy to show to someone else: marked as such, and without what was dropped unless {@code items}. */
    public static Recap forOthers(Recap r, boolean items) {
        Recap out = new Recap(r.victim, r.deathMessage, r.timeMs, r.windowMs, r.hits, r.gear, items ? r.drops : null);
        out.deathNumber = r.deathNumber;
        out.sessionDeaths = r.sessionDeaths;
        out.killerDeaths = r.killerDeaths;
        out.level = items ? r.level : 0;
        out.health = r.health;
        out.effects = r.effects;
        out.foreign = true;
        return out;
    }
}
