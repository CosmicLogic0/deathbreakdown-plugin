package com.cosmiclogic.deathbreakdown.core;

/**
 * Works out what would have helped most in a death (1.6.0): goes through the hits again as if the player had worn a full
 * set of one kind of protection, with the game's own numbers, and names the one that would have helped most on top of what
 * their gear did stop. It never says "you would have lived": healing and later hits can't be known.
 */
public final class WhatHelps {
    private WhatHelps() {}

    /** Smallest help worth a tip: 1 heart, and a fifth of the health lost. */
    static final float MIN_POINTS = 2F, MIN_SHARE = 0.2F;

    /** Protection points of a full set at level IV (each point stops 4%, the game counts at most 20). */
    enum Help {
        FIRE("Fire Protection IV", 20, "Fire", "Burning", "Lava", "Magma Block", "Campfire", "Fireball"),
        BLAST("Blast Protection IV", 20, "Explosion", "Fireworks"),
        PROJECTILE("Projectile Protection IV", 20, "Arrow", "Trident", "Projectile", "Fireball", "Wither Skull"),
        FEATHER("Feather Falling IV", 12, "Fall", "Ender Pearl", "Stalagmite"),
        PROTECTION("Protection IV", 16, "Melee", "Mace Smash", "Arrow", "Trident", "Projectile", "Fireball", "Wither Skull",
                "Explosion", "Fireworks", "Fire", "Burning", "Lava", "Magma Block", "Campfire", "Fall", "Ender Pearl", "Stalagmite",
                "Hit a Wall", "Cactus", "Berry Bush", "Lightning", "Falling Anvil", "Falling Block", "Stalactite", "Magic",
                "Poison", "Wither", "Dragon Breath", "Thorns"),
        ARMOR("Iron armor", 0, "Melee", "Mace Smash", "Arrow", "Trident", "Projectile", "Fireball", "Explosion", "Fire", "Lava",
                "Magma Block", "Cactus");

        final String text;
        final float points;
        final java.util.Set<String> against;

        Help(String text, float points, String... against) {
            this.text = text;
            this.points = points;
            this.against = new java.util.HashSet<String>(java.util.Arrays.asList(against));
        }
    }

    /** Health points this would have stopped on top of what was stopped, over all hits. */
    static float extra(Help help, Recap r) {
        float sum = 0;
        for (Hit h : r.hits) {
            if (!DamageLabels.known(h.typeId) || !help.against.contains(DamageLabels.label(h.typeId))) continue;
            float reached = h.enchants + h.absorbed + h.dealt; // what came through armor and Resistance
            if (help == Help.ARMOR) {
                if (h.armor > 0.005F) return 0; // they had armor
                float hit = h.raw - h.blocked;
                if (hit > 0) sum += (h.absorbed + h.dealt) * (1F - DamageMath.afterArmor(hit, 15F, 0F) / hit);
            } else {
                sum += Math.max(0, reached - DamageMath.afterEnchants(reached, help.points) - h.enchants);
            }
        }
        return sum;
    }

    /** "Fire Protection IV would have stopped 5.2❤ more.", or "" if nothing would have made a real difference. */
    public static String tip(Recap r, boolean hearts) {
        Help best = null;
        float most = 0;
        boolean bare = extra(Help.ARMOR, r) > 0;
        for (Help help : Help.values()) {
            if (help == Help.PROTECTION) continue;
            float e = extra(help, r);
            if (e > most + 0.01F) { best = help; most = e; }
        }
        // Plain Protection helps a little against everything, so it is only named when nothing fits better; and never to
        // someone without armor, who should put on any armor first.
        float all = bare ? 0 : extra(Help.PROTECTION, r);
        if (all * 0.7F > most) { best = Help.PROTECTION; most = all; }
        if (best == null || most < MIN_POINTS || most < r.totalDealt() * MIN_SHARE) return "";
        return best.text + " would have stopped " + rounded(most, hearts) + (best == Help.ARMOR ? "." : " more.");
    }

    /** One decimal is enough for something that didn't happen. */
    private static String rounded(float points, boolean hearts) {
        float shown = hearts ? points / 2F : points;
        float r = Math.round(shown * 10F) / 10F;
        return RecapText.amount(hearts ? r * 2F : r, hearts);
    }
}
