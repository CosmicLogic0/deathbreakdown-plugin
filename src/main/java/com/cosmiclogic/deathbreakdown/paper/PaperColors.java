package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.Palette;
import com.cosmiclogic.deathbreakdown.core.RecapConfig;
import com.cosmiclogic.logiclib.paper.LogicVersion;

/**
 * A player's colors as &-codes for chat. A color left at its default keeps the exact 1.1.0 code (so the default look
 * doesn't change); any other color is the exact hex color on 1.16+ and the closest of the 16 chat colors before that.
 */
final class PaperColors {
    private PaperColors() {}

    static boolean hexSupported() {
        try { return LogicVersion.current().isAtLeast(1, 16, 0); } catch (Throwable t) { return false; }
    }

    /** "&x&f&f&8&8&0&0" (1.16+) or the closest "&c"-style code. */
    static String code(int rgb, boolean hex) {
        if (!hex) return "&" + Palette.nearestLegacy(rgb);
        String h = String.format("%06x", rgb & 0xFFFFFF);
        StringBuilder b = new StringBuilder("&x");
        for (char ch : h.toCharArray()) b.append('&').append(ch);
        return b.toString();
    }

    /** The code for a slot: {@code whenDefault} (e.g. "&6") when the player's color is the default one. */
    static String col(RecapConfig c, Palette.Slot slot, String whenDefault) {
        int rgb = c.palette().get(slot);
        if (rgb == slot.def) return whenDefault;
        return code(rgb, hexSupported());
    }

    /**
     * For the book (light paper): only colors the player typed in themselves are used; presets are made for dark
     * backgrounds, so the book keeps its own readable colors with a preset. Book codes are "§x".
     */
    static String book(RecapConfig c, Palette.Slot slot, String whenDefault) {
        Integer rgb = Palette.parseHex(c.colorOverride(slot));
        if (rgb == null) return whenDefault;
        return code(rgb, hexSupported()).replace('&', '§');
    }
}
