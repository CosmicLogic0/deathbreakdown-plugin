package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.DeathSpot;
import com.cosmiclogic.deathbreakdown.core.Option;
import com.cosmiclogic.deathbreakdown.core.Palette;
import com.cosmiclogic.deathbreakdown.core.Recap;
import com.cosmiclogic.deathbreakdown.core.RecapConfig;
import com.cosmiclogic.deathbreakdown.core.SettingsCheck;
import com.cosmiclogic.logiclib.paper.LogicVersion;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The 1.2.0 part of "/deathbreakdown selftest", on every Paper version: every player setting works, a bad value falls
 * back, reset works, the limits hold, every menu page builds, the colors reach chat/hover/book, every particle and
 * sound exists on this version, and the action bar text is right.
 */
final class SettingsSelfTest {
    private SettingsSelfTest() {}

    static String run(DeathBreakdownPlugin plugin) throws Exception {
        StringBuilder report = new StringBuilder();
        File dir = new File(plugin.getDataFolder(), "selftest-settings");
        try {
            // 1. Every setting in the shared list (same checks as the mod).
            List<String> fail = SettingsCheck.run(dir);
            check(fail.isEmpty(), "settings check: " + fail);

            // 2. Each Paper setting through a player's own file: works, bad value refused, saved, reset.
            PlayerSettings s = new PlayerSettings(new File(dir, "players"));
            s.configure(new RecapConfig(), wide());
            UUID id = UUID.randomUUID();
            int n = 0;
            for (Option o : PlayerSettings.OPTIONS) {
                String def = o.get(s.of(id)), other = o.otherValue();
                String p = s.set(id, o.key, other);
                check(p == null, o.key + ": good value " + other + " refused: " + p);
                check(!o.get(s.of(id)).equals(def), o.key + ": didn't change from " + def);
                if (o.kind == Option.Kind.COLOR) check(s.of(id).palette().get(o.slot) == Palette.parseHex(other), o.key + ": color not used");
                String now = o.get(s.of(id));
                String bad = s.set(id, o.key, o.badValue());
                check(bad != null, o.key + ": bad value " + o.badValue() + " accepted");
                check(o.get(s.of(id)).equals(now), o.key + ": bad value changed it");
                // saved: a fresh store reads the same value back
                PlayerSettings again = new PlayerSettings(new File(dir, "players"));
                again.configure(new RecapConfig(), wide());
                check(o.get(again.of(id)).equals(o.get(s.of(id))), o.key + ": not saved");
                n++;
            }
            s.reset(id);
            for (Option o : PlayerSettings.OPTIONS) check(o.get(s.of(id)).equals(o.getDefault()), o.key + ": reset didn't restore " + o.getDefault());
            check(!s.file(id).exists(), "reset removes the player's file");
            check(s.set(id, "noSuchSetting", "1") != null, "unknown setting refused");
            report.append(n).append(" player settings ok (change, bad value, saved, reset); ");

            // 3. The owner's limits win; a disabled menu means everyone gets the defaults.
            s.set(id, "markerStyle", "beam");
            s.set(id, "markerMinutes", "100");
            s.set(id, "updateTicks", "1");
            s.set(id, "markerSize", "4");
            s.set(id, "hudEnabled", "true");
            s.set(id, "soundOnOpen", "true");
            PlayerSettings.Limits l = new PlayerSettings.Limits();
            l.allowBeam = false; l.maxMarkerMinutes = 10; l.minUpdateTicks = 5; l.maxParticleSize = 2; l.allowActionBar = false; l.allowSounds = false;
            s.configure(new RecapConfig(), l);
            RecapConfig c = s.of(id);
            check(c.markerStyle.equals("particles") && c.markerMinutes == 10 && c.updateTicks == 5 && c.markerSize == 2
                    && !c.hudEnabled && !c.soundOnOpen, "limits: " + c.markerStyle + " " + c.markerMinutes + " " + c.updateTicks + " " + c.markerSize);
            l.allowMarker = false;
            s.configure(new RecapConfig(), l);
            check(s.of(id).markerStyle.equals("off"), "marker turned off by the server");
            l.enabled = false;
            s.configure(new RecapConfig(), l);
            check(s.of(id).markerMinutes == new RecapConfig().markerMinutes, "player settings off: defaults");
            check(SettingsMenu.build(s, id, PlayerSettings.GENERAL).size() == 2, "menu says settings are off");
            s.configure(new RecapConfig(), wide());
            s.reset(id);
            report.append("limits ok; ");

            // 4. config.yml player-defaults: good values used, bad ones warn and keep the built-in default.
            YamlConfiguration y = YamlConfiguration.loadConfiguration(new StringReader(
                    "player-defaults:\n  marker-style: banana\n  marker-size: 9\n  hud-enabled: true\n  sound-kind: bell\n"
                    + "  color-preset: colorblind\n  colors:\n    final-blow: \"#FF8800\"\n    damage: \"#zz\"\n"));
            RecapConfig d = new RecapConfig();
            List<String> problems = new ArrayList<String>();
            PlayerSettings.readDefaults(y.getConfigurationSection("player-defaults"), d, problems);
            check(d.markerStyle.equals("off") && d.markerSize == 4 && d.hudEnabled && d.soundKind.equals("bell")
                    && d.colorPreset.equals("colorblind") && d.palette().get(Palette.Slot.FINAL_BLOW) == 0xFF8800
                    && d.colorOverride(Palette.Slot.DAMAGE).isEmpty(), "player-defaults read");
            check(problems.size() == 3, "3 problems reported: " + problems);
            YamlConfiguration off = YamlConfiguration.loadConfiguration(new StringReader("player-defaults:\n  marker-style: off\n"));
            problems.clear();
            RecapConfig d2 = new RecapConfig();
            d2.markerStyle = "beam";
            PlayerSettings.readDefaults(off.getConfigurationSection("player-defaults"), d2, problems);
            check(d2.markerStyle.equals("off") && problems.isEmpty(), "bare off in YAML");
            report.append("config defaults ok; ");

            // 5. Every menu page builds and shows every setting.
            for (String page : PlayerSettings.PAGES) {
                StringBuilder all = new StringBuilder();
                for (BaseComponent[] line : SettingsMenu.build(s, id, page)) all.append(TextComponent.toPlainText(line)).append('\n');
                if (page.equals(PlayerSettings.COLORS)) {
                    for (Palette.Slot slot : PlayerSettings.SLOTS) check(all.indexOf(slot.label + ":") >= 0, "colors page shows " + slot.label);
                    for (String pr : Palette.PRESETS) check(all.indexOf(pr.replace('_', ' ')) >= 0, "colors page shows preset " + pr);
                } else {
                    for (Option o : PlayerSettings.options(page)) check(all.indexOf(PlayerSettings.label(o) + ":") >= 0, page + " shows " + o.key);
                }
                check(all.indexOf("[Reset to defaults]") >= 0 && all.indexOf("[Preview]") >= 0, page + " has reset + preview");
            }
            check(PlayerSettings.page(Option.get("hudEnabled")).equals(PlayerSettings.ACTION_BAR), "HUD is the action bar page");
            check(PlayerSettings.ACTION_BAR.equals(SettingsMenu.page("action-bar")) && PlayerSettings.MARKER.equals(SettingsMenu.page("marker")), "page names");
            report.append(PlayerSettings.PAGES.length).append(" menu pages ok; ");

            // 6. Colors reach chat, hover and book; the default look is exactly 1.1.0.
            Recap r = SettingsMenu.sample();
            RecapConfig def = new RecapConfig();
            check(PaperColors.col(def, Palette.Slot.TITLE, "&6").equals("&6"), "default title stays &6");
            String chatDefault = TextComponent.toLegacyText(RecapChat.build(r, def));
            check(chatDefault.contains("§6[Death Breakdown]"), "default chat look: " + chatDefault);
            RecapConfig mine = new RecapConfig();
            Option.get("colorTitle").set(mine, "#12AB34");
            Option.get("colorLink").set(mine, "#12AB34");
            Option.get("colorDamage").set(mine, "#12AB34");
            boolean hex = PaperColors.hexSupported();
            String want = hex ? "§x§1§2§a§b§3§4" : "§" + Palette.nearestLegacy(0x12AB34);
            String chat = TextComponent.toLegacyText(RecapChat.build(r, mine));
            check(chat.contains(want), "custom title/link color in chat: " + chat.replace('§', '&'));
            check(RecapChat.hoverText(r, mine).contains(want), "custom color in the hover");
            check(RecapBook.pages(r, mine).get(0).contains(want), "typed color in the book");
            RecapConfig blind = new RecapConfig();
            blind.colorPreset = "colorblind";
            check(!RecapBook.pages(r, blind).get(0).contains("§x"), "presets don't recolor the book");
            check(!TextComponent.toLegacyText(RecapChat.build(r, blind)).equals(chatDefault), "colorblind preset changes chat");
            report.append(hex ? "hex colors ok; " : "16-color chat (closest color) ok; ");

            // 7. The action bar line.
            DeathSpot spot = new DeathSpot(0, 64, 0, "world", System.currentTimeMillis() - 30_000, "Zombie (Iron Sword)");
            RecapConfig hud = new RecapConfig();
            hud.hudEnabled = true;
            String bar = PaperMarker.actionBarText(spot.hudLines(hud, 12, DeathSpot.arrow(0), System.currentTimeMillis()), hud);
            check(bar.contains("Zombie (Iron Sword)") && bar.contains("12 blocks") && bar.contains("ago"), "action bar: " + bar);
            report.append("action bar ok; ");

            // 8. Every particle type exists here and can be sent (to nobody), dust with a size on 1.13+; every sound exists.
            World w = Bukkit.getWorlds().get(0);
            Method far = PaperMarker.farMethod();
            for (String name : Option.PARTICLES) {
                Particle t = PaperMarker.type(name);
                check(t != null, "particle " + name + " exists on this version");
                Object data = null;
                if (name.equals("dust")) {
                    if (!LogicVersion.current().isAtLeast(1, 13, 0)) continue; // 1.12 dust goes through LogicLib (its own selftest)
                    data = new Particle.DustOptions(org.bukkit.Color.fromRGB(0x12AB34), 2.5F);
                }
                if (far != null) far.invoke(w, t, Collections.emptyList(), null, 0.0, 64.0, 0.0, 1, 0.0, 0.0, 0.0, 0.0, data, true);
                else if (data == null) w.spawnParticle(t, 0, 64, 0, 0);
                else w.spawnParticle(t, 0, 64, 0, 0, data);
            }
            report.append(Option.PARTICLES.length).append(" particles ok (").append(far != null ? "far" : "near only").append("); ");
            for (String kind : Option.SOUNDS) check(soundExists(PaperMarker.soundKey(kind)), "sound " + kind + " = " + PaperMarker.soundKey(kind));
            report.append(Option.SOUNDS.length).append(" sounds ok; ");
            return report.toString();
        } finally {
            delete(dir);
        }
    }

    private static PlayerSettings.Limits wide() {
        PlayerSettings.Limits l = new PlayerSettings.Limits();
        l.maxMarkerMinutes = 120; l.maxMarkerRange = 256; l.minUpdateTicks = 1; l.maxParticleSize = 4;
        return l;
    }

    /** Through the sound registry (1.14+) or the old Sound enum. */
    static boolean soundExists(String key) {
        String path = key.substring(key.indexOf(':') + 1);
        try {
            Class<?> reg = Class.forName("org.bukkit.Registry");
            Object sounds = reg.getField("SOUNDS").get(null);
            Object nk = org.bukkit.NamespacedKey.class.getMethod("minecraft", String.class).invoke(null, path);
            Method get = sounds.getClass().getMethod("get", org.bukkit.NamespacedKey.class);
            get.setAccessible(true);
            return get.invoke(sounds, nk) != null;
        } catch (Throwable ignored) {
        }
        try {
            Method valueOf = org.bukkit.Sound.class.getMethod("valueOf", String.class);
            return valueOf.invoke(null, path.toUpperCase(java.util.Locale.ROOT).replace('.', '_')) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void delete(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) delete(x);
        f.delete();
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("check failed: " + what);
    }
}
