package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.Effect;
import com.cosmiclogic.deathbreakdown.core.Effects;
import com.cosmiclogic.deathbreakdown.core.Fight;
import com.cosmiclogic.deathbreakdown.core.HealthLine;
import com.cosmiclogic.deathbreakdown.core.Hit;
import com.cosmiclogic.deathbreakdown.core.DeathFilter;
import com.cosmiclogic.deathbreakdown.core.DeathList;
import com.cosmiclogic.deathbreakdown.core.Palette;
import com.cosmiclogic.deathbreakdown.core.Recap;
import com.cosmiclogic.deathbreakdown.core.RecapConfig;
import com.cosmiclogic.deathbreakdown.core.RecapText;
import com.cosmiclogic.deathbreakdown.core.Shares;
import com.cosmiclogic.logiclib.paper.LogicText;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;

import java.util.List;


/** The chat version: one summary line, [details] on hover, [Open recap] opens the book. */
final class RecapChat {
    private RecapChat() {}

    /** Shortcut: the player's color for a slot as an &-code ({@code def} = the 1.1.0 code, used when it's the default). */
    private static String k(RecapConfig v, Palette.Slot s, String def) { return PaperColors.col(v, s, def); }

    static String prefix(RecapConfig v) { return k(v, Palette.Slot.TITLE, "&6") + "[Death Breakdown]&r"; }

    static void send(Player p, Recap r, RecapConfig v) {
        try {
            p.spigot().sendMessage(build(r, v));
        } catch (Throwable t) {
            // No BungeeCord chat API on this server: plain text instead.
            LogicText.send(p, prefix(v), k(v, Palette.Slot.SUMMARY, "") + RecapText.summary(r, v.hearts) + " " + k(v, Palette.Slot.INFO, "&7") + "(/db for details)");
        }
    }

    /** Every hit as plain chat lines; used when books can't be opened (1.12.2, 1.13). */
    static void sendFull(Player p, Recap r, RecapConfig v) {
        LogicText.send(p, prefix(v), k(v, Palette.Slot.INFO, "&7") + r.deathMessage);
        for (Hit h : r.hits) LogicText.send(p, " " + line(h, r, v));
        String count = v.showDeathCount ? RecapText.countLine(r) : "";
        if (!count.isEmpty()) LogicText.send(p, " " + k(v, Palette.Slot.INFO, "&7") + count);
        String gear = v.showGear ? RecapText.gearLine(r) : "";
        if (!gear.isEmpty()) LogicText.send(p, " " + k(v, Palette.Slot.INFO, "&7") + gear);
        String drops = v.showDrops ? safe(RecapText.dropsLine(r, RecapText.HOVER_DROPS)) : "";
        if (!drops.isEmpty()) LogicText.send(p, " " + k(v, Palette.Slot.INFO, "&7") + drops);
        String health = v.showHealth ? safe(HealthLine.sentence(r, v.hearts)) : "";
        if (!health.isEmpty()) LogicText.send(p, " " + k(v, Palette.Slot.INFO, "&7") + health);
        String effects = v.showEffects ? safe(Effects.line(r)) : "";
        if (!effects.isEmpty()) LogicText.send(p, " " + k(v, Palette.Slot.INFO, "&7") + effects);
        LogicText.send(p, " " + k(v, Palette.Slot.SUMMARY, "&f") + RecapText.summary(r, v.hearts));
    }

    /** An "&" in an item's name must not turn into a color code. */
    static String safe(String s) { return s.replaceAll("&(?=[0-9a-fk-orxA-FK-ORX#])", "\uFF06"); }

    /** "/db items": everything the player dropped, and about how long it stays there. */
    static void sendItems(Player p, Recap r, RecapConfig v, String left) {
        String line = safe(RecapText.dropsLine(r, Integer.MAX_VALUE));
        LogicText.send(p, prefix(v), line.isEmpty() ? "&7You didn't drop anything that time." : k(v, Palette.Slot.SUMMARY, "&f") + line);
        if (!left.isEmpty()) LogicText.send(p, " " + k(v, Palette.Slot.TIP, "&e") + "On the ground: " + left + ".");
    }

