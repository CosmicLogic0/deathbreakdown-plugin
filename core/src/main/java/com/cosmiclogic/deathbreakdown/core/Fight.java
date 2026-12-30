package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The last seconds of someone who is still alive (1.10.0): what hit them, what their gear stopped and how long they
 * would last at this pace. Used for /db now and for close calls (surviving with almost no health left). Immutable.
 */
public final class Fight {
    /** The hits, health and effects, in the same shape as a death so the same text can be made from them. */
    public final Recap data;
    /** What they had left at the end, in health points. */
    public final float health, gold;

    /** Different attackers listed; the rest are summed up. */
    static final int MAX_SOURCES = 4;
    /** Without a hit for this long there is no pace to speak of. */
    static final long PACE_MS = 3000;

    Fight(Recap data, float health, float gold) {
        this.data = data;
        this.health = Math.max(0, health);
        this.gold = Math.max(0, gold);
    }

    /** One line of the answer; the kind decides its color. */
    public enum Kind {
        TITLE(Palette.Slot.SUMMARY, "WHITE", "&f"), HIT(Palette.Slot.DAMAGE, "RED", "&c"), INFO(Palette.Slot.INFO, "GRAY", "&7"),
        GOOD(Palette.Slot.HEALTH, "GREEN", "&a"), WARNING(Palette.Slot.FINAL_BLOW, "GOLD", "&6"), TIP(Palette.Slot.TIP, "YELLOW", "&e");

        public final Palette.Slot slot;
        /** The chat color when the player kept the slot's default: Minecraft's name for it, and the & code. */
        public final String color, code;

        Kind(Palette.Slot slot, String color, String code) {
            this.slot = slot;
            this.color = color;
            this.code = code;
        }
    }

    public static final class Line {
        public final Kind kind;
        public final String text;

        Line(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }

        @Override public String toString() { return text; }
    }

    /** Health lost, with the gold hearts. */
    public float taken() {
        float t = 0;
        for (Hit h : data.hits) t += h.dealt + h.absorbed;
        return t;
    }

    public float healed() { return HealthLine.healed(data.health); }

    private String left(boolean hearts) {
        return RecapText.amount(tidy(health), hearts) + (gold > 0.01F ? " + " + RecapText.amount(tidy(gold), hearts) + " gold" : "");
    }

    /** Health can be 13.333334: a tenth of a heart is enough here, but never "0" for someone alive. */
    private static float tidy(float points) {
        float r = Math.round(points * 5F) / 5F;
        return r <= 0 && points > 0 ? 0.2F : r;
    }

    private static String plural(int n, String one) { return n + " " + one + (n == 1 ? "" : "s"); }

    /** Everything worth saying, most important first. */
    public List<Line> lines(boolean hearts, boolean tip) {
        List<Line> out = new ArrayList<Line>();
        String span = "the last " + (data.windowMs == 1000 ? "second" : data.windowMs / 1000 + " seconds");
        if (data.hits.isEmpty()) {
            float back = healed();
            out.add(new Line(Kind.GOOD, "Nothing hurt you in " + span + ". You have " + left(hearts) + "."
                    + (back >= HealthLine.REAL ? " You got " + RecapText.amount(tidy(back), hearts) + " back." : "")));
            addEffects(out);
            return out;
        }
        float back = healed();
        out.add(new Line(Kind.TITLE, "In " + span + ": " + plural(data.hits.size(), "hit") + ", " + RecapText.amount(tidy(taken()), hearts) + " lost"
                + (back >= HealthLine.REAL ? ", " + RecapText.amount(tidy(back), hearts) + " healed" : "") + ". You have " + left(hearts) + " left."));
        List<Map.Entry<String, float[]>> by = bySource();
        for (int i = 0; i < by.size() && i < MAX_SOURCES; i++) {
            float[] v = by.get(i).getValue();
            out.add(new Line(Kind.HIT, by.get(i).getKey() + ": " + plural((int) v[1], "hit") + ", "
                    + (v[0] < 0.005F ? "no damage got through" : "-" + RecapText.amount(tidy(v[0]), hearts))));
        }
        if (by.size() > MAX_SOURCES) {
            float rest = 0;
            for (int i = MAX_SOURCES; i < by.size(); i++) rest += by.get(i).getValue()[0];
            out.add(new Line(Kind.HIT, "and " + (by.size() - MAX_SOURCES) + " more: -" + RecapText.amount(tidy(rest), hearts)));
        }
        String stopped = stopped(hearts);
        if (!stopped.isEmpty()) out.add(new Line(Kind.INFO, stopped));
        addEffects(out);
        String pace = pace();
        if (!pace.isEmpty()) out.add(new Line(Kind.WARNING, pace));
        String t = tip ? WhatHelps.tip(data, hearts) : "";
        if (!t.isEmpty()) out.add(new Line(Kind.TIP, t));
        return out;
    }

    private void addEffects(List<Line> out) {
        String e = effects();
        if (!e.isEmpty()) out.add(new Line(Kind.INFO, e));
    }

