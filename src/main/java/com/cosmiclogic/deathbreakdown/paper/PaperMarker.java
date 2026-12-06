package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.DeathSpot;
import com.cosmiclogic.deathbreakdown.core.Hit;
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
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.Collections;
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
        spots.put(p.getUniqueId(), new DeathSpot(l.getX(), l.getY(), l.getZ(), l.getWorld() == null ? "" : l.getWorld().getName(),
                System.currentTimeMillis(), fb == null ? "" : RecapText.source(fb)));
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
        if (same && s.markerShows(c, Math.sqrt(dx * dx + dy * dy + dz * dz), now)) {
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
        int rgb = c.palette().get(Palette.Slot.MARKER);
        Color color = Color.fromRGB(rgb & 0xFFFFFF);
        boolean modern = LogicVersion.current().isAtLeast(1, 13, 0);
        if (c.markerParticle.equals("dust")) {
            if (!modern || Math.abs(c.markerSize - 1.0) < 0.01) {
                LogicParticles.point(p, x, y, z, color, LogicParticles.FAR); // 1.12 dust has one size
            } else {
                SizedDust.spawn(p, color, (float) c.markerSize, x, y, z);
            }
            particlesSent++;
            return;
        }
        Particle type = type(c.markerParticle);
        if (type != null) {
            spawn(p, type, x, y, z, null);
            particlesSent++;
        }
    }

    /** The Bukkit particle for a setting value (names changed in 1.20.5). */
    static Particle type(String name) {
        if (name.equals("flame")) return find("FLAME");
        if (name.equals("end_rod")) return find("END_ROD");
        if (name.equals("happy_villager")) return find("HAPPY_VILLAGER", "VILLAGER_HAPPY");
        if (name.equals("heart")) return find("HEART");
        if (name.equals("portal")) return find("PORTAL");
        if (name.equals("crit")) return find("CRIT");
        return find("DUST", "REDSTONE");
    }

    static Particle find(String... names) {
        for (String n : names) for (Particle p : Particle.values()) if (p.name().equals(n)) return p;
        return null;
    }

    private static volatile boolean looked;
    private static Method far;

    /**
     * Paper's long-distance spawnParticle (13 arguments, force = true), found like LogicLib's FarParticles does.
     * Temporary until LogicLib's particles take a size and other particle types (Library Request LR-018).
     */
    static Method farMethod() {
        if (!looked) {
            for (Method m : World.class.getMethods()) {
                Class<?>[] t = m.getParameterTypes();
                if (m.getName().equals("spawnParticle") && t.length == 13 && t[0] == Particle.class && t[1] == List.class
                        && t[2] == Player.class && t[12] == boolean.class) far = m;
            }
            looked = true;
        }
        return far;
    }

    static void spawn(Player p, Particle type, double x, double y, double z, Object data) {
        Method m = farMethod();
        if (m != null) {
            try {
                m.invoke(p.getWorld(), type, Collections.singletonList(p), null, x, y, z, 1, 0.0, 0.0, 0.0, 0.0, data, true);
                return;
            } catch (Throwable ignored) {
            }
        }
        if (data == null) p.spawnParticle(type, x, y, z, 1, 0, 0, 0, 0);
        else p.spawnParticle(type, x, y, z, 1, 0, 0, 0, 0, data);
    }

    /** Dust with a size: 1.13+ only, so it's in its own class that 1.12 never loads. */
    static final class SizedDust {
        static void spawn(Player p, Color color, float size, double x, double y, double z) {
            Particle dust = find("DUST", "REDSTONE");
            if (dust != null) PaperMarker.spawn(p, dust, x, y, z, new Particle.DustOptions(color, size));
        }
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
