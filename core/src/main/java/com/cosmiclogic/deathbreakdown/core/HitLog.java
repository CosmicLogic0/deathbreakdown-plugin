package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps each player's recent hits and their last few recaps (the history). Thread-safe so it can be used from Paper's
 * async events. Hits older than the window are dropped as new ones arrive, and the history is capped per player and
 * in total players, so memory stays tiny on big servers.
 */
public final class HitLog {
    /** Hard cap on hits kept per player, in case something hits hundreds of times a second. */
    public static final int MAX_HITS = 64;

    /** Players whose history is kept in memory (least recently used dropped first). */
    public static final int MAX_PLAYERS = 1000;

    private final Map<UUID, Deque<Hit>> recent = new HashMap<UUID, Deque<Hit>>();
    private final LinkedHashMap<UUID, Deque<Recap>> history = new LinkedHashMap<UUID, Deque<Recap>>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Deque<Recap>> eldest) { return size() > MAX_PLAYERS; }
    };
    /** The health of living players in the last seconds, only the changes (1.8.0). */
    private final Map<UUID, Deque<HealthLine.Point>> health = new HashMap<UUID, Deque<HealthLine.Point>>();
    /** The potion effects of living players, and the ones that ended in the last seconds (1.9.0). */
    private final Map<UUID, Effects.Watch> effects = new HashMap<UUID, Effects.Watch>();
    /** Who is in a fight, and their last close call (1.10.0). */
    private final Map<UUID, Fight.Watch> fights = new HashMap<UUID, Fight.Watch>();
    private volatile long windowMs;
    private volatile int historySize = 5;

    public HitLog(long windowMs) { this.windowMs = windowMs; }

    public void setHistorySize(int n) {
        historySize = Math.max(1, Math.min(20, n));
        synchronized (this) {
            for (Deque<Recap> d : history.values()) while (d.size() > historySize) d.removeFirst();
        }
    }
    public int historySize() { return historySize; }

    public void setWindowMs(long windowMs) { this.windowMs = windowMs; }
    public long windowMs() { return windowMs; }

    public synchronized void add(UUID player, Hit hit) {
        Deque<Hit> q = recent.get(player);
        if (q == null) { q = new ArrayDeque<Hit>(); recent.put(player, q); }
        q.addLast(hit);
        prune(q, hit.timeMs);
        while (q.size() > MAX_HITS) q.removeFirst();
        if (hit.dealt + hit.absorbed < 0.005F) return;
        Fight.Watch w = fights.get(player);
        if (w == null) fights.put(player, w = new Fight.Watch());
        w.hit(hit.timeMs);
        if (hit.healthAfter <= CLOSE_POINTS && w.lower(hit.healthAfter)) w.low(fight(player, hit.timeMs, hit.healthAfter, 0));
    }

    /** The most health that can count as a close call: 5 hearts. */
    static final float CLOSE_POINTS = 10;

    /** What happened to a living player in the last seconds (1.10.0). Changes nothing. */
    public synchronized Fight fight(UUID player, long nowMs, float health, float gold) {
        List<Hit> hits = new ArrayList<Hit>();
        Deque<Hit> q = recent.get(player);
        if (q != null) for (Hit h : q) if (h.timeMs >= nowMs - windowMs) hits.add(h);
        Recap r = new Recap("", "", nowMs, windowMs, Collections.unmodifiableList(hits));
        Deque<HealthLine.Point> line = this.health.get(player);
        List<HealthLine.Point> points = new ArrayList<HealthLine.Point>();
        if (line != null) {
            for (HealthLine.Point p : line) { // the window, plus what they had when it began
                if (points.size() == 1 && p.timeMs <= nowMs - windowMs) points.clear();
                points.add(p);
            }
        }
        r.health = Collections.unmodifiableList(HealthLine.build(points, hits, nowMs, windowMs, health, gold));
        Effects.Watch w = effects.get(player);
        if (w != null) r.effects = w.atDeath(nowMs);
        return new Fight(r, health, gold);
    }

    /**
     * Called with {@link #sample}: the fight that just ended, if the player got out with {@code atMost} health points or
     * less; otherwise null. A fight ends after five seconds without damage (half the window if that is shorter), and
     * there is at most one close call a minute.
     */
    public synchronized Fight closeCall(UUID player, long nowMs, float atMost) {
        Fight.Watch w = fights.get(player);
        return w == null ? null : w.over(nowMs, Math.min(5000, windowMs / 2), atMost);
    }

    /** The last close call since they joined, or null. */
    public synchronized Fight lastCloseCall(UUID player) {
        Fight.Watch w = fights.get(player);
        return w == null ? null : w.told;
    }

    /** Called a few times a second for living players: remembers their health, gold hearts and food when one changed. */
    public synchronized void sample(UUID player, long nowMs, float hp, float gold, int food) {
        Deque<HealthLine.Point> q = health.get(player);
        if (q == null) { q = new ArrayDeque<HealthLine.Point>(); health.put(player, q); }
        HealthLine.Point p = new HealthLine.Point(nowMs, hp, gold, food);
        if (q.isEmpty() || !q.peekLast().same(p)) q.addLast(p);
        trim(q, nowMs);
    }

    /** Called together with {@link #sample}, and right before {@link #onDeath}: the potion effects the player has now. */
    public synchronized void effects(UUID player, long nowMs, List<Effect> now) {
        Effects.Watch w = effects.get(player);
        if (w == null) {
            if (now.isEmpty()) return;
            effects.put(player, w = new Effects.Watch());
        }
        w.see(nowMs, now, windowMs);
    }

    /** Keeps the window, plus the last point before it (what the player had when it began). */
    private void trim(Deque<HealthLine.Point> q, long nowMs) {
        long cutoff = nowMs - windowMs;
        while (q.size() > 1) {
            HealthLine.Point first = q.removeFirst();
            if (q.peekFirst().timeMs > cutoff && q.size() < HealthLine.MAX_POINTS) { q.addFirst(first); return; }
        }
    }

    /**
     * Called on death. Builds the recap from the hits inside the window and marks the newest one as the final blow.
     * If no hit was recorded (e.g. /kill with no damage event), {@code fallback} becomes the only row.
     */
    public synchronized Recap onDeath(UUID player, String victim, String deathMessage, long nowMs, Hit fallback) {
        return onDeath(player, victim, deathMessage, nowMs, fallback, null);
    }

    /** Same, with what the player wore and held. */
    public synchronized Recap onDeath(UUID player, String victim, String deathMessage, long nowMs, Hit fallback, List<Gear> gear) {
        return onDeath(player, victim, deathMessage, nowMs, fallback, gear, null);
    }

    public synchronized Recap onDeath(UUID player, String victim, String deathMessage, long nowMs, Hit fallback, List<Gear> gear, List<Drop> drops) {
        Fight.Watch fight = fights.get(player);
        if (fight != null) fight.low(null); // no close call
        Deque<Hit> q = recent.remove(player);
        List<Hit> hits = new ArrayList<Hit>();
        if (q != null) {
            prune(q, nowMs);
            hits.addAll(q);
        }
        if (hits.isEmpty() && fallback != null) hits.add(fallback);
        if (!hits.isEmpty()) {
            int i = hits.size() - 1;
            hits.set(i, hits.get(i).asFinalBlow());
        }
        Recap r = new Recap(victim, deathMessage, nowMs, windowMs, Collections.unmodifiableList(hits), gear, drops);
        Deque<HealthLine.Point> line = health.remove(player);
        if (line != null) trim(line, nowMs);
        r.health = Collections.unmodifiableList(HealthLine.build(line == null ? new ArrayList<HealthLine.Point>()
                : new ArrayList<HealthLine.Point>(line), hits, nowMs, windowMs));
        Effects.Watch w = effects.remove(player);
        if (w != null) r.effects = w.atDeath(nowMs);
        Deque<Recap> h = history.get(player);
        if (h == null) { h = new ArrayDeque<Recap>(); history.put(player, h); }
        h.addLast(r);
        while (h.size() > historySize) h.removeFirst();
        return r;
    }

    /** The newest recap, or null. */
    public synchronized Recap last(UUID player) {
        Deque<Recap> h = history.get(player);
        return h == null || h.isEmpty() ? null : h.peekLast();
    }

    /** Oldest first; empty if none. */
    public synchronized List<Recap> history(UUID player) {
        Deque<Recap> h = history.get(player);
        return h == null ? new ArrayList<Recap>() : new ArrayList<Recap>(h);
    }

    /** Puts recaps loaded from disk back (oldest first), keeping any newer ones already in memory. */
    public synchronized void restore(UUID player, List<Recap> saved) {
        if (saved == null || saved.isEmpty()) return;
        Deque<Recap> now = history.get(player);
        Deque<Recap> merged = new ArrayDeque<Recap>(saved);
        if (now != null) for (Recap r : now) if (!contains(merged, r)) merged.addLast(r);
        while (merged.size() > historySize) merged.removeFirst();
        history.put(player, merged);
    }

    private static boolean contains(Deque<Recap> d, Recap r) {
        for (Recap x : d) if (x.timeMs == r.timeMs && x.victim.equals(r.victim)) return true;
        return false;
    }

    /** Clears a player's live hits (respawn without death, e.g. changing dimension through the End portal). */
    public synchronized void reset(UUID player) { recent.remove(player); fights.remove(player); health.remove(player); effects.remove(player); }

    /** A player left: drop their live hits. Their history stays (capped), so /deathbreakdown still works after a relog. */
    public synchronized void forget(UUID player) { recent.remove(player); fights.remove(player); health.remove(player); effects.remove(player); }

    /** Forget everything about a player, history too. */
    public synchronized void forgetAll(UUID player) { recent.remove(player); fights.remove(player); health.remove(player); effects.remove(player); history.remove(player); }

    public synchronized int trackedPlayers() { return recent.size(); }

    private void prune(Deque<Hit> q, long nowMs) {
        long cutoff = nowMs - windowMs;
        while (!q.isEmpty() && q.peekFirst().timeMs < cutoff) q.removeFirst();
    }
}
