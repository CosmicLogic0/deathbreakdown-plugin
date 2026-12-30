package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.DeathSpot;
import com.cosmiclogic.deathbreakdown.core.Hit;
import com.cosmiclogic.deathbreakdown.core.ItemTimer;
import com.cosmiclogic.deathbreakdown.core.Palette;
import com.cosmiclogic.deathbreakdown.core.Recap;
import com.cosmiclogic.deathbreakdown.core.RecapConfig;
import com.cosmiclogic.deathbreakdown.core.RecapText;
import com.cosmiclogic.logiclib.paper.LogicParticles;
import com.cosmiclogic.logiclib.paper.LogicText;
import com.cosmiclogic.logiclib.paper.LogicVersion;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The 1.2.0 extras on Paper, all off by default: the death marker (particles or a beam at the spot, only the player who
 * died sees it), the action bar (what killed you, how far and which way, how long ago) and a sound when the recap opens.
 */
final class PaperMarker implements Runnable {
    private final DeathBreakdownPlugin plugin;
    final Map<UUID, DeathSpot> spots = new ConcurrentHashMap<UUID, DeathSpot>();
    private long ticks;
    /** For the selftest. */
    static volatile int particlesSent, actionBars, soundsPlayed;

    PaperMarker(DeathBreakdownPlugin plugin) { this.plugin = plugin; }

    void onDeath(Player p, Recap r) {
        Location l = p.getLocation();
        Hit fb = r.finalBlow();
        DeathSpot spot = new DeathSpot(l.getX(), l.getY(), l.getZ(), l.getWorld() == null ? "" : l.getWorld().getName(),
                System.currentTimeMillis(), fb == null ? "" : RecapText.source(fb));
        if (r.dropCount() > 0) spot.items = new ItemTimer(r.timeMs, despawnTicks(spot.dim) * 50L);
        spots.put(p.getUniqueId(), spot);
    }

    /** How long items stay in this world: item-despawn-rate in spigot.yml (6000 ticks unless the owner changed it). */
    static int despawnTicks(String world) {
        try {
            org.bukkit.configuration.file.YamlConfiguration y = Bukkit.spigot().getConfig();
            return y.getInt("world-settings." + world + ".item-despawn-rate", y.getInt("world-settings.default.item-despawn-rate", 6000));
        } catch (Throwable t) {
            return 6000;
        }
    }

    /** "about 4:32 left" for the newest death, "" for older ones or when it isn't known. */
    String itemsLeft(UUID id, Recap r) {
        DeathSpot s = spots.get(id);
        return s == null || s.items == null || s.items.deathMs != r.timeMs ? "" : s.items.text();
    }

    private static void countItems(Player p, DeathSpot s, RecapConfig c, long now) {
        org.bukkit.World w = Bukkit.getWorld(s.dim);
        boolean loaded = w != null && w.isChunkLoaded((int) Math.floor(s.x) >> 4, (int) Math.floor(s.z) >> 4);
        double dist = -1;
        if (!p.isDead() && p.getWorld().equals(w)) dist = p.getLocation().distance(new Location(w, s.x, s.y, s.z));
        s.items.tick(now, loaded, dist);
        if (c.itemsWarning && s.items.warnNow()) actionBar(p, LogicText.color("&6" + ItemTimer.WARNING));
    }

    void forget(UUID id) { spots.remove(id); }

    /** Every tick; each player's marker and action bar update every "updateTicks" ticks (their setting). */
    @Override
    public void run() {
        ticks++;
        if (spots.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            DeathSpot s = spots.get(p.getUniqueId());
            if (s == null) continue;
            RecapConfig c = plugin.settings.of(p.getUniqueId());
            if (s.items != null && ticks % 20 == 0) {
                try { countItems(p, s, c, now); } catch (Throwable ignored) { /* never break the server tick */ }
            }
            if (ticks % Math.max(1, c.updateTicks) != 0) continue;
            if (c.markerStyle.equals("off") && !c.hudEnabled) continue;
            try {
                update(p, s, c, now);
            } catch (Throwable t) {
                // never break the server tick over a particle or an action bar
            }
        }
    }

    private void update(Player p, DeathSpot s, RecapConfig c, long now) {
        Location l = p.getLocation();
        boolean same = l.getWorld() != null && l.getWorld().getName().equals(s.dim);
        double dx = s.x - l.getX(), dy = s.y - l.getY(), dz = s.z - l.getZ();
        if (c.hudEnabled) {
            int flat = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
            List<String> lines = s.hudLines(c, same ? flat : -1, DeathSpot.arrow(s.angleFrom(l.getX(), l.getZ(), l.getYaw())), now);
            if (!lines.isEmpty()) actionBar(p, actionBarText(lines, c));
        }
        if (same && !p.isDead() && s.markerShows(c, Math.sqrt(dx * dx + dy * dy + dz * dz), now)) {
            for (double[] pt : s.markerPoints(c)) particle(p, c, pt[0], pt[1], pt[2]);
        }
    }

    /** One line: the first part in the accent color, the rest in the text color. */
    static String actionBarText(List<String> lines, RecapConfig c) {
        StringBuilder b = new StringBuilder(PaperColors.col(c, Palette.Slot.HUD_ACCENT, "&6")).append(lines.get(0));
        for (int i = 1; i < lines.size(); i++) b.append(PaperColors.col(c, Palette.Slot.HUD_TEXT, "&f")).append(" · ").append(lines.get(i));
        return LogicText.color(b.toString());
    }

    static void actionBar(Player p, String text) {
        try {
            p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
            actionBars++;
        } catch (Throwable ignored) {
        }
    }

    // ---- particles ----

    /** One marker particle for this player only, drawn up to the marker's range (not just 32 blocks) where the server can. */
    static void particle(Player p, RecapConfig c, double x, double y, double z) {
        Color color = Color.fromRGB(c.palette().get(Palette.Slot.MARKER) & 0xFFFFFF);
        if (LogicParticles.point(p, c.markerParticle, x, y, z, color, c.markerSize, LogicParticles.FAR)) particlesSent++;
    }

    // ---- sound ----

    /** The sound for a setting value; the names differ on old versions. */
    static String soundKey(String kind) {
        boolean v113 = LogicVersion.current().isAtLeast(1, 13, 0), v114 = LogicVersion.current().isAtLeast(1, 14, 0);
        if (kind.equals("bell")) return v113 ? "minecraft:block.note_block.bell" : "minecraft:block.note.bell";
        if (kind.equals("xp")) return "minecraft:entity.experience_orb.pickup";
        return v114 ? "minecraft:item.book.page_turn" : "minecraft:ui.button.click";
    }

    static void playSound(Player p, RecapConfig c) {
        if (!c.soundOnOpen || c.soundVolume <= 0) return;
        try {
            p.playSound(p.getLocation(), soundKey(c.soundKind), c.soundVolume / 100F, 1F);
            soundsPlayed++;
        } catch (Throwable ignored) {
        }
    }
}
