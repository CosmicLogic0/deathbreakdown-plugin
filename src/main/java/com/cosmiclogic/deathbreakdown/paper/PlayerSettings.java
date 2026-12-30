package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.Option;
import com.cosmiclogic.deathbreakdown.core.Palette;
import com.cosmiclogic.deathbreakdown.core.RecapConfig;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each player's own settings (/db settings). The server owner sets the defaults and the limits in config.yml; a
 * player's file in plugins/DeathBreakdown/players only holds what they changed, so new server defaults still reach
 * everyone who didn't change that setting.
 */
final class PlayerSettings {

    /** Menu pages on Paper (the screen-only pages of the mod don't exist here; the HUD is the action bar). */
    static final String GENERAL = "General", COLORS = "Colors", MARKER = "Death marker", ACTION_BAR = "Action bar", SOUND = "Sound";
    static final String[] PAGES = {GENERAL, COLORS, MARKER, ACTION_BAR, SOUND};

    /** The colors the plugin draws (chat, hover, book, marker, action bar). */
    static final Palette.Slot[] SLOTS = {Palette.Slot.TITLE, Palette.Slot.INFO, Palette.Slot.SUMMARY, Palette.Slot.TIP,
            Palette.Slot.MUTED, Palette.Slot.TIME, Palette.Slot.SOURCE, Palette.Slot.FINAL_BLOW, Palette.Slot.DAMAGE,
            Palette.Slot.ARMOR, Palette.Slot.ENCHANTS, Palette.Slot.OTHER, Palette.Slot.HEALTH, Palette.Slot.LINK,
            Palette.Slot.MARKER, Palette.Slot.HUD_TEXT, Palette.Slot.HUD_ACCENT};

    /** The settings players can change on Paper, in menu order. */
    static final List<Option> OPTIONS;

    static {
        List<String> keys = new ArrayList<String>(Arrays.asList("hearts", "showTip", "showArmor", "showEnchants", "showOther",
                "showHealthLeft", "showGear", "showDrops", "showHealth", "showEffects", "showDeathCount", "closeCalls", "closeCallHearts", "itemsWarning", "updateTicks", "colorPreset"));
        for (Palette.Slot s : SLOTS) keys.add(s.key());
        keys.addAll(Arrays.asList("markerStyle", "markerParticle", "markerSize", "markerSpacing", "markerMinutes", "markerRange",
                "markerUntilReached", "hudEnabled", "hudShowKiller", "hudShowDistance", "hudShowTime", "hudShowCoords", "hudShowItems",
                "hudCompact", "hudMinutes", "soundOnOpen", "soundKind", "soundVolume"));
        List<Option> o = new ArrayList<Option>();
        for (String k : keys) {
            Option opt = Option.get(k);
            if (opt == null) throw new IllegalStateException("no setting " + k);
            o.add(opt);
        }
        OPTIONS = o;
    }

    static String page(Option o) {
        if (o.page.equals(Option.COLORS)) return COLORS;
        if (o.page.equals(Option.MARKER)) return MARKER;
        if (o.page.equals(Option.HUD)) return ACTION_BAR;
        if (o.page.equals(Option.SOUND)) return SOUND;
        return GENERAL;
    }

    static List<Option> options(String page) {
        List<Option> out = new ArrayList<Option>();
        for (Option o : OPTIONS) if (page(o).equals(page)) out.add(o);
        return out;
    }

    static Option find(String key) {
        for (Option o : OPTIONS) if (o.key.equalsIgnoreCase(key)) return o;
        return null;
    }

    /** What the Paper menu calls a setting (the HUD is the action bar here). */
    static String label(Option o) {
        if (o.key.equals("hudEnabled")) return "Action bar";
        if (o.key.equals("showArmor")) return "Line: Armor";
        if (o.key.equals("showEnchants")) return "Line: Enchants";
        if (o.key.equals("showOther")) return "Line: Other";
        if (o.key.equals("showHealthLeft")) return "Line: Health left";
        if (o.key.equals("showGear")) return "Line: Gear";
        if (o.key.equals("showDrops")) return "Line: Items you dropped";
        if (o.key.equals("showHealth")) return "Line: Health";
        if (o.key.equals("showEffects")) return "Line: Potion effects";
        if (o.key.equals("showDeathCount")) return "Line: Death count";
        if (o.key.equals("updateTicks")) return "Update speed";
        return o.label;
    }

