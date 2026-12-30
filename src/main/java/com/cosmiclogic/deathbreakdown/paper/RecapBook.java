package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.Drop;
import com.cosmiclogic.deathbreakdown.core.Gear;
import com.cosmiclogic.deathbreakdown.core.Hit;
import com.cosmiclogic.deathbreakdown.core.Palette;
import com.cosmiclogic.deathbreakdown.core.Recap;
import com.cosmiclogic.deathbreakdown.core.RecapConfig;
import com.cosmiclogic.deathbreakdown.core.RecapText;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** The book version: a summary page, the gear you had on, then one page per hit. Opened directly, nothing goes into the inventory. */
final class RecapBook {
    private RecapBook() {}

    private static final int MAX_PAGES = 50;

    /** A book color: the player's own typed-in color if they set one, otherwise the book's readable default. */
    private static String B(RecapConfig v, Palette.Slot slot, String def) { return PaperColors.book(v, slot, def); }

    /** Opens the book. Returns false where the server can't open books (Paper 1.12.2 / 1.13). */
    static boolean open(Player p, Recap r, RecapConfig v) {
        Method m = openBookMethod(p);
        if (m == null) return false;
        try {
            m.invoke(p, build(r, v));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static Method openBookMethod(Object player) {
        try {
            return player.getClass().getMethod("openBook", ItemStack.class);
        } catch (Throwable t) {
            return null;
        }
    }

    static ItemStack build(Recap r, RecapConfig v) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        meta.setTitle("Death Breakdown");
        meta.setAuthor("Death Breakdown");
        for (String page : pages(r, v)) meta.addPage(page);
        book.setItemMeta(meta);
        return book;
    }

    /** A written book page shows 14 lines of about 114 pixels. */
    static final int PAGE_LINES = 14, PAGE_WIDTH = 114;

    static List<String> pages(Recap r, RecapConfig v) {
        List<String> pages = new ArrayList<String>();
        String tip = v.showTip ? cut(RecapText.tip(r, v.hearts), 60) : "";
        // Roomy layout first; if the tip would fall off the page, drop the spacer lines; if it still doesn't fit,
        // the tip gets its own page right after the summary (it used to be cut off at the bottom).
        String first = summary(r, v, tip, true);
        if (!tip.isEmpty() && lines(first) > PAGE_LINES) first = summary(r, v, tip, false);
        if (!tip.isEmpty() && lines(first) > PAGE_LINES) {
            pages.add(summary(r, v, "", true));
            pages.add(B(v, Palette.Slot.TITLE, "§6") + "§lTip§r\n\n" + B(v, Palette.Slot.TIP, "§0") + tip);
        } else {
            pages.add(first);
        }

        if (v.showGear) pages.addAll(gearPages(r, v));
        if (v.showDrops) pages.addAll(dropPages(r, v));

        String health = v.showHealth ? cut(com.cosmiclogic.deathbreakdown.core.HealthLine.sentence(r, v.hearts), 170) : "";
        if (!health.isEmpty()) pages.add(B(v, Palette.Slot.TITLE, "§6") + "§l" + RecapText.who(r, "Your health") + "§r\n\n§0" + health + "\n\n" + B(v, Palette.Slot.MUTED, "§8") + (r.foreign ? "" : "/db health shows it as a graph."));

        String effects = v.showEffects ? cut(com.cosmiclogic.deathbreakdown.core.Effects.line(r), 190) : "";
        if (!effects.isEmpty()) pages.add(B(v, Palette.Slot.TITLE, "§6") + "§lPotion effects§r\n\n§0" + effects);

        // The death count goes under the newest page so far if there's room, otherwise on its own page.
        String count = v.showDeathCount ? cut(RecapText.countLine(r), 160) : "";
        if (!count.isEmpty()) {
            count = B(v, Palette.Slot.INFO, "§8") + count;
            int last = pages.size() - 1;
            if (lines(pages.get(last) + "\n\n" + count) <= PAGE_LINES) pages.set(last, pages.get(last) + "\n\n" + count);
            else pages.add(B(v, Palette.Slot.TITLE, "§6") + "§l" + RecapText.who(r, "Your deaths") + "§r\n\n" + count);
        }

        int n = 1;
        for (Hit h : r.hits) {
            if (pages.size() >= MAX_PAGES) break;
            StringBuilder b = new StringBuilder();
            b.append(h.finalBlow ? B(v, Palette.Slot.FINAL_BLOW, "§4") + "§lFINAL BLOW§r\n" : "§0§lHit " + n + "§r\n");
            b.append(B(v, Palette.Slot.TIME, "§8")).append(RecapText.time(h, r)).append("§r\n\n");
            b.append(B(v, Palette.Slot.SOURCE, "§0")).append(cut(RecapText.source(h), 40)).append("\n" + B(v, Palette.Slot.MUTED, "§8")).append(com.cosmiclogic.deathbreakdown.core.DamageLabels.label(h.typeId)).append("§r\n\n");
            b.append("§0Damage: " + B(v, Palette.Slot.DAMAGE, "§c")).append(RecapText.amount(h.raw, v.hearts)).append('\n');
            if (v.showArmor && h.armor > 0.005F) b.append("§0Armor: " + B(v, Palette.Slot.ARMOR, "§8") + "-").append(RecapText.amount(h.armor, v.hearts)).append('\n');
            if (v.showEnchants && h.enchants > 0.005F) b.append("§0Enchants: " + B(v, Palette.Slot.ENCHANTS, "§5") + "-").append(RecapText.amount(h.enchants, v.hearts)).append('\n');
            if (v.showOther) {
                if (h.effects > 0.005F) b.append("§0Resistance: " + B(v, Palette.Slot.OTHER, "§1") + "-").append(RecapText.amount(h.effects, v.hearts)).append('\n');
                if (h.absorbed > 0.005F) b.append("§0Absorption: " + B(v, Palette.Slot.OTHER, "§6") + "-").append(RecapText.amount(h.absorbed, v.hearts)).append('\n');
                if (h.blocked > 0.005F) b.append("§0Shield: " + B(v, Palette.Slot.OTHER, "§1") + "-").append(RecapText.amount(h.blocked, v.hearts)).append('\n');
            }
            b.append("§0Lost: " + B(v, Palette.Slot.DAMAGE, "§4")).append(RecapText.amount(h.dealt, v.hearts)).append('\n');
            if (v.showHealthLeft) b.append("§0Left: " + B(v, Palette.Slot.HEALTH, "§2")).append(RecapText.amount(Math.max(0, h.healthAfter), v.hearts));
            pages.add(b.toString());
            n++;
        }
        return pages;
    }

    /** What the player wore and held; a new page starts when the next item doesn't fit any more. */
    static List<String> gearPages(Recap r, RecapConfig v) {
        List<String> out = new ArrayList<String>();
        if (r.gear.isEmpty()) return out;
        String title = B(v, Palette.Slot.TITLE, "§6") + "§l" + RecapText.who(r, "Your gear") + "§r\n", page = title;
        for (Gear g : r.gear) {
            StringBuilder b = new StringBuilder("\n§0").append(cut(g.name, 40));
            if (!g.enchants.isEmpty()) {
                StringBuilder e = new StringBuilder();
                for (String s : g.enchants) e.append(e.length() == 0 ? "" : ", ").append(s);
                b.append("\n").append(B(v, Palette.Slot.ENCHANTS, "§5")).append(cut(e.toString(), 150));
            }
            if (g.maxDamage > 0) b.append("\n").append(B(v, Palette.Slot.MUTED, "§8")).append(g.usesLeft()).append(" / ").append(g.maxDamage).append(" uses left");
            if (!page.equals(title) && lines(page + b) > PAGE_LINES) {
                out.add(page);
                page = title;
            }
            page += b;
        }
        out.add(page);
        return out;
    }

    /** 1.7.0: what the player dropped, one line each; at most 6 pages, the rest is in /db items. */
    static List<String> dropPages(Recap r, RecapConfig v) {
        List<String> out = new ArrayList<String>();
        if (r.drops.isEmpty() && r.level == 0) return out;
        String title = B(v, Palette.Slot.TITLE, "§6") + "§l" + RecapText.who(r, "You dropped") + "§r\n" + B(v, Palette.Slot.MUTED, "§8") + RecapText.dropsTitle(r) + "\n", page = title;
        for (int i = 0; i < r.drops.size(); i++) {
            Drop d = r.drops.get(i);
            String b = "\n" + (d.gone ? B(v, Palette.Slot.MUTED, "§8") : d.item.enchants.isEmpty() ? "§0" : B(v, Palette.Slot.ENCHANTS, "§5")) + cut(d.label(), 40)
                    + (d.inside.isEmpty() ? "" : "\n" + B(v, Palette.Slot.MUTED, "§8") + cut(d.inside, 100));
            if (!page.equals(title) && lines(page + b) > PAGE_LINES) {
                out.add(page);
                page = title;
                if (out.size() == 6) return out;
            }
            page += b;
        }
        out.add(page);
        return out;
    }

    static String summary(Recap r, RecapConfig v, String tip, boolean roomy) {
        StringBuilder first = new StringBuilder();
        first.append(B(v, Palette.Slot.TITLE, "§6") + "§lDeath Breakdown§r\n").append(roomy ? "\n" : "");
        first.append(B(v, Palette.Slot.INFO, "§8")).append(cut(r.deathMessage, 120)).append("§r\n").append(roomy ? "\n" : "");
        Hit fb = r.finalBlow();
        if (fb != null) first.append("§0Final blow:\n" + B(v, Palette.Slot.FINAL_BLOW, "§4")).append(cut(RecapText.source(fb), 40)).append("§r\n").append(roomy ? "\n" : "");
        first.append("§0Hits: ").append(r.hits.size()).append('\n');
        first.append("§0Damage: " + B(v, Palette.Slot.DAMAGE, "§c")).append(RecapText.amount(r.totalRaw(), v.hearts)).append('\n');
        if (v.showArmor) first.append("§0Armor: " + B(v, Palette.Slot.ARMOR, "§8") + "-").append(RecapText.amount(r.totalArmor(), v.hearts)).append('\n');
        if (v.showEnchants) first.append("§0Enchants: " + B(v, Palette.Slot.ENCHANTS, "§5") + "-").append(RecapText.amount(r.totalEnchants(), v.hearts)).append('\n');
        if (v.showOther && r.totalOther() > 0.005F) first.append("§0Other: " + B(v, Palette.Slot.OTHER, "§1") + "-").append(RecapText.amount(r.totalOther(), v.hearts)).append('\n');
        if (!tip.isEmpty()) first.append("\n" + B(v, Palette.Slot.TIP, "§6")).append(tip);
        return first.toString();
    }

    /** How many lines a page takes in the book, wrapping words like the game does (close estimate, a bit generous). */
    static int lines(String page) {
        int total = 0;
        for (String line : page.split("\n", -1)) {
            String text = line.replaceAll("§.", "");
            boolean bold = line.contains("§l");
            int rows = 1, x = 0;
            for (String word : text.split(" ", -1)) {
                int w = width(word, bold);
                int need = x == 0 ? w : x + 4 + w;
                if (need > PAGE_WIDTH && x > 0) { rows++; x = w; } else x = need;
                while (x > PAGE_WIDTH) { rows++; x -= PAGE_WIDTH; }
            }
            total += rows;
        }
        return total;
    }

    private static int width(String word, boolean bold) {
        int w = 0;
        for (char c : word.toCharArray()) {
            if ("il!.,:;|'".indexOf(c) >= 0) w += 2;
            else if ("tI[] ".indexOf(c) >= 0) w += 4;
            else if ("fk<>()\"*".indexOf(c) >= 0) w += 5;
            else w += 6;
            if (bold) w++;
        }
        return w;
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }
}
