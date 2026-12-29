package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.DamageLabels;
import com.cosmiclogic.deathbreakdown.core.Gear;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads what someone wears and holds into plain {@link Gear} (1.3.0). Works the same on Paper 1.12.2 - 26.x. */
final class PaperGear {
    private PaperGear() {}

    /** Called in PlayerDeathEvent, while everything is still in place. */
    static List<Gear> read(LivingEntity e) {
        EntityEquipment eq = e.getEquipment();
        List<Gear> out = new ArrayList<Gear>();
        if (eq == null) return out;
        add(out, Gear.Slot.HEAD, eq.getHelmet());
        add(out, Gear.Slot.CHEST, eq.getChestplate());
        add(out, Gear.Slot.LEGS, eq.getLeggings());
        add(out, Gear.Slot.FEET, eq.getBoots());
        add(out, Gear.Slot.MAINHAND, eq.getItemInMainHand());
        add(out, Gear.Slot.OFFHAND, eq.getItemInOffHand());
        return out;
    }

    private static void add(List<Gear> out, Gear.Slot slot, ItemStack it) {
        Gear g = of(slot, it);
        if (g != null) out.add(g);
    }

    /** null for an empty slot. An item that can't be read is left out: it must never cost the player their recap. */
    @SuppressWarnings("deprecation")
    static Gear of(Gear.Slot slot, ItemStack it) {
        try {
            if (it == null || it.getType().name().endsWith("AIR")) return null;
            String type = it.getType().name();
            String name = it.hasItemMeta() && it.getItemMeta().hasDisplayName() ? it.getItemMeta().getDisplayName() : DamageLabels.pretty(type);
            List<String> ench = new ArrayList<String>();
            for (Map.Entry<Enchantment, Integer> e : it.getEnchantments().entrySet()) ench.add(enchant(e.getKey(), e.getValue()));
            return new Gear(slot, "minecraft:" + type.toLowerCase(Locale.ROOT), name, it.getDurability(), it.getType().getMaxDurability(), ench);
        } catch (Throwable t) {
            return null;
        }
    }

    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    static String enchant(Enchantment e, int level) {
        String key;
        try {
            Object k = Enchantment.class.getMethod("getKey").invoke(e); // 1.13+: "protection"
            key = String.valueOf(k.getClass().getMethod("getKey").invoke(k));
        } catch (Throwable old) {
            key = legacy(e);
        }
        if (key.equals("sweeping")) key = "sweeping_edge";
        String name = DamageLabels.pretty(key.toUpperCase(Locale.ROOT)).replace(" Of ", " of ").replace(" The ", " the ");
        if (level == 1 && e.getMaxLevel() == 1) return name;
        return name + " " + (level >= 1 && level <= ROMAN.length ? ROMAN[level - 1] : String.valueOf(level));
    }

    /** Bukkit's own names from before 1.13, as the game calls them. */
    @SuppressWarnings("deprecation")
    private static String legacy(Enchantment e) {
        String n = e.getName();
        String[] map = {"PROTECTION_ENVIRONMENTAL", "protection", "PROTECTION_FIRE", "fire_protection", "PROTECTION_FALL", "feather_falling",
                "PROTECTION_EXPLOSIONS", "blast_protection", "PROTECTION_PROJECTILE", "projectile_protection", "OXYGEN", "respiration",
                "WATER_WORKER", "aqua_affinity", "DAMAGE_ALL", "sharpness", "DAMAGE_UNDEAD", "smite", "DAMAGE_ARTHROPODS", "bane_of_arthropods",
                "LOOT_BONUS_MOBS", "looting", "DIG_SPEED", "efficiency", "DURABILITY", "unbreaking", "LOOT_BONUS_BLOCKS", "fortune",
                "ARROW_DAMAGE", "power", "ARROW_KNOCKBACK", "punch", "ARROW_FIRE", "flame", "ARROW_INFINITE", "infinity", "LUCK", "luck_of_the_sea"};
        for (int i = 0; i < map.length; i += 2) if (map[i].equals(n)) return map[i + 1];
        return n;
    }
}
