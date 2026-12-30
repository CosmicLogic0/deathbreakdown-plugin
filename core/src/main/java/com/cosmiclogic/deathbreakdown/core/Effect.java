package com.cosmiclogic.deathbreakdown.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** One potion effect a player had when they died, or that ended in the last seconds before (1.9.0). Immutable. */
public final class Effect {
    /** Longer than this is a beacon, a command or "infinite": no time is shown. */
    public static final long NO_END = -1;

    public final String id;
    public final String name;
    /** 1 = the plain effect, 2 = "II"... */
    public final int level;
    /** How long it would have lasted, or {@link #NO_END}. */
    public final long leftMs;
    /** How long before the death it ended; 0 = still there. */
    public final long endedMs;
    /** It was taken away before its time was up (milk, a totem, a command). */
    public final boolean early;

    /** {@code id} like "minecraft:fire_resistance"; {@code name} null = made from the id. */
    public Effect(String id, String name, int level, long leftMs) { this(id, name, level, leftMs, 0, false); }

    Effect(String id, String name, int level, long leftMs, long endedMs, boolean early) {
        this.id = modern(id);
        this.name = name == null || name.isEmpty() ? pretty(this.id) : name;
        this.level = Math.max(1, level);
        this.leftMs = leftMs < 0 || leftMs > 6 * 3600_000L ? NO_END : leftMs;
        this.endedMs = Math.max(0, endedMs);
        this.early = early;
    }

    Effect ended(long msBefore) { return new Effect(id, name, level, leftMs, Math.max(1, msBefore), leftMs == NO_END || leftMs > 1500); }

    /** 1 helps, -1 hurts, 0 = neither, or a modded one we don't know. */
    public int kind() {
        String[] k = KNOWN.get(key());
        return k == null ? 0 : k[0].equals("+") ? 1 : k[0].equals("-") ? -1 : 0;
    }

    /** What it does, or "" for a modded one. */
    public String help() {
        String[] k = KNOWN.get(key());
        return k == null ? "" : k[1];
    }

    boolean is(String key) { return key.equals(key()); }

    private String key() { return id.startsWith("minecraft:") ? id.substring(10) : id; }

    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    /** "Strength II" */
    public String title() { return level == 1 ? name : name + " " + (level <= ROMAN.length ? ROMAN[level - 1] : String.valueOf(level)); }

    /** "1:20", or "" without an end. */
    public String time() {
        if (leftMs == NO_END) return "";
        long s = (leftMs + 500) / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** "ran out 2.4s before you died" */
    public String endedText() {
        return (early ? "was taken away " : "ran out ") + String.format(Locale.ROOT, "%.1f", endedMs / 1000F) + "s before you died";
    }

    /** "Strength II (1:20)" or "Fire Resistance (ran out 2.4s before)" for the row in the recap. */
    public String text() {
        if (endedMs > 0) return title() + " (" + (early ? "gone " : "ran out ") + String.format(Locale.ROOT, "%.1f", endedMs / 1000F) + "s before)";
        String t = time();
        return t.isEmpty() ? title() : title() + " (" + t + ")";
    }

    // ---- names ----

    /** Bukkit's names from before the game had ids. */
    private static final String[] OLD = {"slow", "slowness", "fast_digging", "haste", "slow_digging", "mining_fatigue", "increase_damage", "strength",
            "heal", "instant_health", "harm", "instant_damage", "jump", "jump_boost", "confusion", "nausea", "damage_resistance", "resistance"};

    private static String modern(String id) {
        String s = id == null || id.isEmpty() ? "unknown" : id.toLowerCase(Locale.ROOT);
        if (s.indexOf(':') >= 0) return s;
        for (int i = 0; i < OLD.length; i += 2) if (OLD[i].equals(s)) s = OLD[i + 1];
        return "minecraft:" + s;
    }

    private static String pretty(String id) {
        if (id.endsWith(":dolphins_grace")) return "Dolphin's Grace";
        return DamageLabels.pretty(id.substring(id.indexOf(':') + 1)).replace(" Of ", " of ").replace(" The ", " the ");
    }

    private static final Map<String, String[]> KNOWN = new HashMap<String, String[]>();

    private static void known(String key, String kind, String help) { KNOWN.put(key, new String[]{kind, help}); }

    static {
        known("speed", "+", "You run faster.");
        known("slowness", "-", "You walk slower.");
        known("haste", "+", "You mine and attack faster.");
        known("mining_fatigue", "-", "You mine and attack slower.");
        known("strength", "+", "Your melee hits do more damage.");
        known("jump_boost", "+", "You jump higher and take less fall damage.");
        known("nausea", "-", "Your view wobbles.");
        known("regeneration", "+", "You get health back over time.");
        known("resistance", "+", "You take a fifth less damage per level.");
        known("fire_resistance", "+", "Fire and lava can't hurt you.");
        known("water_breathing", "+", "You can't drown.");
        known("invisibility", "+", "Mobs only see you up close.");
        known("blindness", "-", "You only see what's close, and can't sprint.");
        known("night_vision", "+", "You see in the dark.");
        known("hunger", "-", "You get hungry faster.");
        known("weakness", "-", "Your melee hits do less damage.");
        known("poison", "-", "You lose health, but never the last half heart.");
        known("wither", "-", "You lose health, and it can kill you.");
        known("health_boost", "+", "You have more hearts.");
        known("absorption", "+", "Gold hearts take the damage first.");
        known("saturation", "+", "You don't get hungry.");
        known("glowing", " ", "Everyone sees your outline through walls.");
        known("levitation", "-", "You float up, and fall when it ends.");
        known("luck", "+", "Better loot.");
        known("unluck", "-", "Worse loot.");
        known("slow_falling", "+", "You fall slowly and take no fall damage.");
        known("conduit_power", "+", "You breathe, see and mine well under water.");
        known("dolphins_grace", "+", "You swim faster.");
        known("bad_omen", "-", "A raid or an ominous trial can start.");
        known("hero_of_the_village", "+", "Villagers sell cheaper.");
        known("darkness", "-", "Your view goes dark.");
        known("trial_omen", "-", "Trial spawners are ominous.");
        known("raid_omen", "-", "A raid is about to start.");
        known("wind_charged", "-", "A burst of wind when you die.");
        known("weaving", "-", "Cobwebs appear when you die.");
        known("oozing", "-", "Slimes appear when you die.");
        known("infested", "-", "Silverfish can appear when you're hurt.");
        known("breath_of_the_nautilus", "+", "Your air doesn't go down under water.");
    }
}