    static String help(Option o) {
        if (o.key.equals("hudEnabled")) return "Above your hotbar after you die: what killed you, how far and which way the spot is, and how long ago.";
        if (o.key.equals("showDrops")) return "List everything you dropped (in the details, the book and the copied text).";
        if (o.key.equals("showHealth")) return "How long it took from your last full health to 0, and how much you healed (in the details and the book).";
        if (o.key.equals("showEffects")) return "The potion effects you had when you died, and the ones that had just run out (in the details and the book).";
        if (o.key.equals("hudCompact")) return "A shorter action bar line.";
        if (o.key.startsWith("hudShow")) return o.help.replace("Show ", "Put ").replace(".", " in the action bar.");
        if (o.key.equals("updateTicks")) return "How often the death marker and action bar update, in ticks (20 ticks = 1 second).";
        if (o.key.equals("showArmor") || o.key.equals("showEnchants") || o.key.equals("showOther") || o.key.equals("showHealthLeft")
                || o.key.equals("showGear") || o.key.equals("showDeathCount"))
            return o.help + " (in the details and the book)";
        return o.help;
    }

    /** "markerStyle" -> "marker-style": how a setting is written in config.yml. */
    static String yamlKey(String key) {
        StringBuilder b = new StringBuilder();
        for (char ch : key.toCharArray()) {
            if (Character.isUpperCase(ch)) b.append('-').append(Character.toLowerCase(ch));
            else b.append(ch);
        }
        return b.toString();
    }

    /** The server owner's limits (config.yml "player-settings"). */
    static final class Limits {
        boolean enabled = true, allowMarker = true, allowBeam = true, allowActionBar = true, allowSounds = true;
        int maxMarkerMinutes = 30, maxMarkerRange = 128, minUpdateTicks = 5;
        double maxParticleSize = 2.0;
    }

    final File dir;
    RecapConfig defaults = new RecapConfig();
    Limits limits = new Limits();
    private final Map<UUID, Properties> changed = new ConcurrentHashMap<UUID, Properties>();
    private final Map<UUID, RecapConfig> cache = new ConcurrentHashMap<UUID, RecapConfig>();

    PlayerSettings(File dir) { this.dir = dir; }

    /** New defaults or limits (config.yml reloaded): every player's settings are worked out again. */
    void configure(RecapConfig defaults, Limits limits) {
        this.defaults = defaults;
        this.limits = limits;
        cache.clear();
    }

    /** A player's settings: the server defaults, then what they changed, then the server's limits. */
    RecapConfig of(UUID id) {
        if (id == null) return limited(defaults.copy());
        RecapConfig c = cache.get(id);
        if (c != null) return c;
        c = defaults.copy();
        if (limits.enabled) {
            Properties p = changes(id);
            for (String k : p.stringPropertyNames()) {
                Option o = find(k);
                if (o != null) o.set(c, p.getProperty(k));
            }
        }
        c = limited(c);
        cache.put(id, c);
        return c;
    }

    RecapConfig limited(RecapConfig c) {
        if (!limits.allowMarker) c.markerStyle = "off";
        if (!limits.allowBeam && c.markerStyle.equals("beam")) c.markerStyle = "particles";
        if (!limits.allowActionBar) c.hudEnabled = false;
        if (!limits.allowSounds) c.soundOnOpen = false;
        c.markerMinutes = Math.min(c.markerMinutes, limits.maxMarkerMinutes);
        c.markerRange = Math.min(c.markerRange, limits.maxMarkerRange);
        c.updateTicks = Math.max(c.updateTicks, limits.minUpdateTicks);
        c.markerSize = Math.min(c.markerSize, limits.maxParticleSize);
        return c;
    }

    /** Why a setting shows a different value than the player picked, or null. */
    String limitNote(Option o) {
        String k = o.key;
        if (k.equals("markerStyle") && !limits.allowMarker) return "the server turned the death marker off";
        if (k.equals("markerStyle") && !limits.allowBeam) return "the server doesn't allow the beam";
        if (k.equals("hudEnabled") && !limits.allowActionBar) return "the server turned the action bar off";
        if (k.equals("soundOnOpen") && !limits.allowSounds) return "the server turned sounds off";
        if (k.equals("markerMinutes")) return "server limit: " + limits.maxMarkerMinutes + " min";
        if (k.equals("markerRange")) return "server limit: " + limits.maxMarkerRange + " blocks";
        if (k.equals("updateTicks")) return "server limit: every " + limits.minUpdateTicks + " ticks or slower";
        if (k.equals("markerSize")) return "server limit: " + Option.fmt(limits.maxParticleSize);
        return null;
    }

