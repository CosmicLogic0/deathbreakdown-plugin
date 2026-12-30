package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.DamageLabels;
import com.cosmiclogic.deathbreakdown.core.Effect;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** Reads potion effects and potion names (1.9.0). Works the same on Paper 1.12.2 - 26.x. */
final class PaperEffects {
    private PaperEffects() {}

    /** 1.18+: "minecraft:fire_resistance"; before that there are only Bukkit's own names, which {@link Effect} knows. */
    private static final Method KEY = method(PotionEffectType.class, "getKey");

    private static Method method(Class<?> c, String name) {
        try {
            return c.getMethod(name);
        } catch (Throwable old) {
            return null;
        }
    }

    static List<Effect> read(Collection<PotionEffect> active) {
        if (active.isEmpty()) return Collections.emptyList(); // nearly always: this runs ten times a second
        List<Effect> out = new ArrayList<Effect>();
        for (PotionEffect e : active) {
            try {
                String id = KEY == null ? name(e.getType()) : String.valueOf(KEY.invoke(e.getType()));
                out.add(new Effect(id, null, e.getAmplifier() + 1, e.getDuration() < 0 ? Effect.NO_END : e.getDuration() * 50L));
            } catch (Throwable t) {
                // One effect that can't be read must not cost the player their recap.
            }
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private static String name(PotionEffectType t) { return t.getName(); }

    /** "Potion of Fire Resistance" for the item type "POTION", or null if it can't be told. */
    static String potionName(String itemType, Object meta) {
        if (!(meta instanceof PotionMeta)) return null;
        try {
            Method now = method(PotionMeta.class, "getBasePotionType"); // 1.20.3+
            Object type;
            if (now != null) {
                type = now.invoke(meta);
            } else {
                Object data = PotionMeta.class.getMethod("getBasePotionData").invoke(meta);
                type = data.getClass().getMethod("getType").invoke(data);
            }
            return potionName(itemType, String.valueOf(type));
        } catch (Throwable t) {
            return null;
        }
    }

    static String potionName(String itemType, String type) {
        String t = type.replaceFirst("^(LONG|STRONG)_", "");
        String of;
        if (t.equals("WATER")) return itemType.equals("POTION") ? "Water Bottle" : null;
        if (t.equals("null") || t.equals("UNCRAFTABLE") || t.equals("MUNDANE") || t.equals("THICK") || t.equals("AWKWARD")) return null;
        if (t.equals("SPEED")) of = "Swiftness";
        else if (t.equals("JUMP")) of = "Leaping";
        else if (t.equals("REGEN")) of = "Regeneration";
        else if (t.equals("INSTANT_HEAL")) of = "Healing";
        else if (t.equals("INSTANT_DAMAGE")) of = "Harming";
        else if (t.equals("TURTLE_MASTER")) of = "the Turtle Master";
        else of = DamageLabels.pretty(t);
        return (itemType.equals("TIPPED_ARROW") ? "Arrow" : DamageLabels.pretty(itemType)) + " of " + of;
    }
}