    /** Damage and number of hits per attacker, the worst first. */
    private List<Map.Entry<String, float[]>> bySource() {
        Map<String, float[]> sum = new LinkedHashMap<String, float[]>();
        for (Hit h : data.hits) {
            String who = h.source.isEmpty() ? "Something" : h.source;
            float[] v = sum.get(who);
            if (v == null) sum.put(who, v = new float[2]);
            v[0] += h.dealt + h.absorbed;
            v[1]++;
        }
        List<Map.Entry<String, float[]>> out = new ArrayList<Map.Entry<String, float[]>>(sum.entrySet());
        Collections.sort(out, new Comparator<Map.Entry<String, float[]>>() {
            @Override public int compare(Map.Entry<String, float[]> a, Map.Entry<String, float[]> b) { return Float.compare(b.getValue()[0], a.getValue()[0]); }
        });
        return out;
    }

    /** "Stopped: armor 3❤, enchants 1.2❤, shield 4❤.", or "". */
    private String stopped(boolean hearts) {
        float effects = 0, blocked = 0;
        for (Hit h : data.hits) {
            effects += h.effects;
            blocked += h.blocked;
        }
        StringBuilder b = new StringBuilder();
        part(b, "armor", data.totalArmor(), hearts);
        part(b, "enchants", data.totalEnchants(), hearts);
        part(b, "Resistance", effects, hearts);
        part(b, "shield", blocked, hearts);
        return b.length() == 0 ? "" : "Stopped: " + b + ".";
    }

    private static void part(StringBuilder b, String what, float points, boolean hearts) {
        if (points < 0.1F) return;
        b.append(b.length() == 0 ? "" : ", ").append(what).append(' ').append(RecapText.amount(tidy(points), hearts));
    }

    /** "You have Strength II (1:20), Poison (0:04).", or "". */
    private String effects() {
        StringBuilder b = new StringBuilder();
        for (Effect e : data.effects) if (e.endedMs <= 0) b.append(b.length() == 0 ? "You have " : ", ").append(e.text());
        return b.length() == 0 ? "" : b.append('.').toString();
    }

    /**
     * "At this pace you have about 6 seconds left." when they lose health faster than they get it back: two hits or
     * more, the newest a moment ago. "" when there is no telling.
     */
    public String pace() {
        List<Hit> h = data.hits;
        if (h.size() < 2) return "";
        long first = h.get(0).timeMs, last = h.get(h.size() - 1).timeMs;
        if (data.timeMs - last > PACE_MS || last - first < 500) return "";
        float lost = taken() - healed();
        double perMs = lost / (double) Math.max(1000, data.timeMs - first);
        if (perMs <= 0) return "";
        double sec = (health + gold) / perMs / 1000;
        if (sec > 60) return "";
        int n = (int) Math.max(1, Math.round(sec));
        return "At this pace you have about " + plural(n, "second") + " left.";
    }

    /** What nearly got them: the hit that left the least health (the newest one of this fight). */
    public String by() {
        Hit h = data.finalBlow();
        return h == null || h.source.isEmpty() ? "something" : h.source;
    }

    /** "Close call! 1.5❤ left after Creeper." The game stopped a deadly hit (a totem) when nothing was left. */
    public String closeCall(boolean hearts) { return "Close call! " + closeText(health, by(), hearts); }

    static String closeText(float health, String by, boolean hearts) {
        return health <= 0.01F ? "A hit by " + by + " should have killed you."
                : RecapText.amount(tidy(health), hearts) + " left after " + by + ".";
    }

    /** "Close call 2 min ago: ..." for /db close. */
    public String closeCallAgo(long nowMs, boolean hearts) {
        return "Your last close call, " + RecapText.ago(data.timeMs, nowMs) + ": " + closeText(health, by(), hearts);
    }

    /** The hover of a close call: the same lines, but what they have "left" was then. */
    public String details(boolean hearts, boolean tip) {
        StringBuilder b = new StringBuilder();
        for (Line l : closeLines(hearts, tip)) b.append(b.length() == 0 ? "" : "\n").append(l.text);
        return b.toString();
    }

    /** The lines for a fight that is over: no pace, and told as something that happened. */
    public List<Line> closeLines(boolean hearts, boolean tip) {
        List<Line> out = new ArrayList<Line>();
        for (Line l : lines(hearts, tip)) {
            if (l.kind == Kind.WARNING) continue;
            out.add(new Line(l.kind, l.kind == Kind.TITLE ? l.text.replace("In the last ", "In ").replace("You have ", "You had ")
                    : l.text.startsWith("You have ") ? "You had " + l.text.substring(9) : l.text));
        }
        return out;
    }

    // ---- noticing close calls ----

    /** One player's running fight, looked at with every hit and every health sample. */
    static final class Watch {
        /** After a close call, this long without another message. */
        static final long COOLDOWN_MS = 60_000;

        private Fight worst;
        private long lastHitMs = Long.MIN_VALUE, toldMs = Long.MIN_VALUE;
        Fight told;

        void hit(long timeMs) { lastHitMs = timeMs; }

        /** Is this the lowest they have been in this fight? */
        boolean lower(float healthAfter) { return worst == null || healthAfter < worst.health; }

        void low(Fight f) { worst = f; }

        /** The fight is over once nothing hurt them for a while. Returns it if it was a close call, else null. */
        Fight over(long nowMs, long quietMs, float atMost) {
            if (worst == null || nowMs - lastHitMs < quietMs) return null;
            Fight f = worst;
            worst = null;
            if (f.health > atMost + 0.001F) return null;
            if (toldMs != Long.MIN_VALUE && nowMs - toldMs < COOLDOWN_MS) return null;
            toldMs = nowMs;
            told = f;
            return f;
        }
    }

    @Override public String toString() { return String.format(Locale.ROOT, "%d hits, %.1f left", data.hits.size(), health); }
}