    /**
     * A player changes one setting. Returns null if it was saved, otherwise what was wrong (then nothing changes;
     * numbers outside the range are moved inside it and saved, with a note).
     */
    String set(UUID id, String key, String value) {
        Option o = find(key);
        if (o == null) return "There's no setting called \"" + key + "\".";
        String v = value == null ? "" : value.trim();
        if (v.equalsIgnoreCase("default")) v = o.getDefault();
        RecapConfig test = of(id).copy();
        String problem = o.set(test, v);
        boolean number = o.kind == Option.Kind.INT || o.kind == Option.Kind.DECIMAL;
        if (problem != null && !(number && problem.contains(" is outside "))) return friendly(problem);
        Properties p = changes(id);
        p.setProperty(o.key, o.get(test));
        save(id, p);
        cache.remove(id);
        return problem == null ? null : "Saved, but " + friendly(problem);
    }

    /** "Reset to defaults": the player's file goes, they get the server defaults again. */
    void reset(UUID id) {
        changes(id).clear();
        File f = file(id);
        if (f.exists() && !f.delete()) save(id, new Properties());
        cache.remove(id);
    }

    boolean hasChanges(UUID id) { return !changes(id).isEmpty(); }

    void forget(UUID id) {
        changed.remove(id);
        cache.remove(id);
    }

    private static String friendly(String problem) {
        int eq = problem.indexOf('=');
        String s = eq > 0 ? problem.substring(eq + 1) : problem;
        return s.replace(": using", ", so it stays at").replace(": using the preset's color", "");
    }

    File file(UUID id) { return new File(dir, id + ".properties"); }

    private Properties changes(UUID id) {
        Properties p = changed.get(id);
        if (p != null) return p;
        p = new Properties();
        File f = file(id);
        if (f.isFile()) {
            InputStream in = null;
            try {
                in = new FileInputStream(f);
                p.load(in);
            } catch (IOException e) {
                p.clear(); // unreadable: the player gets the defaults
            } finally {
                if (in != null) try { in.close(); } catch (IOException ignored) {}
            }
            // Anything that isn't a Paper setting, or isn't a good value, is dropped (it falls back to the default).
            for (String k : new ArrayList<String>(p.stringPropertyNames())) {
                Option o = find(k);
                if (o == null || o.set(new RecapConfig(), p.getProperty(k)) != null && !(o.kind == Option.Kind.INT || o.kind == Option.Kind.DECIMAL)) p.remove(k);
            }
        }
        changed.put(id, p);
        return p;
    }

    private void save(UUID id, Properties p) {
        changed.put(id, p);
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        File f = file(id), tmp = new File(dir, id + ".properties.tmp");
        OutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            p.store(out, "Death Breakdown: what this player changed with /db settings (the rest comes from config.yml)");
            out.close();
            out = null;
            if (f.exists() && !f.delete()) return;
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (IOException ignored) {
        } finally {
            if (out != null) try { out.close(); } catch (IOException ignored) {}
        }
    }

    /** config.yml "player-defaults": what players start with. Bad values give a problem line and keep the built-in default. */
    static void readDefaults(org.bukkit.configuration.ConfigurationSection d, RecapConfig v, List<String> problems) {
        if (d == null) return;
        for (Option o : OPTIONS) {
            if (o.kind == Option.Kind.COLOR) applyDefault(v, o, d.get("colors." + yamlKey(o.slot.key().substring(5)).substring(1)), problems);
            else applyDefault(v, o, d.get(yamlKey(o.key)), problems);
        }
    }

    /** Reads one config.yml "player-defaults" value (and a bad one gives a problem line and keeps the default). */
    static void applyDefault(RecapConfig c, Option o, Object raw, List<String> problems) {
        if (raw == null) return;
        if (o.kind == Option.Kind.CHOICE && Boolean.FALSE.equals(raw)) raw = "off"; // YAML reads a bare off as false
        String p = o.set(c, String.valueOf(raw).toLowerCase(Locale.ROOT).equals("default") ? o.getDefault() : String.valueOf(raw));
        if (p != null) problems.add("config.yml: player-defaults." + yamlKey(o.key) + ": " + friendly(p).trim());
    }
}
