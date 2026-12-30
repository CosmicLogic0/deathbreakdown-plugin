package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Where a player last died, for the death marker and the death HUD (the action bar on Paper). The shapes and texts
 * are worked out here once, so the mod and the Paper plugin draw the same marker and say the same thing.
 */
public final class DeathSpot {
    public final double x, y, z;
    /** The dimension or world name, e.g. "minecraft:the_nether" or "world_nether". */
    public final String dim;
    public final long timeMs;
    /** What dealt the final blow, e.g. "Zombie (Iron Sword)"; "" if nothing did. */
    public final String killer;
    /** Set once the player gets back to the spot (then the marker can hide). */
    public boolean reached;
    /** Counts how long the dropped items stay (1.7.0); null = nothing was dropped. */
    public ItemTimer items;

    public DeathSpot(double x, double y, double z, String dim, long timeMs, String killer) {
        this.x = x; this.y = y; this.z = z; this.dim = dim; this.timeMs = timeMs; this.killer = killer == null ? "" : killer;
    }

    public static String dimensionName(String dim) {
        String d = dim.toLowerCase(Locale.ROOT);
        if (d.contains("the_nether") || d.endsWith("_nether")) return "the Nether";
        if (d.contains("the_end") || d.endsWith("_the_end")) return "the End";
        if (d.contains("overworld") || d.equals("world")) return "the Overworld";
        return "another dimension";
    }

    /**
     * Whether the marker should be drawn now for a player {@code dist} blocks away in the same dimension (marks the
     * spot reached when they stand next to it, 5 seconds after dying).
     */
    public boolean markerShows(RecapConfig c, double dist, long now) {
        if (c.markerStyle.equals("off")) return false;
        if (now - timeMs > c.markerMinutes * 60_000L) return false;
        if (dist < 3 && now - timeMs > 5000) reached = true;
        if (reached && c.markerUntilReached) return false;
        return dist <= c.markerRange;
    }

    /** The points of the marker: a ring on the ground plus a short column ("particles"), or a 32-block line up ("beam"). */
    public List<double[]> markerPoints(RecapConfig c) {
        List<double[]> out = new ArrayList<double[]>();
        double step = Math.max(0.25, c.markerSpacing);
        if (c.markerStyle.equals("beam")) {
            for (double h = 0; h <= 32; h += step) out.add(new double[]{x, y + h, z});
        } else if (!c.markerStyle.equals("off")) {
            double r = 0.8;
            int n = Math.max(6, (int) Math.ceil(2 * Math.PI * r / step));
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n;
                out.add(new double[]{x + Math.cos(a) * r, y + 0.15, z + Math.sin(a) * r});
            }
            for (double h = 0.5; h <= 2.5; h += step) out.add(new double[]{x, y + h, z});
        }
        return out;
    }

    /** The HUD lines ("" lines left out), or nothing once it's too old. {@code dist} -1 = the spot is in another dimension. */
    public List<String> hudLines(RecapConfig c, int dist, String arrow, long now) {
        List<String> out = new ArrayList<String>();
        if (now - timeMs > c.hudMinutes * 60_000L) return out;
        String who = killer.isEmpty() ? "Last death" : killer;
        String where = dist < 0 ? "in " + dimensionName(dim) : dist + " blocks " + arrow;
        String when = RecapText.ago(timeMs, now);
        String left = c.hudShowItems && items != null ? items.text() : "";
        if (!left.isEmpty()) left = "Items: " + left;
        String coords = String.format(Locale.ROOT, "%d, %d, %d", (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        if (c.hudCompact) {
            StringBuilder b = new StringBuilder("☠");
            if (c.hudShowKiller) b.append(' ').append(who);
            if (c.hudShowDistance) b.append(" · ").append(where);
            if (c.hudShowTime) b.append(" · ").append(when);
            if (!left.isEmpty()) b.append(" · ").append(left);
            if (c.hudShowCoords) b.append(" · ").append(coords);
            out.add(b.toString());
            return out;
        }
        out.add("☠ " + (c.hudShowKiller ? who : "Last death"));
        if (c.hudShowDistance) out.add(where);
        if (c.hudShowTime) out.add(when);
        if (!left.isEmpty()) out.add(left);
        if (c.hudShowCoords) out.add(coords);
        return out;
    }

    /** An arrow pointing the way to go, from the angle (degrees) between where you look and where the spot is. */
    public static String arrow(double deg) {
        double a = ((deg % 360) + 360) % 360;
        String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        return arrows[(int) Math.round(a / 45) % 8];
    }

    /** The angle for {@link #arrow}: from a player at (px, pz) looking at {@code yaw} (Minecraft degrees) to the spot. */
    public double angleFrom(double px, double pz, float yaw) {
        return Math.toDegrees(Math.atan2(-(x - px), z - pz)) - yaw;
    }
}