    /** "/db health": the health graph in chat, one row a second (1.8.0). */
    static void sendHealth(Player p, Recap r, RecapConfig v) {
        List<HealthLine.Row> rows = HealthLine.rows(r, v.hearts);
        if (rows.isEmpty()) {
            LogicText.send(p, prefix(v), "&7That death is from before Death Breakdown 1.8.0, so its health wasn't saved.");
            return;
        }
        LogicText.send(p, prefix(v), k(v, Palette.Slot.SUMMARY, "&f") + "Your health before you died:");
        for (HealthLine.Row row : rows) LogicText.send(p, healthRow(row, v));
        LogicText.send(p, " " + k(v, Palette.Slot.INFO, "&7") + safe(HealthLine.sentence(r, v.hearts)));
    }

    // ---- 1.10.0: while still alive ----

    static String fightLine(Fight.Line l, RecapConfig v) {
        return (l.kind == Fight.Kind.TITLE || l.kind == Fight.Kind.GOOD ? "" : " ") + k(v, l.kind.slot, l.kind.code) + safe(l.text);
    }

    /** "/db now" */
    static void sendFight(Player p, Fight f, RecapConfig v) {
        List<Fight.Line> lines = f.lines(v.hearts, v.showTip);
        LogicText.send(p, prefix(v), fightLine(lines.get(0), v));
        for (Fight.Line l : lines.subList(1, lines.size())) LogicText.send(p, fightLine(l, v));
    }

    /** "/db close" */
    static void sendLastCloseCall(Player p, Fight f, com.cosmiclogic.deathbreakdown.core.DeathStats.Counts c, RecapConfig v) {
        if (f == null) {
            String all = c.closeLine(v.hearts);
            LogicText.send(p, prefix(v), "&7No close call since you joined." + (all.isEmpty() ? "" : " " + safe(all)));
            return;
        }
        LogicText.send(p, prefix(v), k(v, Palette.Slot.SUMMARY, "&f") + safe(f.closeCallAgo(System.currentTimeMillis(), v.hearts)));
        for (Fight.Line l : f.closeLines(v.hearts, v.showTip)) LogicText.send(p, fightLine(l, v));
    }

    /** One line after getting out with almost no health left, with everything on hover. */
    static void sendCloseCall(Player p, Fight f, RecapConfig v) {
        try {
            p.spigot().sendMessage(closeCall(f, v));
        } catch (Throwable t) {
            // No BungeeCord chat API on this server: plain text instead.
            LogicText.send(p, prefix(v), k(v, Palette.Slot.SUMMARY, "&f") + safe(f.closeCall(v.hearts)) + " " + k(v, Palette.Slot.INFO, "&7") + "(/db close)");
        }
    }

