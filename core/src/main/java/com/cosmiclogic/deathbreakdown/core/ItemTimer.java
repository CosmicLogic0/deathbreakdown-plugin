package com.cosmiclogic.deathbreakdown.core;

/**
 * How long the items you dropped stay on the ground (1.7.0). The game deletes them after 5 minutes, but only counts
 * while the place is loaded: walking far away stops the clock. So this counts the same way, from what the player's own
 * game (or the server, on Paper) has loaded, and says "about", because other players there keep the clock running too.
 */
public final class ItemTimer {
    public static final long LIFE_MS = 300_000L;
    /** Warn when this much is left. */
    public static final long WARN_MS = 60_000L;

    /** Which death: {@link Recap#timeMs}. */
    public final long deathMs;
    private long counted, last;
    private boolean warned;
    /** The player got back to the spot: they can see the items for themselves. */
    private boolean back;

    private final long life;

    public ItemTimer(long deathMs) { this(deathMs, LIFE_MS); }

    /** {@code lifeMs}: servers can make items stay longer or shorter (item-despawn-rate in spigot.yml). */
    public ItemTimer(long deathMs, long lifeMs) {
        this.deathMs = deathMs;
        this.life = Math.max(1000, lifeMs);
    }

    /** Call about once a second or more often. {@code loaded} = the place is loaded and the game isn't paused. */
    public void tick(long now, boolean loaded, double dist) {
        // A longer gap than 3 seconds means nobody was counting (world change, a frozen game): leave it out.
        if (last != 0 && loaded && now > last && now - last <= 3000) counted += now - last;
        last = now;
        if (dist >= 0 && dist < 3 && counted > 5000) back = true;
    }

    public long leftMs() { return Math.max(0, life - counted); }

    public boolean gone() { return leftMs() == 0; }

    /** "about 4:32 left", "probably gone", or "" once you were back at the spot. */
    public String text() {
        if (back) return "";
        long s = (leftMs() + 999) / 1000;
        return s == 0 ? "probably gone" : "about " + s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60 + " left";
    }

    /** True once, when a minute is left and you're not back yet. */
    public boolean warnNow() {
        if (warned || back || leftMs() > WARN_MS || gone()) return false;
        warned = true;
        return true;
    }

    public static final String WARNING = "Your items disappear in about a minute!";
}
