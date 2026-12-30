package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One thing the player wore or held when they died (1.3.0). Plain text and numbers, so it travels in the recap string
 * and is kept in the death history like everything else.
 */
public final class Gear {
    public enum Slot { HEAD, CHEST, LEGS, FEET, MAINHAND, OFFHAND }

    /** Longest name / most enchantments kept, so an odd modded item can't blow up the packet. */
    static final int MAX_TEXT = 60, MAX_ENCHANTS = 12;

    public final Slot slot;
    public final String id;        // "minecraft:iron_helmet", for the icon
    public final String name;      // what the item was called
    public final int damage;       // durability used up (on 1.12.2 also the item's variant)
    public final int maxDamage;    // 0 = can't break
    public final List<String> enchants; // "Protection IV"

    public Gear(Slot slot, String id, String name, int damage, int maxDamage, List<String> enchants) {
        this.slot = slot;
        this.id = clean(id);
        this.name = clean(name);
        this.damage = Math.max(0, damage);
        this.maxDamage = Math.max(0, maxDamage);
        List<String> e = new ArrayList<String>();
        if (enchants != null) for (String s : enchants) {
            String t = clean(s);
            if (!t.isEmpty() && e.size() < MAX_ENCHANTS) e.add(t);
        }
        this.enchants = Collections.unmodifiableList(e);
    }

    public boolean worn() { return slot != Slot.MAINHAND && slot != Slot.OFFHAND; }

    /** Uses left, e.g. 120 of 363; 0 when it can't break. */
    public int usesLeft() { return Math.max(0, maxDamage - damage); }

    /** The lines of its tooltip: name, enchantments, durability. */
    public List<String> lines() {
        List<String> out = new ArrayList<String>();
        out.add(name);
        out.addAll(enchants);
        if (maxDamage > 0) out.add("Durability: " + usesLeft() + " / " + maxDamage);
        return out;
    }

    /** "Iron Helmet (Protection IV, Unbreaking III)" */
    public String text() {
        if (enchants.isEmpty()) return name;
        StringBuilder b = new StringBuilder(name).append(" (");
        for (int i = 0; i < enchants.size(); i++) b.append(i == 0 ? "" : ", ").append(enchants.get(i));
        return b.append(')').toString();
    }

    // ---- as text: items split by U+001E, fields by U+001F, enchantments by U+001D (never typed in a name) ----

    private static final char ITEM = '\u001E', FIELD = '\u001F', ENCH = '\u001D';

    static String encode(List<Gear> gear) {
        StringBuilder b = new StringBuilder();
        for (Gear g : gear) {
            if (b.length() > 0) b.append(ITEM);
            b.append(g.slot.name()).append(FIELD).append(g.id).append(FIELD).append(g.name).append(FIELD)
                    .append(g.damage).append(FIELD).append(g.maxDamage).append(FIELD);
            for (int i = 0; i < g.enchants.size(); i++) b.append(i == 0 ? "" : String.valueOf(ENCH)).append(g.enchants.get(i));
        }
        return b.toString();
    }

    /** Items that can't be read are skipped; never throws. */
    static List<Gear> decode(String s) {
        List<Gear> out = new ArrayList<Gear>();
        if (s == null || s.isEmpty()) return out;
        for (String item : s.split(String.valueOf(ITEM), -1)) {
            if (out.size() >= Slot.values().length) break;
            String[] p = item.split(String.valueOf(FIELD), -1);
            if (p.length < 6) continue;
            try {
                List<String> e = new ArrayList<String>();
                if (!p[5].isEmpty()) Collections.addAll(e, p[5].split(String.valueOf(ENCH), -1));
                out.add(new Gear(Slot.valueOf(p[0]), p[1], p[2], Integer.parseInt(p[3]), Integer.parseInt(p[4]), e));
            } catch (IllegalArgumentException ignored) {
                // a slot or number from some other version
            }
        }
        return out;
    }

    /** No control characters or color codes, not too long. */
    private static String clean(String s) { return clean(s, MAX_TEXT); }

    static String clean(String s, int max) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < max; i++) {
            char c = s.charAt(i);
            if (c == '\u00a7') { i++; continue; }
            if (c >= ' ') b.append(c);
        }
        return b.toString().trim();
    }
}
