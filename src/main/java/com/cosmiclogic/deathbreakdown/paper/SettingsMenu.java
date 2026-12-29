package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.Gear;
import com.cosmiclogic.deathbreakdown.core.Hit;
import com.cosmiclogic.deathbreakdown.core.Option;
import com.cosmiclogic.deathbreakdown.core.Palette;
import com.cosmiclogic.deathbreakdown.core.Recap;
import com.cosmiclogic.deathbreakdown.core.RecapConfig;
import com.cosmiclogic.logiclib.paper.LogicText;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "/db settings": a clickable settings menu in chat. Each line is one setting with [<] [>] to change it (hover for what
 * it does); colors have [change] (type a hex code like #FF8800) and [reset]; every page has [Preview] and
 * [Reset to defaults]. Everything also works typed: /db settings set <setting> <value>.
 */
final class SettingsMenu {
    private SettingsMenu() {}

    static final String CMD = "/deathbreakdown settings";

    /** The page name from what was typed ("marker", "action-bar", "colours"...), or null. */
    static String page(String typed) {
        String t = typed.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "").replace(" ", "");
        if (t.startsWith("gen")) return PlayerSettings.GENERAL;
        if (t.startsWith("col")) return PlayerSettings.COLORS;
        if (t.startsWith("mark") || t.startsWith("death") || t.startsWith("part")) return PlayerSettings.MARKER;
        if (t.startsWith("action") || t.startsWith("hud") || t.startsWith("bar")) return PlayerSettings.ACTION_BAR;
        if (t.startsWith("sound")) return PlayerSettings.SOUND;
        return null;
    }

    static String pageArg(String page) { return page.toLowerCase(Locale.ROOT).replace(' ', '-'); }

    /** All the lines of one page, as chat components (the selftest builds every page this way). */
    static List<BaseComponent[]> build(PlayerSettings settings, java.util.UUID id, String page) {
        RecapConfig c = settings.of(id);
        String link = PaperColors.col(c, Palette.Slot.LINK, "&b"), info = PaperColors.col(c, Palette.Slot.INFO, "&7"),
                title = PaperColors.col(c, Palette.Slot.TITLE, "&6");
        List<BaseComponent[]> out = new ArrayList<BaseComponent[]>();

        ComponentBuilder tabs = new ComponentBuilder("");
        tabs.append(text(title + "[Death Breakdown] " + PaperColors.col(c, Palette.Slot.SUMMARY, "&f") + "Settings: ", null, null));
        for (String p : PlayerSettings.PAGES) {
            boolean here = p.equals(page);
            tabs.append(text((here ? title + "&l" : link) + p + "&r ", "&7Open the " + p + " page", CMD + " " + pageArg(p)));
        }
        out.add(tabs.create());

        if (!settings.limits.enabled) {
            out.add(new BaseComponent[]{text(info + "The server owner uses the same settings for everyone, so they can't be changed here.", null, null)});
            return out;
        }
        if (page.equals(PlayerSettings.COLORS)) colorsPage(settings, id, c, out, link, info);
        else for (Option o : PlayerSettings.options(page)) out.add(row(settings, c, o, link, info));

        ComponentBuilder end = new ComponentBuilder("");
        end.append(text(link + "[Preview] ", "&7Shows a sample death in chat with these settings"
                + (page.equals(PlayerSettings.SOUND) ? " and plays the sound" : "")
                + (page.equals(PlayerSettings.ACTION_BAR) ? " and the action bar" : "")
                + (page.equals(PlayerSettings.MARKER) ? " and the marker next to you" : ""), CMD + " preview " + pageArg(page)));
        end.append(text("&c[Reset to defaults]", "&7Back to the server's defaults (all pages)", CMD + " reset"));
        out.add(end.create());
        return out;
    }

    private static BaseComponent[] row(PlayerSettings settings, RecapConfig c, Option o, String link, String info) {
        ComponentBuilder b = new ComponentBuilder("");
        String label = PlayerSettings.label(o), shown = value(o, c);
        String note = settings.limitNote(o);
        b.append(text(" " + info + label + ": " + PaperColors.col(c, Palette.Slot.SUMMARY, "&f") + shown + " ",
                "&7" + PlayerSettings.help(o) + (note == null ? "" : "\n&8(" + note + ")"), null));
        if (o.kind == Option.Kind.BOOL) {
            b.append(text(link + "[" + (Boolean.parseBoolean(o.get(c)) ? "turn off" : "turn on") + "]", "&7Click to change",
                    CMD + " set " + o.key + " " + o.next(c, false)));
        } else {
            b.append(text(link + "[<] ", "&7" + o.next(c, true), CMD + " set " + o.key + " " + o.next(c, true)));
            b.append(text(link + "[>]", "&7" + o.next(c, false), CMD + " set " + o.key + " " + o.next(c, false)));
            if (o.kind == Option.Kind.INT || o.kind == Option.Kind.DECIMAL)
                b.append(suggest(" " + link + "[type]", "&7Type a number (" + Option.fmt(o.min) + "-" + Option.fmt(o.max) + ")", CMD + " set " + o.key + " "));
        }
        return b.create();
    }

    /** What the menu shows for a value ("on", "10 min", "particles"...). */
    static String value(Option o, RecapConfig c) {
        String d = o.display(c);
        int i = d.indexOf(": ");
        String v = i >= 0 ? d.substring(i + 2) : d;
        if (o.kind == Option.Kind.BOOL && !o.key.equals("hearts")) v = v.equals("ON") ? "on" : "off";
        return v;
    }

    private static void colorsPage(PlayerSettings settings, java.util.UUID id, RecapConfig c, List<BaseComponent[]> out, String link, String info) {
        ComponentBuilder presets = new ComponentBuilder("");
        presets.append(text(" " + info + "Preset: ", "&7" + Option.get("colorPreset").help, null));
        for (String p : Palette.PRESETS) {
            boolean here = p.equals(c.colorPreset);
            presets.append(text((here ? PaperColors.col(c, Palette.Slot.TITLE, "&6") + "&l" : link) + p.replace('_', ' ') + "&r ",
                    here ? "&7In use" : "&7Use the " + p.replace('_', ' ') + " colors", CMD + " set colorPreset " + p));
        }
        out.add(presets.create());
        for (Palette.Slot s : PlayerSettings.SLOTS) {
            int rgb = c.palette().get(s);
            boolean own = !c.colorOverride(s).isEmpty();
            ComponentBuilder b = new ComponentBuilder("");
            b.append(text(" " + PaperColors.code(rgb, PaperColors.hexSupported()) + "██ " + info + s.label + ": "
                    + PaperColors.col(c, Palette.Slot.SUMMARY, "&f") + Palette.hex(rgb) + (own ? " &8(yours)" : "") + " ",
                    "&7" + where(s), null));
            b.append(suggest(link + "[change]", "&7Type a hex color like #FF8800", CMD + " set " + s.key() + " #"));
            if (own) b.append(text(" " + link + "[reset]", "&7Back to the preset's color", CMD + " set " + s.key() + " default"));
            out.add(b.create());
        }
        if (!PaperColors.hexSupported())
            out.add(new BaseComponent[]{text(info + "This server's Minecraft version has 16 chat colors, so chat uses the closest one.", null, null)});
        out.add(new BaseComponent[]{text(info + "The book keeps its own colors with a preset; colors you type in are used there too.", null, null)});
    }

    /** Where a color shows on Paper (the hover on each color line). */
    static String where(Palette.Slot s) {
        switch (s) {
            case TITLE: return "\"[Death Breakdown]\" and titles";
            case INFO: return "The death message and detail lines";
            case SUMMARY: return "The one-line summary";
            case TIP: return "The tip line";
            case MUTED: return "Small print and [copy]";
            case TIME: return "How long before death each hit was";
            case SOURCE: return "Who or what hit you";
            case FINAL_BLOW: return "The final blow";
            case DAMAGE: return "Damage";
            case ARMOR: return "What armor stopped";
            case ENCHANTS: return "What enchantments stopped";
            case OTHER: return "What Resistance, absorption and shields stopped";
            case HEALTH: return "Health left";
            case LINK: return "Clickable parts: [details], [Open recap], menu buttons";
            case MARKER: return "The death marker (dust particles)";
            case HUD_TEXT: return "The action bar text";
            case HUD_ACCENT: return "The start of the action bar";
            default: return s.label;
        }
    }

    static TextComponent text(String legacy, String hover, String command) {
        TextComponent t = new TextComponent(TextComponent.fromLegacyText(LogicText.color(legacy)));
        if (hover != null) t.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(LogicText.color(hover))));
        if (command != null) t.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        return t;
    }

    static TextComponent suggest(String legacy, String hover, String start) {
        TextComponent t = text(legacy, hover, null);
        t.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, start));
        return t;
    }

    static void show(Player p, PlayerSettings settings, String page) {
        for (BaseComponent[] line : build(settings, p.getUniqueId(), page)) p.spigot().sendMessage(line);
    }

    /** A made-up death for [Preview]. */
    static Recap sample() {
        long now = System.currentTimeMillis();
        List<Hit> hits = new ArrayList<Hit>();
        hits.add(new Hit(now - 4200, "Skeleton", "Bow", Hit.Kind.PROJECTILE, "arrow", 5, 1.8F, 0.6F, 0, 0, 0, 2.6F, 17.4F, false));
        hits.add(new Hit(now - 1500, "Lava", "", Hit.Kind.ENVIRONMENT, "lava", 4, 0, 0, 0, 0, 0, 4, 13.4F, false));
        hits.add(new Hit(now, "Zombie", "Iron Sword", Hit.Kind.MOB, "mob", 20, 6.5F, 1.5F, 0, 0, 0, 13.4F, 0, true));
        Recap r = new Recap("You", "You were slain by Zombie (preview)", now, 10_000, hits, java.util.Arrays.asList(
                new Gear(Gear.Slot.HEAD, "minecraft:iron_helmet", "Iron Helmet", 40, 165, java.util.Arrays.asList("Protection II")),
                new Gear(Gear.Slot.MAINHAND, "minecraft:iron_sword", "Iron Sword", 90, 250, null)));
        r.deathNumber = 12;
        r.sessionDeaths = 3;
        r.killerDeaths = 5;
        return r;
    }
}
