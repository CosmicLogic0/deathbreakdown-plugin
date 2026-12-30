package com.cosmiclogic.deathbreakdown.core;

import java.util.List;

/** Everything shown for one death. Immutable. */
public final class Recap {
    public final String victim;
    public final String deathMessage;
    public final long timeMs;
    public final long windowMs;
    public final List<Hit> hits; // oldest first; the last one is the final blow
    /** What the player wore and held when they died (1.3.0); empty if nothing, or if an older version made this recap. */
    public final List<Gear> gear;
    /** What the player lost (1.7.0); empty if nothing, with keepInventory, or if an older version made this recap. */
    public final List<Drop> drops;
    /**
     * Which death this was (1.4.0): of all of them, since the player joined, and by this killer. 0 = not known (an older
     * version made this recap). Set once by {@link DeathStats#onDeath} right after the recap is built.
     */
    public volatile int deathNumber, sessionDeaths, killerDeaths;
    /** The experience level that was lost (1.7.0); 0 = none, or not known. Set right after the recap is built. */
    public volatile int level;
    /** How their health went up and down (1.8.0), oldest first; empty if not known. Set right after the recap is built. */
    public volatile List<HealthLine.Point> health = java.util.Collections.emptyList();
    /** The potion effects they had, and the ones that had just ended (1.9.0). Set right after the recap is built. */
    public volatile List<Effect> effects = java.util.Collections.emptyList();

    /** Someone else's death (1.11.0): shared by them, or looked up by an operator. The texts say "they" then. */
    public volatile boolean foreign;

    /** Pinned by the player (1.12.0): newer deaths don't push it out of the history. See {@link DeathList}. */
    public volatile boolean pinned;

    public Recap(String victim, String deathMessage, long timeMs, long windowMs, List<Hit> hits) {
        this(victim, deathMessage, timeMs, windowMs, hits, null);
    }

    public Recap(String victim, String deathMessage, long timeMs, long windowMs, List<Hit> hits, List<Gear> gear) {
        this(victim, deathMessage, timeMs, windowMs, hits, gear, null);
    }

    public Recap(String victim, String deathMessage, long timeMs, long windowMs, List<Hit> hits, List<Gear> gear, List<Drop> drops) {
        this.victim = victim == null ? "" : victim;
        this.deathMessage = deathMessage == null ? "" : deathMessage;
        this.timeMs = timeMs;
        this.windowMs = windowMs;
        this.hits = hits;
        this.gear = gear == null ? java.util.Collections.<Gear>emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<Gear>(gear));
        this.drops = drops == null ? java.util.Collections.<Drop>emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<Drop>(drops));
    }

    public Hit finalBlow() { return hits.isEmpty() ? null : hits.get(hits.size() - 1); }

    /** How many items were dropped (not the ones that vanished). */
    public int dropCount() { int n = 0; for (Drop d : drops) if (!d.gone) n += d.count; return n; }

    public float totalRaw() { float t = 0; for (Hit h : hits) t += h.raw; return t; }
    public float totalDealt() { float t = 0; for (Hit h : hits) t += h.dealt; return t; }
    public float totalArmor() { float t = 0; for (Hit h : hits) t += h.armor; return t; }
    public float totalEnchants() { float t = 0; for (Hit h : hits) t += h.enchants; return t; }
    public float totalOther() { float t = 0; for (Hit h : hits) t += h.effects + h.absorbed + h.blocked; return t; }

    /** The source that took the most health overall, which may not be the final blow. */
    public String biggestSource() {
        java.util.Map<String, Float> sum = new java.util.LinkedHashMap<String, Float>();
        for (Hit h : hits) {
            Float v = sum.get(h.source);
            sum.put(h.source, (v == null ? 0 : v) + h.dealt);
        }
        String best = null; float bestV = -1;
        for (java.util.Map.Entry<String, Float> e : sum.entrySet()) {
            if (e.getValue() > bestV) { best = e.getKey(); bestV = e.getValue(); }
        }
        return best == null ? "" : best;
    }
}