    static BaseComponent[] closeCall(Fight f, RecapConfig v) {
        ComponentBuilder cb = new ComponentBuilder("");
        cb.append(TextComponent.fromLegacyText(LogicText.color(prefix(v) + " " + k(v, Palette.Slot.SUMMARY, "&f") + safe(f.closeCall(v.hearts)))));
        TextComponent what = new TextComponent(TextComponent.fromLegacyText(LogicText.color(" " + k(v, Palette.Slot.LINK, "&b") + "[What happened]")));
        what.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(LogicText.color(k(v, Palette.Slot.INFO, "&7") + safe(f.details(v.hearts, v.showTip))))));
        what.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/deathbreakdown close"));
        return cb.append(what).create();
    }

    // ---- 1.11.0: deaths players showed to each other ----

    /** "Steve shared a death: ... [Open]", with the details on hover, in the reader's own colors and hearts setting. */
    static void sendShare(Player p, Shares.Share s, RecapConfig v) {
        try {
            p.spigot().sendMessage(share(s, v));
        } catch (Throwable t) {
            // No BungeeCord chat API on this server: plain text instead.
            LogicText.send(p, prefix(v), k(v, Palette.Slot.SUMMARY, "&f") + safe(s.line(v.hearts)) + " " + k(v, Palette.Slot.INFO, "&7") + "(/db shared " + s.id + ")");
        }
    }

    static BaseComponent[] share(Shares.Share s, RecapConfig v) {
        ComponentBuilder cb = new ComponentBuilder("");
        cb.append(TextComponent.fromLegacyText(LogicText.color(prefix(v) + " " + k(v, Palette.Slot.SUMMARY, "&f") + safe(s.line(v.hearts)))));
        TextComponent open = new TextComponent(TextComponent.fromLegacyText(LogicText.color(" " + k(v, Palette.Slot.LINK, "&b") + "[Open]")));
        open.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(hoverText(s.recap, v))));
        open.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, s.command()));
        return cb.append(open).create();
    }

    /** "/db shared" */
    static void sendShares(Player p, List<Shares.Share> all, RecapConfig v) {
        LogicText.send(p, prefix(v), all.isEmpty() ? "&7" + Shares.NONE : k(v, Palette.Slot.SUMMARY, "&f") + "Shared deaths " + k(v, Palette.Slot.INFO, "&7") + "(click to open):");
        for (Shares.Share s : all) {
            String line = k(v, Palette.Slot.INFO, "&7") + s.id + ". " + k(v, Palette.Slot.SUMMARY, "&f") + safe(s.listLine(System.currentTimeMillis(), v.hearts));
            try {
                TextComponent c = new TextComponent(TextComponent.fromLegacyText(LogicText.color(line)));
                c.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, s.command()));
                c.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(LogicText.color("&7Open this recap"))));
                p.spigot().sendMessage(c);
            } catch (Throwable t) {
                LogicText.send(p, line + " &8(/db shared " + s.id + ")");
            }
        }
    }

    /** "/db effects": one line each, with what it does (1.9.0). */
    static void sendEffects(Player p, Recap r, RecapConfig v) {
        if (r.effects.isEmpty()) {
            LogicText.send(p, prefix(v), "&7You had no potion effects that time.");
            return;
        }
        LogicText.send(p, prefix(v), k(v, Palette.Slot.SUMMARY, "&f") + "Your potion effects when you died:");
        for (Effect e : r.effects) LogicText.send(p, effectLine(e, v));
    }

    static String effectLine(Effect e, RecapConfig v) {
        String color = e.endedMs > 0 ? k(v, Palette.Slot.MUTED, "&8") : e.kind() > 0 ? k(v, Palette.Slot.HEALTH, "&a")
                : e.kind() < 0 ? k(v, Palette.Slot.DAMAGE, "&c") : k(v, Palette.Slot.SUMMARY, "&f");
        return " " + color + safe(e.text()) + (e.help().isEmpty() ? "" : "  " + k(v, Palette.Slot.INFO, "&7") + e.help());
    }

    /** One bar of "/db stats kinds" (1.13.0). */
    static String chartLine(com.cosmiclogic.deathbreakdown.core.DeathNumbers.Bar b, RecapConfig v) {
        return k(v, Palette.Slot.DAMAGE, "&c") + b.blocks() + (b.count == 0 ? k(v, Palette.Slot.MUTED, "&8") : k(v, Palette.Slot.SUMMARY, "&f")) + safe(b.text());
    }

    static String healthRow(HealthLine.Row row, RecapConfig v) {
        return " " + k(v, Palette.Slot.DAMAGE, "&c") + row.bar() + "&8" + row.empty() + " " + k(v, Palette.Slot.TIME, "&7") + row.time + "  "
                + k(v, Palette.Slot.SUMMARY, "&f") + row.amount(v.hearts) + (row.events.isEmpty() ? "" : "  " + k(v, Palette.Slot.TIP, "&e") + safe(row.events));
    }

    static String line(Hit h, Recap r, RecapConfig v) {
        StringBuilder b = new StringBuilder();
        b.append(k(v, Palette.Slot.TIME, "&8")).append(RecapText.time(h, r)).append(' ');
        b.append(h.finalBlow ? k(v, Palette.Slot.FINAL_BLOW, "&6") + "&l" : k(v, Palette.Slot.SOURCE, "&f")).append(RecapText.source(h))
                .append("&r ").append(k(v, Palette.Slot.DAMAGE, "&c")).append(RecapText.amount(h.raw, v.hearts));
        if (v.showArmor && h.armor > 0.005F) b.append(' ').append(k(v, Palette.Slot.ARMOR, "&7")).append("armor -").append(RecapText.amount(h.armor, v.hearts));
        if (v.showEnchants && h.enchants > 0.005F) b.append(' ').append(k(v, Palette.Slot.ENCHANTS, "&d")).append("ench -").append(RecapText.amount(h.enchants, v.hearts));
        float o = h.effects + h.absorbed + h.blocked;
        if (v.showOther && o > 0.005F) b.append(' ').append(k(v, Palette.Slot.OTHER, "&9")).append("other -").append(RecapText.amount(o, v.hearts));
        return b.toString();
    }

    /** How many hits the hover shows; the rest are in the book. Keeps the tooltip on screen. */
    static final int HOVER_HITS = 6;

    static String hoverText(Recap r, RecapConfig v) {
        StringBuilder b = new StringBuilder(k(v, Palette.Slot.TITLE, "&6") + "&lDeath Breakdown\n" + k(v, Palette.Slot.INFO, "&7")).append(r.deathMessage);
        String tip = v.showTip ? RecapText.tip(r, v.hearts) : "";
        if (!tip.isEmpty()) b.append("\n").append(k(v, Palette.Slot.TIP, "&e")).append(tip);
        String count = v.showDeathCount ? RecapText.countLine(r) : "";
        if (!count.isEmpty()) b.append("\n").append(k(v, Palette.Slot.INFO, "&7")).append(count);
        String gear = v.showGear ? RecapText.gearLine(r) : "";
        if (!gear.isEmpty()) b.append("\n").append(k(v, Palette.Slot.INFO, "&7")).append(gear);
        String drops = v.showDrops ? safe(RecapText.dropsLine(r, RecapText.HOVER_DROPS)) : "";
        if (!drops.isEmpty()) b.append("\n").append(k(v, Palette.Slot.INFO, "&7")).append(drops);
        String health = v.showHealth ? safe(HealthLine.sentence(r, v.hearts)) : "";
        if (!health.isEmpty()) b.append("\n").append(k(v, Palette.Slot.INFO, "&7")).append(health);
        String effects = v.showEffects ? safe(Effects.line(r)) : "";
        if (!effects.isEmpty()) b.append("\n").append(k(v, Palette.Slot.INFO, "&7")).append(effects);
        boolean header = true;
        for (String s : RecapText.hoverLines(r, v.hearts, HOVER_HITS)) {
            if (s.isEmpty()) { header = true; continue; }
            if (s.startsWith("(")) { b.append("\n\n").append(k(v, Palette.Slot.MUTED, "&8")).append(s); header = true; continue; }
            if (header) { b.append("\n\n").append(s.startsWith("FINAL BLOW") ? k(v, Palette.Slot.FINAL_BLOW, "&6") : k(v, Palette.Slot.SOURCE, "&f")).append(s); header = false; continue; }
            if (!v.showArmor && s.startsWith("Armor")) continue;
            if (!v.showEnchants && s.startsWith("Enchants")) continue;
            if (!v.showOther && (s.startsWith("Resistance") || s.startsWith("Absorption") || s.startsWith("Shield"))) continue;
            b.append("\n ").append(k(v, Palette.Slot.INFO, "&7")).append(s);
        }
        return LogicText.color(b.toString());
    }

    /** Copy-to-clipboard clicks exist from Minecraft 1.15; returns null on older servers. */
    static TextComponent copyLink(String label, String hover, String text) {
        try {
            ClickEvent.Action copy = ClickEvent.Action.valueOf("COPY_TO_CLIPBOARD");
            TextComponent c = new TextComponent(TextComponent.fromLegacyText(LogicText.color(label)));
            c.setClickEvent(new ClickEvent(copy, text));
            c.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(LogicText.color(hover))));
            return c;
        } catch (Throwable t) {
            return null;
        }
    }

    static void sendCopy(Player p, Recap r, RecapConfig v) {
        TextComponent c = copyLink(k(v, Palette.Slot.LINK, "&b") + "[Click here to copy your last recap]", "&7Copies it as text, for Discord or a bug report",
                RecapText.plainText(r, v.hearts));
        if (c == null) {
            LogicText.send(p, prefix(v), "&7Copying needs Minecraft 1.15 or newer. Here it is as text:");
            for (String line : RecapText.plainText(r, v.hearts).split("\n")) p.sendMessage(line);
            return;
        }
        p.spigot().sendMessage(c);
    }

    /** "/db history": one clickable line per saved death, newest first; only the ones by {@code cause} unless it's "". */
    static void sendHistory(Player p, List<Recap> history, RecapConfig v, String cause) {
        List<Integer> shown = DeathFilter.newestFirst(history, cause);
        // "&" in the typed cause would turn into a color code
        String title = DeathFilter.title(shown.size(), history.size(), cause.replace("&", "").replace("\u00a7", ""));
        LogicText.send(p, prefix(v), k(v, Palette.Slot.SUMMARY, "&f") + title + (shown.isEmpty() ? "." : " " + k(v, Palette.Slot.INFO, "&7") + "(click to open):"));
        lines(p, history, v, shown, "");
    }

    /** "/db find diamond" and "/db pins" (1.12.0). */
    static void sendFound(Player p, List<Recap> history, RecapConfig v, String words, boolean pinned) {
        List<Integer> shown = DeathList.rows(history, words, pinned, DeathList.Sort.NEWEST);
        String title = shown.isEmpty() ? pinned ? DeathList.NO_PINS : DeathList.findTitle(0, history, words.replace("&", "").replace("\u00a7", ""))
                : pinned ? "Your pinned deaths (click to open):" : DeathList.findTitle(shown.size(), history, "");
        LogicText.send(p, prefix(v), k(v, shown.isEmpty() ? Palette.Slot.INFO : Palette.Slot.SUMMARY, shown.isEmpty() ? "&7" : "&f") + title);
        lines(p, history, v, shown, words);
    }

    /** One line in the lists, with [pin] or [unpin] at the end. */
    static BaseComponent[] historyLine(Recap r, int number, String query, RecapConfig v) {
        String line = DeathList.chatLine(r, number, query, System.currentTimeMillis(), v.hearts);
        TextComponent open = new TextComponent(TextComponent.fromLegacyText(LogicText.color(k(v, Palette.Slot.SUMMARY, "&f") + safe(line))));
        open.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/deathbreakdown show " + number));
        open.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(LogicText.color("&7Open this recap"))));
        TextComponent pin = new TextComponent(TextComponent.fromLegacyText(LogicText.color(" " + k(v, Palette.Slot.MUTED, "&8") + (r.pinned ? "[unpin]" : "[pin]"))));
        pin.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/deathbreakdown " + (r.pinned ? "unpin" : "pin") + " @" + r.timeMs));
        pin.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(LogicText.color(
                r.pinned ? "&7Newer deaths may push it out again" : "&7Keep it when newer deaths push the others out"))));
        return new BaseComponent[]{open, pin};
    }

    private static void lines(Player p, List<Recap> history, RecapConfig v, List<Integer> shown, String query) {
        for (int i : shown.subList(0, Math.min(DeathList.MAX_LINES, shown.size()))) {
            Recap r = history.get(history.size() - 1 - i);
            try {
                p.spigot().sendMessage(historyLine(r, i + 1, query, v));
            } catch (Throwable t) {
                LogicText.send(p, k(v, Palette.Slot.SUMMARY, "&f") + safe(DeathList.chatLine(r, i + 1, query, System.currentTimeMillis(), v.hearts)) + " &8(/db show " + (i + 1) + ")");
            }
        }
        if (!DeathList.more(shown.size()).isEmpty()) LogicText.send(p, " &7" + DeathList.more(shown.size()));
    }

    static BaseComponent[] build(Recap r, RecapConfig v) {
        ComponentBuilder cb = new ComponentBuilder("");
        cb.append(TextComponent.fromLegacyText(LogicText.color(prefix(v) + " " + k(v, Palette.Slot.SUMMARY, "&f") + (r.foreign ? RecapText.whose(r) + ": " : "") + RecapText.summary(r, v.hearts))));
        TextComponent details = new TextComponent(TextComponent.fromLegacyText(LogicText.color(" " + k(v, Palette.Slot.LINK, "&b") + "[details]")));
        details.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(hoverText(r, v))));
        TextComponent open = new TextComponent(TextComponent.fromLegacyText(LogicText.color(" " + k(v, Palette.Slot.LINK, "&a") + "[Open recap]")));
        open.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/deathbreakdown book"));
        open.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(LogicText.color("&7Open the full recap as a book"))));
        cb.append(details);
        if (!r.foreign) cb.append(open); // "/db book" is the reader's own death
        TextComponent copy = copyLink(" " + k(v, Palette.Slot.MUTED, "&7") + "[copy]", "&7Copy this recap as text (for Discord or a bug report)", RecapText.plainText(r, v.hearts));
        if (copy != null) cb.append(copy);
        return cb.create();
    }
}
