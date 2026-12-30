package com.cosmiclogic.deathbreakdown.core;

import java.util.ArrayList;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

/**
 * Automatic tests for the core. No libraries needed: run with
 *   java -cp out com.cosmiclogic.deathbreakdown.core.CoreTest
 * Every public static void test*() method runs; the process exits 1 if any fails.
 */
public final class CoreTest {
    static int passed, failed;

    public static void main(String[] args) throws Exception {
        for (Method m : CoreTest.class.getDeclaredMethods()) {
            if (!m.getName().startsWith("test")) continue;
            try {
                m.invoke(null);
                passed++;
                System.out.println("PASS " + m.getName());
            } catch (Throwable t) {
                failed++;
                Throwable c = t.getCause() != null ? t.getCause() : t;
                System.out.println("FAIL " + m.getName() + ": " + c);
            }
        }
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void eq(Object exp, Object got) {
        if (exp == null ? got != null : !exp.equals(got)) throw new AssertionError("expected <" + exp + "> got <" + got + ">");
    }
    static void near(double exp, double got) {
        if (Math.abs(exp - got) > 0.001) throw new AssertionError("expected " + exp + " got " + got);
    }
    static void yes(boolean b, String msg) { if (!b) throw new AssertionError(msg); }

    static Hit hit(long t, String src, float raw, float dealt) {
        return new Hit(t, src, "", Hit.Kind.MOB, "minecraft:mob_attack", raw, 0, 0, 0, 0, 0, dealt, 20 - dealt, false);
    }

    // ---- DamageMath: numbers checked against the Minecraft Wiki's armor and enchantment tables ----

    public static void testArmorFullDiamond() {
        // Full diamond: 20 armor, 8 toughness, 10 damage -> 20 - 10/4 = 17.5 effective -> 70% stopped -> 3 left
        near(3.0, DamageMath.afterArmor(10, 20, 8));
    }

    public static void testArmorMinimumIsTwentyPercent() {
        // Huge hit vs 10 armor: effective is floored at armor*0.2 = 2 -> 8% stopped
        near(100 * (1 - 2 / 25.0), DamageMath.afterArmor(100, 10, 0));
    }

    public static void testArmorCapsAtEighty() {
        near(1 * (1 - 20 / 25.0), DamageMath.afterArmor(1, 30, 20));
    }

    public static void testNoArmorNoChange() {
        near(7, DamageMath.afterArmor(7, 0, 0));
    }

    public static void testProtectionCapsAtTwentyPoints() {
        near(10 * 0.2, DamageMath.afterEnchants(10, 32));   // 4x Protection IV = 16 EPF, more than 20 caps
        near(10 * (1 - 16 / 25.0), DamageMath.afterEnchants(10, 16));
    }

    public static void testResistance() {
        near(8, DamageMath.afterResistance(10, 0));   // Resistance I = 20%
        near(0, DamageMath.afterResistance(10, 4));   // Resistance V = immune
        near(10, DamageMath.afterResistance(10, -1));
    }

    public static void testSplitAddsUp() {
        DamageMath.Split s = DamageMath.split(12, 15, 2, 8, 0, 2, false, false, false);
        near(12, s.armor + s.effects + s.enchants + s.absorbed + s.dealt);
        yes(s.armor > 0 && s.effects > 0 && s.enchants > 0, "every layer should stop something");
        near(2, s.absorbed);
    }

    public static void testSplitBypassArmor() {
        DamageMath.Split s = DamageMath.split(6, 20, 8, 0, -1, 0, true, false, false);
        near(0, s.armor);
        near(6, s.dealt);
    }

    public static void testFallWithFeatherFalling() {
        // Fall ignores armor; Feather Falling IV (12 EPF) + nothing else -> 48% stopped
        DamageMath.Split s = DamageMath.split(10, 20, 0, 12, -1, 0, true, false, false);
        near(0, s.armor);
        near(4.8, s.enchants);
        near(5.2, s.dealt);
    }

    // ---- HitLog ----

    public static void testWindowDropsOldHits() {
        HitLog log = new HitLog(10_000);
        UUID p = UUID.randomUUID();
        log.add(p, hit(0, "Zombie", 3, 3));          // 12s before death -> dropped
        log.add(p, hit(5_000, "Skeleton", 4, 4));
        log.add(p, hit(12_000, "Creeper", 10, 10));
        Recap r = log.onDeath(p, "Steve", "Steve was blown up", 12_000, null);
        eq(2, r.hits.size());
        eq("Skeleton", r.hits.get(0).source);
        yes(r.hits.get(1).finalBlow, "newest hit is the final blow");
        yes(!r.hits.get(0).finalBlow, "only one final blow");
    }

    public static void testFallbackWhenNoHits() {
        HitLog log = new HitLog(10_000);
        UUID p = UUID.randomUUID();
        Hit fb = new Hit(500, "Void", "", Hit.Kind.ENVIRONMENT, "minecraft:out_of_world", 20, 0, 0, 0, 0, 0, 20, 0, false);
        Recap r = log.onDeath(p, "Alex", "Alex fell out of the world", 500, fb);
        eq(1, r.hits.size());
        yes(r.finalBlow().finalBlow, "fallback is the final blow");
    }

    public static void testLastRecapKeptAndReset() {
        HitLog log = new HitLog(10_000);
        UUID p = UUID.randomUUID();
        log.add(p, hit(1000, "Spider", 2, 2));
        log.onDeath(p, "Steve", "", 1000, null);
        yes(log.last(p) != null, "last recap kept for the reopen key");
        eq(0, log.trackedPlayers());                  // live hits cleared after death
        log.forget(p);
        yes(log.last(p) != null, "logging out keeps the history (1.1.0: /deathbreakdown works after a relog)");
        log.forgetAll(p);
        yes(log.last(p) == null, "forgetAll clears everything");
    }

    public static void testHitCap() {
        HitLog log = new HitLog(60_000);
        UUID p = UUID.randomUUID();
        for (int i = 0; i < 500; i++) log.add(p, hit(i, "Bee", 0.5F, 0.5F));
        Recap r = log.onDeath(p, "Steve", "", 500, null);
        eq(HitLog.MAX_HITS, r.hits.size());
    }

    public static void testWindowChangeApplies() {
        HitLog log = new HitLog(10_000);
        log.setWindowMs(3_000);
        UUID p = UUID.randomUUID();
        log.add(p, hit(0, "A", 1, 1));
        log.add(p, hit(8_000, "B", 1, 1));
        eq(1, log.onDeath(p, "S", "", 9_000, null).hits.size());
    }

    // ---- Codec ----

    public static void testCodecRoundTrip() {
        HitLog log = new HitLog(10_000);
        UUID p = UUID.randomUUID();
        log.add(p, new Hit(100, "Skel\tetor\nweird\\name", "Bow", Hit.Kind.PROJECTILE, "minecraft:arrow",
                5.5F, 2.25F, 0.5F, 0, 1, 0, 1.75F, 18.25F, false));
        log.add(p, new Hit(900, "Lava", "", Hit.Kind.ENVIRONMENT, "minecraft:lava", 4, 0, 0, 0, 0, 0, 4, 0, false));
        Recap r = log.onDeath(p, "Steve", "Steve tried to swim in lava", 900, null);
        Recap back = RecapCodec.decode(RecapCodec.encode(r));
        yes(back != null, "decodes");
        eq(r.victim, back.victim);
        eq(r.deathMessage, back.deathMessage);
        eq(2, back.hits.size());
        Hit a = back.hits.get(0);
        eq("Skel\tetor\nweird\\name", a.source);
        eq("Bow", a.weapon);
        eq(Hit.Kind.PROJECTILE, a.kind);
        near(2.25, a.armor);
        near(18.25, a.healthAfter);
        yes(back.hits.get(1).finalBlow, "final blow survives the trip");
    }

    public static void testCodecRejectsJunk() {
        yes(RecapCodec.decode(null) == null, "null");
        yes(RecapCodec.decode("") == null, "empty");
        yes(RecapCodec.decode("hello\nworld") == null, "wrong header");
        yes(RecapCodec.decode("DB1\nonly\tthree\tfields") == null, "bad recap line");
    }

    public static void testCodecSizeCap() {
        java.util.List<Hit> hits = new java.util.ArrayList<Hit>();
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 2000; i++) longName.append('x');
        for (int i = 0; i < 64; i++) hits.add(new Hit(i, longName.toString(), "", Hit.Kind.MOB, "x", 1, 0, 0, 0, 0, 0, 1, 1, i == 63));
        String s = RecapCodec.encode(new Recap("S", "", 64, 10000, hits));
        yes(s.length() <= RecapCodec.MAX_CHARS, "capped: " + s.length());
        Recap back = RecapCodec.decode(s);
        yes(back.finalBlow().finalBlow, "the newest hits are the ones kept");
    }

    // ---- Labels ----

    public static void testLabels() {
        eq("Arrow", DamageLabels.label("minecraft:arrow"));
        eq("Arrow", DamageLabels.label("arrow"));              // 1.12-1.19 msgId
        eq("Arrow", DamageLabels.label("PROJECTILE"));         // Bukkit cause
        eq("Fire", DamageLabels.label("inFire"));
        eq("Burning", DamageLabels.label("minecraft:on_fire"));
        eq("Campfire", DamageLabels.label("minecraft:campfire"));
        eq("Acid Rain", DamageLabels.label("mymod:acid_rain")); // modded: readable fallback
        eq("Entity Attack Plus", DamageLabels.label("ENTITY_ATTACK_PLUS"));
        eq(Hit.Kind.EXPLOSION, DamageLabels.kind("ENTITY_EXPLOSION"));
        eq(Hit.Kind.OTHER, DamageLabels.kind("mymod:acid_rain"));
        eq("Damage", DamageLabels.label(""));
    }

    // ---- Text ----

    public static void testAmounts() {
        eq("1.5❤", RecapText.amount(3, true));
        eq("3", RecapText.amount(3, false));
        eq("0.25❤", RecapText.amount(0.5F, true));
        eq("2.33", RecapText.amount(2.3333F, false));
        eq("0", RecapText.amount(0, false));
    }

    public static void testSummary() {
        HitLog log = new HitLog(10_000);
        UUID p = UUID.randomUUID();
        log.add(p, new Hit(0, "Lava", "", Hit.Kind.ENVIRONMENT, "minecraft:lava", 16, 0, 0, 0, 0, 0, 16, 4, false));
        log.add(p, new Hit(2000, "Skeleton", "Bow", Hit.Kind.PROJECTILE, "minecraft:arrow", 6, 1.5F, 0.5F, 0, 0, 0, 4, 0, false));
        Recap r = log.onDeath(p, "Steve", "", 2000, null);
        String s = RecapText.summary(r, false);
        eq("Killed by Skeleton (Bow): 22 in 2 hits. Stopped: armor 1.5, enchants 0.5. Most damage: Lava.", s);
        eq("-2.0s", RecapText.time(r.hits.get(0), r));
        eq("-1.5", RecapText.cell(RecapText.Col.ARMOR, r.hits.get(1), r, false));
        eq("", RecapText.cell(RecapText.Col.ARMOR, r.hits.get(0), r, false));
        List<String> d = RecapText.details(r.hits.get(1), r, true);
        yes(d.get(0).startsWith("FINAL BLOW"), "details mark the final blow");
    }

    public static void testEmptySummary() {
        Recap r = new Recap("S", "", 0, 10_000, java.util.Collections.<Hit>emptyList());
        eq("No damage recorded in the last 10 seconds.", RecapText.summary(r, true));
    }

    // ---- Config ----

    public static void testConfigDefaultsWrittenAndClamped() throws Exception {
        File dir = Files.createTempDirectory("dbcfg").toFile();
        File f = new File(dir, "deathbreakdown.properties");
        RecapConfig c = RecapConfig.load(f);
        eq(10, c.windowSeconds);
        yes(f.isFile(), "defaults written");
        Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
        w.write("windowSeconds=999\nshowArmor=false\nhearts=banana\n");
        w.close();
        RecapConfig c2 = RecapConfig.load(f);
        eq(60, c2.windowSeconds);
        eq(false, c2.showArmor);
        eq(true, c2.hearts);                                   // junk value -> default
        String text = new String(Files.readAllBytes(f.toPath()), "UTF-8");
        yes(text.contains("chatSummary=true"), "missing keys are added back");
        eq(RecapText.columns(c2).contains(RecapText.Col.ARMOR), false);
    }

    // ---------------------------------------------------------------- 1.1.0

    public static void testCodecDeathFlag() {
        Recap r = sampleRecap();
        eq(Boolean.TRUE, RecapCodec.isDeath(RecapCodec.encodeDeath(r)));
        eq(Boolean.FALSE, RecapCodec.isDeath(RecapCodec.encodeReplay(r)));
        eq(null, RecapCodec.isDeath(RecapCodec.encode(r)));        // 1.0.0 servers send no flag
        eq(null, RecapCodec.isDeath("junk"));
        eq(null, RecapCodec.isDeath(null));
        Recap back = RecapCodec.decode(RecapCodec.encodeDeath(r)); // the flag doesn't change the recap
        eq(r.hits.size(), back.hits.size());
        eq(r.deathMessage, back.deathMessage);
    }

    public static void testOldClientsReadNewPackets() {
        // A 1.0.0 client reads top[0..3] and ignores the rest: check the flagged line still splits the same way.
        String s = RecapCodec.encodeDeath(sampleRecap());
        String[] top = s.split("\n", -1)[1].split("\t", -1);
        yes(top.length >= 5, "the flag and what came later");
        eq("Steve", top[0]);
        Long.parseLong(top[2]);
        Long.parseLong(top[3]);
    }

    public static void testHistoryKeepsNewestAndCaps() {
        HitLog log = new HitLog(10_000);
        log.setHistorySize(3);
        UUID p = UUID.randomUUID();
        for (int i = 1; i <= 5; i++) {
            log.add(p, hit(i * 1000L, "Zombie" + i, 2, 2));
            log.onDeath(p, "Steve", "death " + i, i * 1000L, null);
        }
        List<Recap> h = log.history(p);
        eq(3, h.size());
        eq("death 3", h.get(0).deathMessage);
        eq("death 5", h.get(2).deathMessage);
        eq("death 5", log.last(p).deathMessage);
        log.setHistorySize(1);
        eq(1, log.history(p).size());
        eq("death 5", log.last(p).deathMessage);
        eq(0, log.history(UUID.randomUUID()).size());
    }

    public static void testHistoryRestoreMerges() {
        HitLog log = new HitLog(10_000);
        UUID p = UUID.randomUUID();
        log.add(p, hit(9000, "Creeper", 10, 10));
        log.onDeath(p, "Steve", "new", 9000, null);
        List<Recap> saved = new ArrayList<Recap>();
        saved.add(new Recap("Steve", "old1", 1000, 10_000, new ArrayList<Hit>()));
        saved.add(new Recap("Steve", "old2", 2000, 10_000, new ArrayList<Hit>()));
        log.restore(p, saved);
        List<Recap> h = log.history(p);
        eq(3, h.size());
        eq("old1", h.get(0).deathMessage);
        eq("new", h.get(2).deathMessage);       // the newer in-memory death stays newest
        log.restore(p, saved);                   // restoring twice doesn't duplicate
        eq(3, log.history(p).size());
    }

    public static void testStoreRoundTripAndJunk() throws Exception {
        File dir = new File("build/coretest/store-" + System.nanoTime());
        UUID p = UUID.randomUUID();
        List<Recap> list = new ArrayList<Recap>();
        list.add(sampleRecap());
        list.add(new Recap("Steve", "line\nbreak\tand tab \\ slash", 5, 10_000, new ArrayList<Hit>()));
        yes(RecapStore.save(dir, p, list), "saved");
        List<Recap> back = RecapStore.load(dir, p);
        eq(2, back.size());
        eq("line\nbreak\tand tab \\ slash", back.get(1).deathMessage);
        eq(list.get(0).hits.size(), back.get(0).hits.size());
        yes(!new File(dir, p + ".tmp").exists(), "no temp file left behind");
        eq(0, RecapStore.load(dir, UUID.randomUUID()).size());    // missing file
        java.io.FileOutputStream o = new java.io.FileOutputStream(RecapStore.fileFor(dir, p));
        o.write("DB1\nnot\tvalid\nDB1\n\u0000\u0001garbage".getBytes("UTF-8"));
        o.close();
        eq(0, RecapStore.load(dir, p).size());                     // junk file: nothing, no exception
        byte[] big = new byte[RecapStore.MAX_FILE_BYTES + 10];
        o = new java.io.FileOutputStream(RecapStore.fileFor(dir, p));
        o.write(big);
        o.close();
        eq(0, RecapStore.load(dir, p).size());                     // too big: ignored
    }

    public static void testTips() {
        List<Hit> hits = new ArrayList<Hit>();
        hits.add(new Hit(1000, "Lava", "", Hit.Kind.ENVIRONMENT, "lava", 8, 0, 0, 0, 0, 0, 8, 12, false));
        hits.add(new Hit(2000, "Lava", "", Hit.Kind.ENVIRONMENT, "lava", 8, 0, 0, 0, 0, 0, 8, 4, false));
        hits.add(new Hit(3000, "Zombie", "", Hit.Kind.MOB, "mob", 4, 0, 0, 0, 0, 0, 4, 0, true));
        eq("Lava did 80% of the damage.", RecapText.fact(new Recap("Steve", "", 3000, 10_000, hits)));
        List<Hit> geared = new ArrayList<Hit>();
        geared.add(new Hit(1000, "Skeleton", "Bow", Hit.Kind.PROJECTILE, "arrow", 10, 4, 2, 0, 0, 0, 4, 0, true));
        eq("Your gear stopped 60% of the damage.", RecapText.fact(new Recap("Steve", "", 1000, 10_000, geared)));
        List<Hit> plain = new ArrayList<Hit>();
        plain.add(new Hit(1000, "Spider", "", Hit.Kind.MOB, "mob", 2, 0, 0, 0, 0, 0, 2, 0, true));
        eq("", RecapText.fact(new Recap("Steve", "", 1000, 10_000, plain)));
        eq("", RecapText.fact(new Recap("Steve", "", 1000, 10_000, new ArrayList<Hit>())));
    }

    public static void testHoverLinesCapped() {
        List<Hit> hits = new ArrayList<Hit>();
        for (int i = 0; i < 12; i++) hits.add(new Hit(i * 100L, "Bee", "", Hit.Kind.MOB, "sting", 1, 0, 0, 0, 0, 0, 1, 20 - i, i == 11));
        Recap r = new Recap("Steve", "Steve was stung", 1200, 10_000, hits);
        List<String> lines = RecapText.hoverLines(r, true, 4);
        eq("(8 earlier hits in the full recap)", lines.get(0));
        int finals = 0;
        for (String l : lines) if (l.startsWith("FINAL BLOW")) finals++;
        eq(1, finals);
        yes(lines.size() < 30, "fits on screen: " + lines.size());
        eq(RecapText.hoverLines(r, true, 50).size() > lines.size(), true);
    }

    public static void testPlainText() {
        String t = RecapText.plainText(sampleRecap(), true);
        yes(t.startsWith("Death Breakdown: "), t);
        yes(t.contains("> -0.0s"), "final blow marked: " + t);
        yes(t.split("\n").length >= 3, t);
    }

    public static void testAgo() {
        eq("just now", RecapText.ago(1000, 5000));
        eq("30 s ago", RecapText.ago(0, 30_000));
        eq("2 min ago", RecapText.ago(0, 150_000));
        eq("3 h ago", RecapText.ago(0, 3 * 3600_000L + 5));
        eq("2 d ago", RecapText.ago(0, 2 * 86_400_000L));
        eq("just now", RecapText.ago(5000, 1000));               // clock went backwards
    }

    public static void testBrokenConfigFallsBack() throws Exception {
        File f = new File("build/coretest/broken-" + System.nanoTime() + ".properties");
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        o.write(("windowSeconds=banana\nhearts=maybe\nopenOnDeath=no\nhistorySize=999\nshowTip=OFF\n"
                + "this line has no equals sign\n\u00ff\u00fe\n").getBytes("ISO-8859-1"));
        o.close();
        RecapConfig c = RecapConfig.load(f);
        eq(10, c.windowSeconds);            // bad number: default
        eq(true, c.hearts);                 // bad bool: default
        eq(false, c.openOnDeath);           // "no" is understood
        eq(50, c.historySize);              // clamped
        eq(false, c.showTip);               // "OFF" is understood
        yes(c.problems.size() >= 3, "problems listed: " + c.problems);
        RecapConfig again = RecapConfig.load(f); // the file was rewritten clean
        eq(0, again.problems.size());
        eq(50, again.historySize);
    }

    public static void testBadEscapeInConfig() throws Exception {
        File f = new File("build/coretest/escape-" + System.nanoTime() + ".properties");
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        o.write("windowSeconds=20\nhearts=\\uZZZZ\n".getBytes("UTF-8"));
        o.close();
        RecapConfig c = RecapConfig.load(f);  // Properties throws IllegalArgumentException on a bad u-escape
        yes(!c.problems.isEmpty(), "broken line reported");
        eq(true, c.hearts);
    }

    public static void testConfigFolderInsteadOfFile() {
        File dir = new File("build/coretest/dir-" + System.nanoTime() + ".properties");
        yes(dir.mkdirs(), "made folder");
        RecapConfig c = RecapConfig.load(dir);
        eq(10, c.windowSeconds);
        yes(!c.problems.isEmpty(), "folder reported");
    }

    public static void testLegendKeepsEntriesWhole() {
        RecapText.Width chars = new RecapText.Width() { public int of(String s) { return s.length(); } };
        eq(1, RecapText.legendLines(chars, 500).size()); // wide window: one line
        java.util.List<String> two = RecapText.legendLines(chars, 70);
        eq(2, two.size());
        eq("Other = Resistance, absorption, shield", two.get(1)); // never split inside an entry
        eq(3, RecapText.legendLines(chars, 40).size());
    }

    public static void testAllColumnsOffKeepsOne() throws Exception {
        File f = new File("build/coretest/cols-" + System.nanoTime() + ".properties");
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        o.write(("showTime=false\nshowSource=false\nshowType=false\nshowDamage=false\nshowArmor=false\n"
                + "showEnchants=false\nshowOther=false\nshowHealthLeft=false\n").getBytes("UTF-8"));
        o.close();
        RecapConfig c = RecapConfig.load(f);
        eq(1, RecapText.columns(c).size());
        eq(RecapText.Col.SOURCE, RecapText.columns(c).get(0));
    }

    public static void testOldConfigKeepsValuesAndGetsNewKeys() throws Exception {
        File f = new File("build/coretest/old-" + System.nanoTime() + ".properties");
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        o.write("# 1.0.0 file\nwindowSeconds=15\nhearts=false\nopenOnDeath=false\n".getBytes("UTF-8"));
        o.close();
        RecapConfig c = RecapConfig.load(f);
        eq(15, c.windowSeconds);
        eq(false, c.hearts);
        eq(false, c.openOnDeath);
        eq(10, c.historySize);
        String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        yes(text.contains("historySize=10") && text.contains("showTip=true") && text.contains("windowSeconds=15"), text);
        eq(0, c.problems.size());
    }

    // ---- 1.2.0 settings ----

    public static void testEverySettingWorksFallsBackAndResets() {
        File dir = new File("build/coretest");
        dir.mkdirs();
        List<String> fail = SettingsCheck.run(dir);
        yes(fail.isEmpty(), fail.toString());
        yes(Option.ALL.size() > 60, "settings: " + Option.ALL.size());
    }

    public static void testDefaultLookIs110() {
        Recap r = sampleRecap();
        Palette p = new RecapConfig().palette();
        for (RecapText.Col c : RecapText.Col.values()) for (Hit h : r.hits) eq(RecapText.color(c, h), RecapText.color(c, h, p));
        eq(0xFF5555, p.get(Palette.Slot.DAMAGE));
        eq(0xFFAA00, p.get(Palette.Slot.FINAL_BLOW));
        eq(0xC08CFF, RecapText.color(RecapText.Col.ENCHANTS, r.hits.get(0), p));
    }

    public static void testPresetsAndHexColors() {
        eq(0xFF8800, Palette.parseHex("#FF8800"));
        eq(0xFF8800, Palette.parseHex("ff8800"));
        eq(0xFF8800, Palette.parseHex("#f80"));
        eq(0xFF8800, Palette.parseHex("0xFF8800"));
        eq(null, Palette.parseHex("#FF88"));
        eq(null, Palette.parseHex("orange"));
        eq("#0A0B0C", Palette.hex(0x0A0B0C));
        RecapConfig c = new RecapConfig();
        Option.get("colorPreset").set(c, "colorblind");
        eq(0xE69F00, c.palette().get(Palette.Slot.DAMAGE));
        Option.get("colorDamage").set(c, "#123456");
        eq(0x123456, c.palette().get(Palette.Slot.DAMAGE));
        eq(0x56B4E9, c.palette().get(Palette.Slot.OTHER)); // the rest still from the preset
        for (String name : Palette.PRESETS) yes(Palette.preset(name) != null, name);
        eq('c', Palette.nearestLegacy(0xFF5555));
        eq('6', Palette.nearestLegacy(0xFFAA00));
        eq('f', Palette.nearestLegacy(0xFEFEFE));
    }

    public static void testOld110FileKeepsEverything() throws Exception {
        File f = new File("build/coretest/old110-" + System.nanoTime() + ".properties");
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        o.write(("windowSeconds=20\nshowArmor=false\nhearts=false\nopenOnDeath=true\nchatSummary=false\nshowTip=false\n"
                + "historySize=8\nsaveHistory=false\n").getBytes("UTF-8"));
        o.close();
        RecapConfig c = RecapConfig.load(f);
        eq(0, c.problems.size());
        eq(20, c.windowSeconds);
        eq(false, c.showArmor);
        eq(8, c.historySize);
        eq("off", c.markerStyle);
        eq(false, c.hudEnabled);
        String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        yes(text.contains("windowSeconds=20") && text.contains("markerStyle=off") && text.contains("colorDamage="), text);
    }

    public static void testDeathSpotMarkerAndHud() {
        long now = 1_000_000L;
        DeathSpot s = new DeathSpot(10.5, 64, -3.2, "minecraft:overworld", now - 65_000, "Zombie (Iron Sword)");
        RecapConfig c = new RecapConfig();
        yes(!s.markerShows(c, 10, now), "marker off by default");
        eq(0, s.markerPoints(c).size());
        c.markerStyle = "particles";
        yes(s.markerShows(c, 10, now), "shows when on and near");
        yes(!s.markerShows(c, c.markerRange + 1, now), "hidden out of range");
        int ring = s.markerPoints(c).size();
        c.markerSpacing = 0.25;
        yes(s.markerPoints(c).size() > ring, "smaller spacing = more particles");
        c.markerStyle = "beam";
        double top = 0;
        for (double[] p : s.markerPoints(c)) top = Math.max(top, p[1]);
        near(64 + 32, top);
        c.markerMinutes = 1;
        yes(!s.markerShows(c, 10, now), "gone after markerMinutes");
        c.markerMinutes = 5;
        yes(!s.markerShows(c, 1, now) && s.reached, "reached when next to it");
        c.markerUntilReached = false;
        yes(s.markerShows(c, 1, now), "stays if markerUntilReached is off");

        java.util.List<String> lines = s.hudLines(new RecapConfig(), 12, "\u2197", now);
        eq(3, lines.size());
        eq("\u2620 Zombie (Iron Sword)", lines.get(0));
        eq("12 blocks \u2197", lines.get(1));
        RecapConfig k = new RecapConfig();
        k.hudCompact = true; k.hudShowCoords = true;
        lines = s.hudLines(k, -1, "", now);
        eq(1, lines.size());
        yes(lines.get(0).contains("in the Overworld") && lines.get(0).contains("10, 64, -4"), lines.get(0));
        k.hudMinutes = 1;
        eq(0, s.hudLines(k, 5, "", now).size());
        eq("\u2191", DeathSpot.arrow(0));
        eq("\u2192", DeathSpot.arrow(90));
        eq("\u2190", DeathSpot.arrow(-90));
        eq("the Nether", DeathSpot.dimensionName("world_nether"));
        eq("the End", DeathSpot.dimensionName("minecraft:the_end"));
    }

    public static void testOptionClicksWrap() {
        RecapConfig c = new RecapConfig();
        Option w = Option.get("windowSeconds");
        eq("11", w.next(c, false));
        eq("9", w.next(c, true));
        w.set(c, "60");
        eq("1", w.next(c, false));
        Option m = Option.get("markerStyle");
        eq("particles", m.next(c, false));
        eq("beam", m.next(c, true));
        Option s = Option.get("markerSize");
        eq("1.25", s.next(c, false));
        yes(Option.get("hudScale").display(c).endsWith("100%"), Option.get("hudScale").display(c));
        yes(Option.get("colorDamage").display(c).contains("#FF5555"), Option.get("colorDamage").display(c));
    }

    static Recap sampleRecap() {
        List<Hit> hits = new ArrayList<Hit>();
        hits.add(new Hit(1000, "Skeleton", "Bow", Hit.Kind.PROJECTILE, "arrow", 4, 1.5F, 0.3F, 0, 0, 0, 2.2F, 17.8F, false));
        hits.add(new Hit(2000, "Zombie", "Iron Sword", Hit.Kind.MOB, "mob", 9, 3, 1, 0, 0, 0, 5, 0, true));
        return new Recap("Steve", "Steve was slain by Zombie", 2000, 10_000, hits);
    }

    // ---- 1.3.0: the gear you had on ----

    static List<Gear> sampleGear() {
        List<Gear> g = new ArrayList<Gear>();
        g.add(new Gear(Gear.Slot.HEAD, "minecraft:iron_helmet", "Iron Helmet", 65, 165, java.util.Arrays.asList("Protection IV", "Unbreaking III")));
        g.add(new Gear(Gear.Slot.MAINHAND, "minecraft:diamond_sword", "\u00a7bMy\tSword\n\\ \u001e\u001fx", 0, 1561, null));
        g.add(new Gear(Gear.Slot.OFFHAND, "minecraft:torch", "Torch", 0, 0, null));
        return g;
    }

    public static void testGearRoundTrip() {
        Recap p = sampleRecap();
        Recap r = new Recap(p.victim, p.deathMessage, p.timeMs, p.windowMs, p.hits, sampleGear());
        for (String s : new String[]{RecapCodec.encodeDeath(r), RecapCodec.encodeReplay(r)}) {
            Recap b = RecapCodec.decode(s);
            eq(3, b.gear.size());
            eq(p.hits.size(), b.hits.size());
            eq("minecraft:iron_helmet", b.gear.get(0).id);
            eq("Iron Helmet (Protection IV, Unbreaking III)", b.gear.get(0).text());
            eq(100, b.gear.get(0).usesLeft());
            eq("MySword\\ x", b.gear.get(1).name); // color codes and control characters are gone
            eq("Torch", b.gear.get(2).lines().get(b.gear.get(2).lines().size() - 1)); // can't break: no durability line
        }
        eq(Boolean.TRUE, RecapCodec.isDeath(RecapCodec.encodeDeath(r)));
        // through the history file too
        List<Recap> saved = new ArrayList<Recap>();
        saved.add(p); saved.add(r);
        List<Recap> back = RecapStore.decodeAll(RecapStore.encodeAll(saved));
        eq(0, back.get(0).gear.size());
        eq(3, back.get(1).gear.size());
    }

    public static void testGearOldAndBroken() {
        eq(0, RecapCodec.decode(RecapCodec.encodeDeath(sampleRecap())).gear.size()); // 1.2.0 recap: no gear field
        eq(0, Gear.decode("nonsense").size());
        eq(0, Gear.decode("TAIL\u001fa\u001fb\u001f0\u001f0\u001f").size());
        eq(0, Gear.decode("HEAD\u001fa\u001fb\u001fbanana\u001f0\u001f").size());
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 50; i++) many.append(i == 0 ? "" : "\u001e").append("HEAD\u001fa\u001fb\u001f0\u001f0\u001f");
        eq(6, Gear.decode(many.toString()).size());
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 500; i++) longName.append('x');
        eq(60, new Gear(Gear.Slot.HEAD, "a", longName.toString(), 0, 0, null).name.length());
    }

    public static void testGearText() {
        Recap p = sampleRecap();
        eq("", RecapText.gearLine(p));
        Recap r = new Recap(p.victim, p.deathMessage, p.timeMs, p.windowMs, p.hits, sampleGear());
        eq("Wearing Iron Helmet (Protection IV, Unbreaking III). Holding MySword\\ x, Torch.", RecapText.gearLine(r));
        yes(RecapText.plainText(r, true).contains("Wearing Iron Helmet"), "copy text has the gear");
        yes(!RecapText.plainText(p, true).contains("Wearing"), "no gear, no line");
    }

    // ---- 1.4.0: death stats ----

    static Recap deathBy(String killer, long t) {
        List<Hit> h = new ArrayList<Hit>();
        h.add(new Hit(t, killer, "", Hit.Kind.MOB, "mob", 5, 0, 0, 0, 0, 0, 5, 0, true));
        return new Recap("Steve", "x", t, 10_000, h);
    }

    public static void testDeathStats() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("dbstats").toFile();
        UUID id = UUID.randomUUID();
        DeathStats s = new DeathStats();
        List<Recap> old = new ArrayList<Recap>();
        old.add(deathBy("Zombie", 1)); old.add(deathBy("Lava", 2));
        s.join(id, dir, old); // before 1.4.0: starts from the saved recaps
        eq(2, s.of(id).total);
        eq(0, s.of(id).session);
        Recap r = deathBy("Zombie", 3);
        s.onDeath(id, r);
        eq("Death number 3, 1 since you joined. Zombie killed you 2 times.", RecapText.countLine(r));
        yes(DeathStats.save(dir, id, s.snapshot(id)), "saved");
        for (String enc : new String[]{RecapCodec.encodeDeath(r), RecapCodec.encodeReplay(r)}) {
            eq(RecapText.countLine(r), RecapText.countLine(RecapCodec.decode(enc)));
            eq(0, RecapCodec.decode(enc).gear.size());
        }
        yes(RecapText.plainText(r, true).contains("Death number 3"), "copy text has the count");
        eq("", RecapText.countLine(deathBy("Zombie", 1)));

        // a new session, from the file, without counting the history again
        DeathStats again = new DeathStats();
        again.join(id, dir, old);
        eq(3, again.of(id).total);
        eq(0, again.of(id).session);
        eq(2, again.of(id).by("Zombie"));
        eq("[Total deaths: 3, Since you joined: 0, Top killers:,  1. Zombie: 2 deaths,  2. Lava: 1 death, Biggest hit: 2.5\u2764 by Zombie.]", again.of(id).lines().toString());
        s.forget(id);
        eq(0, s.of(id).total);

        // a broken file starts over from the history; bad lines are skipped
        java.nio.file.Files.write(DeathStats.fileFor(dir, id).toPath(), "junk".getBytes("UTF-8"));
        again.join(id, dir, old);
        eq(2, again.of(id).total);
        java.nio.file.Files.write(DeathStats.fileFor(dir, id).toPath(), "DS1\t7\nbanana\tZombie\n-4\tLava\n3\tCreeper\n".getBytes("UTF-8"));
        again.join(id, dir, old);
        eq(7, again.of(id).total);
        eq(1, again.of(id).top(5).size());
        yes(DeathStats.fileFor(dir, id).delete() && dir.delete(), "cleaned up");
    }

    public static void testDeathStatsLimits() {
        DeathStats s = new DeathStats();
        UUID id = UUID.randomUUID();
        s.join(id, null, null);
        for (int i = 0; i < 5; i++) s.onDeath(id, deathBy("Creeper", i));
        for (int i = 0; i < 300; i++) s.onDeath(id, deathBy("Mob " + i, i));
        eq(305, s.of(id).total);
        eq(305, s.of(id).session);
        eq(DeathStats.MAX_KILLERS, s.of(id).top(1000).size());
        eq("Creeper", s.of(id).top(1).get(0).getKey());
        eq(1, s.of(id).by("Mob 299"));
        for (String bad : new String[]{"", "a,b,c", "1,2", "-1,0,0"}) {
            String enc = RecapCodec.encodeDeath(deathBy("Zombie", 1)).replaceFirst("\n", "\n").replaceFirst("\tD\n", "\tD\t\t" + bad + "\n");
            Recap r = RecapCodec.decode(enc);
            yes(r != null && r.deathNumber == 0, "bad counts ignored: " + bad);
        }
    }

    // ---- 1.5.0: filter the history by cause ----

    static Recap died(String source, String weapon, Hit.Kind kind, String type, long t) {
        List<Hit> h = new ArrayList<Hit>();
        h.add(new Hit(t - 1, "Skeleton", "Bow", Hit.Kind.PROJECTILE, "arrow", 5, 0, 0, 0, 0, 0, 5, 5, false));
        h.add(new Hit(t, source, weapon, kind, type, 5, 0, 0, 0, 0, 0, 5, 0, true));
        return new Recap("Steve", "x", t, 10_000, h);
    }

    public static void testDeathFilter() {
        List<Recap> h = new ArrayList<Recap>();
        h.add(died("Creeper", "", Hit.Kind.EXPLOSION, "explosion", 1));
        h.add(died("Lava", "", Hit.Kind.ENVIRONMENT, "lava", 2));
        h.add(died("Alex", "Iron Sword", Hit.Kind.PLAYER, "player_attack", 3));
        h.add(died("Creeper", "", Hit.Kind.EXPLOSION, "explosion", 4));
        h.add(died("Witch", "", Hit.Kind.MAGIC, "indirect_magic", 5));
        eq("[1, 4]", DeathFilter.newestFirst(h, "creeper").toString());
        eq("[1, 4]", DeathFilter.newestFirst(h, " Creepers ").toString());
        eq("[1, 4]", DeathFilter.newestFirst(h, "explosions").toString());
        eq("[0]", DeathFilter.newestFirst(h, "witches").toString());
        eq("[2]", DeathFilter.newestFirst(h, "sword").toString());
        eq("[2]", DeathFilter.newestFirst(h, "players").toString());
        eq("[]", DeathFilter.newestFirst(h, "skeleton").toString()); // it hit you, but it isn't what killed you
        eq("[0, 1, 2, 3, 4]", DeathFilter.newestFirst(h, "").toString());
        yes(DeathFilter.matches(died("Enderman", "", Hit.Kind.MOB, "mob_attack", 1), "endermen"), "endermen");
        eq("[Witch, Creeper, Alex, Lava]", DeathFilter.causes(h).toString());
        eq(2, DeathFilter.by(h, "Creeper").size());
        eq(5, DeathFilter.by(h, null).size());
        eq("Witch", DeathFilter.next(h, null));
        eq("Creeper", DeathFilter.next(h, "Witch"));
        eq(null, DeathFilter.next(h, "Lava"));
        eq("Witch", DeathFilter.next(h, "not in the list"));
        eq("Your last 5 deaths", DeathFilter.title(5, 5, ""));
        eq("Your last 1 death", DeathFilter.title(1, 1, " "));
        eq("2 of your last 5 deaths match \"creeper\"", DeathFilter.title(2, 5, "creeper"));
        eq("1 of your last 5 deaths matches \"lava\"", DeathFilter.title(1, 5, "lava"));
        eq("None of your last 5 deaths match \"bee\"", DeathFilter.title(0, 5, "bee"));
        yes(!DeathFilter.matches(new Recap("a", "b", 1, 1, new ArrayList<Hit>()), "x"), "no hits");
    }

    // ---- 1.6.0: what would have helped ----

    static String help(Hit... hits) {
        return WhatHelps.tip(new Recap("Steve", "", 9000, 10_000, java.util.Arrays.asList(hits)), true);
    }

    static Hit took(String type, float raw, float armor, float ench, float dealt) {
        return new Hit(1000, "x", "", DamageLabels.kind(type), type, raw, armor, ench, 0, 0, 0, dealt, 1, false);
    }

    public static void testWhatHelps() {
        // lava: 20 points come in, armor leaves 12, Fire Protection IV (capped at 80%) would stop 9.6 of those
        eq("Fire Protection IV would have stopped 4.8\u2764 more.", help(took("minecraft:lava", 20, 8, 0, 12)));
        // the same with Bukkit's and the old names
        eq(help(took("lava", 20, 8, 0, 12)), help(took("LAVA", 20, 8, 0, 12)));
        // what the gear already stopped doesn't count twice
        eq("Fire Protection IV would have stopped 1.8\u2764 more.", help(took("on_fire", 12, 0, 6, 6)));
        eq("", help(took("on_fire", 12, 0, 9.6F, 2.4F)));
        eq("Blast Protection IV would have stopped 4\u2764 more.", help(took("explosion", 15, 5, 0, 10)));
        eq("Projectile Protection IV would have stopped 4\u2764 more.", help(took("arrow", 15, 5, 0, 10)));
        eq("Feather Falling IV would have stopped 4.8\u2764 more.", help(took("fall", 20, 0, 0, 20)));
        // different kinds of damage together: plain Protection
        eq("Protection IV would have stopped 3.2\u2764 more.", help(took("mob_attack", 7, 2, 0, 5), took("arrow", 7, 2, 0, 5)));
        // no armor on: armor first (15 points against 10 damage: 15 - 5 = 10 of 25, so 40%)
        eq("Iron armor would have stopped 2\u2764.", help(took("mob_attack", 10, 0, 0, 10)));
        // nothing helps against these, or it's too little to matter
        for (String t : new String[]{"out_of_world", "starve", "generic_kill", "sonic_boom", "drown", "mymod:acid"}) eq("", help(took(t, 20, 0, 0, 20)));
        eq("", help(took("mob_attack", 2, 0.5F, 0, 1.5F)));
        eq("", help());
        // the tip line: help first, then the fact; the copied text has both
        Recap r = new Recap("Steve", "", 9000, 10_000, java.util.Arrays.asList(took("lava", 16, 6, 0, 10), took("mob_attack", 5, 2, 0, 3)));
        yes(RecapText.tip(r, true).startsWith("Fire Protection IV"), RecapText.tip(r, true));
        yes(RecapText.tip(r, false).contains("8 more") && !RecapText.tip(r, false).contains("\u2764"), RecapText.tip(r, false));
        yes(RecapText.plainText(r, true).contains(RecapText.tip(r, true) + "\n" + RecapText.fact(r)) || RecapText.fact(r).isEmpty(), RecapText.plainText(r, true));
        yes(RecapText.tip(r, true).length() <= 60, "fits a book line");
    }

    // ---- 1.7.0: what you dropped ----

    static Drop drop(String id, int count, int maxDamage, boolean gone, String... ench) {
        return new Drop(new Gear(Gear.Slot.MAINHAND, "minecraft:" + id, id, 0, maxDamage, java.util.Arrays.asList(ench)), count, gone);
    }

    static Recap withDrops(List<Drop> d) {
        Recap p = sampleRecap();
        return new Recap(p.victim, p.deathMessage, p.timeMs, p.windowMs, p.hits, null, d);
    }

    public static void testDropsMergeAndText() {
        List<Drop> d = new ArrayList<Drop>();
        d.add(drop("Torch", 3, 0, false));
        d.add(drop("Dirt", 64, 0, false));
        d.add(drop("Pickaxe", 1, 250, false));
        d.add(drop("Dirt", 20, 0, false));
        d.add(drop("Helmet", 1, 165, false, "Protection IV"));
        d.add(drop("Boots", 1, 165, true, "Vanishing Curse"));
        Recap r = withDrops(Drop.merge(d));
        eq(5, r.drops.size());
        eq(89, r.dropCount());
        eq("89 items, 4 kinds, 1 vanished", RecapText.dropsTitle(r));
        eq("Dropped 89 items: Helmet (Protection IV), Pickaxe, 84x Dirt, 3x Torch. Vanished (curse): Boots (Vanishing Curse).", RecapText.dropsLine(r, 9));
        yes(RecapText.dropsLine(r, 2).startsWith("Dropped 89 items: Helmet (Protection IV), Pickaxe and 2 more."), RecapText.dropsLine(r, 2));
        yes(RecapText.plainText(r, true).contains("84x Dirt"), "copy text has the items");
        eq("", RecapText.dropsLine(sampleRecap(), 9));
        eq("[84x Dirt]", r.drops.get(3).lines().toString());
    }

    public static void testDropsRoundTrip() {
        List<Drop> d = new ArrayList<Drop>();
        d.add(drop("Dirt", 84, 0, false));
        d.add(drop("Boots", 1, 165, true, "Vanishing Curse"));
        for (String s : new String[]{RecapCodec.encodeDeath(withDrops(d)), RecapCodec.encodeReplay(withDrops(d))}) {
            Recap b = RecapCodec.decode(s);
            eq(2, b.drops.size());
            eq(84, b.drops.get(0).count);
            yes(b.drops.get(1).gone && !b.drops.get(0).gone, "vanished flag");
            eq(0, b.gear.size());
            eq(0, b.deathNumber); // unknown stays unknown
            eq(1, new java.util.HashSet<Integer>(java.util.Arrays.asList(b.hits.size(), sampleRecap().hits.size())).size());
        }
        eq(0, RecapCodec.decode(RecapCodec.encodeDeath(sampleRecap())).drops.size()); // from 1.6.0
        eq(0, Drop.decode("nonsense").size());
        eq(0, Drop.decode("MAINHAND\u001fa\u001fb\u001f0\u001f0\u001f\u001fbanana\u001f0").size());
    }

    public static void testDropsHuge() {
        List<Drop> d = new ArrayList<Drop>();
        String[] ench = new String[12];
        java.util.Arrays.fill(ench, "A modded enchantment with an extremely long name, sixty chars");
        for (int i = 0; i < 200; i++) d.add(drop("Thing " + i, 1, 10, false, ench));
        eq(Drop.MAX_KINDS, Drop.merge(d).size());
        Recap r = withDrops(Drop.merge(d)), b = RecapCodec.decode(RecapCodec.encodeDeath(r));
        yes(RecapCodec.encodeDeath(r).length() <= RecapCodec.MAX_CHARS, "fits the packet");
        yes(b.drops.size() > 5, "kept what fits");
        eq(r.hits.size(), b.hits.size());
    }

    public static void testDropsInsideAndLevel() {
        eq("84x Dirt, 3x Torch, Bow", Drop.list(java.util.Arrays.asList("Torch", "Dirt", "Bow", "Dirt"), java.util.Arrays.asList(3, 64, 1, 20)));
        List<String> many = new ArrayList<String>();
        List<Integer> ones = new ArrayList<Integer>();
        for (int i = 0; i < 200; i++) { many.add("Some item number " + i); ones.add(1); }
        String l = Drop.list(many, ones);
        yes(l.length() <= Drop.MAX_INSIDE && l.endsWith(" and more"), l);
        List<Drop> d = new ArrayList<Drop>();
        Gear box = new Gear(Gear.Slot.MAINHAND, "minecraft:shulker_box", "Shulker Box", 0, 0, null);
        d.add(new Drop(box, 1, false, "64x Diamond"));
        d.add(new Drop(box, 1, false, "3x Torch"));
        d = Drop.merge(d);
        eq(2, d.size()); // different things inside: two lines
        Recap r = withDrops(d);
        r.level = 23;
        Recap b = RecapCodec.decode(RecapCodec.encodeReplay(r));
        eq(23, b.level);
        eq("64x Diamond", b.drops.get(0).inside);
        eq("[Shulker Box, Inside: 64x Diamond]", b.drops.get(0).lines().toString());
        eq("Dropped 2 items: Shulker Box [64x Diamond], Shulker Box [3x Torch]. Lost level 23.", RecapText.dropsLine(b, 9));
        eq("2 items, 2 kinds, level 23", RecapText.dropsTitle(b));
        Recap none = sampleRecap();
        none.level = 5;
        eq(5, RecapCodec.decode(RecapCodec.encodeDeath(none)).level); // empty pockets, still lost the levels
    }

    public static void testItemTimer() {
        ItemTimer t = new ItemTimer(7);
        long now = 1_000_000L;
        t.tick(now, true, 100);
        for (int i = 0; i < 28; i++) t.tick(now += 1000, true, 100);
        eq("about 4:32 left", t.text());
        for (int i = 0; i < 100; i++) t.tick(now += 1000, false, 500); // far away: the clock stands still
        eq("about 4:32 left", t.text());
        t.tick(now += 60_000, true, 100); // nobody was counting
        eq(272_000L, t.leftMs());
        yes(!t.warnNow(), "no warning yet");
        for (int i = 0; i < 212; i++) t.tick(now += 1000, true, 100);
        eq("about 1:00 left", t.text());
        yes(t.warnNow() && !t.warnNow(), "warns once");
        for (int i = 0; i < 61; i++) t.tick(now += 1000, true, 100);
        eq("probably gone", t.text());
        yes(t.gone(), "gone");
        ItemTimer u = new ItemTimer(8);
        for (int i = 0; i < 10; i++) u.tick(now += 1000, true, 1);
        eq("", u.text()); // back at the spot
        DeathSpot s = new DeathSpot(0, 64, 0, "world", now, "Lava");
        s.items = new ItemTimer(9);
        RecapConfig c = new RecapConfig();
        eq("Items: about 5:00 left", s.hudLines(c, 5, "", now).get(3));
        c.hudShowItems = false;
        eq(3, s.hudLines(c, 5, "", now).size());
    }

    private static Hit hurt(long t, String by, float dealt, float left) {
        return new Hit(t, by, "", Hit.Kind.MOB, "minecraft:mob_attack", dealt, 0, 0, 0, 0, 0, dealt, left, false);
    }

    public static void testHealthLine() {
        java.util.UUID u = java.util.UUID.randomUUID();
        HitLog log = new HitLog(10_000);
        long d = 1_000_000L;
        for (long t = d - 60_000; t < d - 6000; t += 100) log.sample(u, t, 20, 0, 20);
        log.add(u, hurt(d - 6000, "Zombie", 6, 14));
        log.sample(u, d - 5950, 14, 0, 20);
        log.sample(u, d - 4000, 15, 0, 20);
        log.sample(u, d - 3000, 17, 0, 20);
        log.add(u, hurt(d - 2500, "Zombie", 6, 11));
        log.sample(u, d - 2450, 11.2F, 0, 19); // the formulas are never exact: that isn't healing
        log.add(u, hurt(d - 1, "Creeper", 11, 0));
        Recap r = log.onDeath(u, "Steve", "Steve was blown up by Creeper", d, null);
        eq(3F, HealthLine.healed(r.health));
        eq(20F, r.health.get(0).health);
        eq(d - 10_000, r.health.get(0).timeMs);
        eq(0F, r.health.get(r.health.size() - 1).health);
        eq("From 10❤ to 0 in 6.0 seconds. You got 1.5❤ back on the way.", HealthLine.sentence(r, true));
        List<HealthLine.Row> rows = HealthLine.rows(r, true);
        eq("-7s ██████████ 10❤", rows.get(0).text(true));
        eq("-6s ███████░░░ 7❤  Zombie -3❤", rows.get(1).text(true));
        eq("-3s █████████░ 8.5❤  healed 1❤", rows.get(4).text(true));
        eq("0s ░░░░░░░░░░ 0❤  Creeper -5.5❤", rows.get(rows.size() - 1).text(true));
        eq("[4.5s before: 7❤, Food: 10 of 10]", HealthLine.moment(r, d - 4500, true).toString());
        Recap b = RecapCodec.decode(RecapCodec.encodeDeath(r));
        eq(HealthLine.rows(r, true).get(4).text(true), HealthLine.rows(b, true).get(4).text(true));
        eq(HealthLine.sentence(r, true), HealthLine.sentence(b, true));
        eq(r.hits.size(), b.hits.size());
        yes(RecapText.plainText(b, true).contains("in 6.0 seconds"), "in the copied text");
        // the next life starts with a new line
        log.add(u, hurt(d + 500, "Lava", 20, 0));
        eq("From 10❤ to 0 in one hit.", HealthLine.sentence(log.onDeath(u, "Steve", "", d + 500, null), true));
    }

    public static void testHealthHungryAndGold() {
        java.util.UUID u = java.util.UUID.randomUUID();
        HitLog log = new HitLog(10_000);
        long d = 5_000_000L;
        log.sample(u, d - 5000, 20, 4, 11);
        log.add(u, new Hit(d - 4000, "Husk", "", Hit.Kind.MOB, "x", 8, 0, 0, 0, 4, 0, 4, 16, false));
        log.sample(u, d - 3900, 16, 0, 11);
        log.add(u, hurt(d, "Husk", 16, 0));
        Recap r = log.onDeath(u, "Steve", "", d, null);
        eq("From 10❤ and 2❤ gold to 0 in 4.0 seconds. Too hungry to heal: food was at 5.5 of 10, healing starts at 9.", HealthLine.sentence(r, true));
        eq(24F, HealthLine.top(r.health));
        eq("-5s ████████░░ 10❤ + 2❤ gold", HealthLine.rows(r, true).get(0).text(true));
        yes(HealthLine.moment(r, d - 100, true).get(1).contains("too hungry"), "hover says hungry");
    }

    public static void testHealthGraph() {
        java.util.UUID u = java.util.UUID.randomUUID();
        HitLog log = new HitLog(10_000);
        long d = 5_000_000L;
        log.sample(u, d - 20_000, 20, 4, 20);
        log.add(u, hurt(d - 5000, "Husk", 10, 10));
        log.sample(u, d - 3000, 13, 0, 20);
        log.add(u, hurt(d, "Husk", 13, 0));
        final Recap r = log.onDeath(u, "Steve", "", d, null);
        final int[] n = new int[3];
        HealthGraph.Pen pen = new HealthGraph.Pen() {
            @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
                yes(x0 >= 49 && x1 <= 251 && y0 >= 47 && y1 <= 151 && x1 > x0 && y1 > y0, "outside: " + x0 + " " + y0 + " " + x1 + " " + y1);
                n[0]++;
                if (argb == 0xFF55FF55) n[1]++;
            }
            @Override public void text(String s, int x, int y, int rgb) { n[2]++; yes(x > 0 && x + width(s) <= 250, s + " at " + x); }
            @Override public int width(String s) { return s.length() * 6; }
        };
        eq(0, HealthGraph.draw(pen, r, true, Palette.DEFAULT, 50, 50, 250, 150, 0, 0).size());
        eq(1, n[1]); // the heal
        yes(n[0] > 10 && n[2] >= 8, "drew " + n[0] + " and " + n[2]);
        yes(HealthGraph.draw(pen, r, true, Palette.DEFAULT, 50, 50, 250, 150, 150, 100).get(0).equals("Husk"), "the hit in the middle");
        eq("[2.0s before: 6.5❤, Food: 10 of 10]", HealthGraph.draw(pen, r, true, Palette.DEFAULT, 50, 50, 250, 150, 210, 100).toString());
        eq(0, HealthGraph.draw(pen, RecapCodec.decode(RecapCodec.encode(sampleRecap())), true, Palette.DEFAULT, 50, 50, 250, 150, 150, 100).size());
    }

    public static void testHealthOldAndBroken() {
        Recap old = RecapCodec.decode(RecapCodec.encode(sampleRecap()));
        eq(0, old.health.size());
        eq("", HealthLine.sentence(old, true));
        eq(0, HealthLine.rows(old, true).size());
        eq(0, HealthLine.moment(old, 0, true).size());
        eq(0, HealthLine.decode("x;1,2;a,b,c,d", 5).size());
        eq(0, HealthLine.decode("", 5).size());
        HitLog log = new HitLog(60_000);
        java.util.UUID u = java.util.UUID.randomUUID();
        for (int i = 0; i < 5000; i++) log.sample(u, i * 10, 1 + i % 20, 0, 20);
        Recap r = log.onDeath(u, "Steve", "", 50_000, new Hit(50_000, "The void", "", Hit.Kind.ENVIRONMENT, "x", 0, 0, 0, 0, 0, 0, 0, 0, false));
        yes(r.health.size() <= HealthLine.MAX_POINTS, "capped at " + r.health.size());
        yes(HealthLine.rows(r, true).size() <= 11, "rows");
        eq(r.health.size(), RecapCodec.decode(RecapCodec.encodeReplay(r)).health.size());
        eq(0, new HitLog(1000).onDeath(u, "Steve", "", 1, null).health.size());
    }

    // ---- 1.9.0: potion effects ----

    private static List<Effect> fx(Effect... e) { return java.util.Arrays.asList(e); }

    public static void testEffectsWatched() {
        HitLog log = new HitLog(10_000);
        java.util.UUID u = java.util.UUID.randomUUID();
        Effect speed = new Effect("minecraft:speed", "Speed", 2, 80_000);
        log.effects(u, 0, fx(new Effect("minecraft:luck", null, 1, 100), speed));
        log.effects(u, 5_000, fx(speed, new Effect("minecraft:fire_resistance", "Fire Resistance", 1, 1000), new Effect("minecraft:strength", "Strength", 1, 60_000)));
        log.effects(u, 17_600, fx(speed, new Effect("POISON", null, 1, 4_000)));
        log.add(u, new Hit(20_000, "Lava", "", Hit.Kind.ENVIRONMENT, "lava", 20, 0, 0, 0, 0, 0, 20, 0, false));
        Recap r = log.onDeath(u, "Steve", "x", 20_000, null);
        eq("You had Speed II (1:20), Poison (0:04). Fire Resistance ran out 2.4s before you died. Strength was taken away 2.4s before you died.", Effects.line(r));
        eq("Your Fire Resistance ran out 2.4s before you died.", RecapText.tip(r, true));
        yes(RecapText.plainText(r, true).contains("Poison (0:04)"), "in the copied text");
        Recap back = RecapCodec.decode(RecapCodec.encodeDeath(r));
        eq(Effects.line(r), Effects.line(back));
        eq(-1, back.effects.get(1).kind());
        eq("[Speed II, You run faster., 1:20 left]", Effects.lines(back.effects.get(0)).toString());
        eq(0, log.onDeath(u, "Steve", "x", 21_000, null).effects.size()); // a new life starts empty
        eq(0, RecapCodec.decode(RecapCodec.encodeDeath(sampleRecap())).effects.size());
    }

    public static void testEffectNames() {
        eq("Mining Fatigue III", new Effect("SLOW_DIGGING", null, 3, 5).title());
        eq("Hero of the Village", new Effect("hero_of_the_village", null, 1, 5).title());
        eq("Dolphin's Grace", new Effect("minecraft:dolphins_grace", "", 1, 5).title());
        Effect mod = new Effect("somemod:frost_bite", null, 12, Effect.NO_END);
        eq("Frost Bite 12", mod.text());
        eq(0, mod.kind());
        eq("[Frost Bite 12, No time limit]", Effects.lines(mod).toString());
        eq("1:00:01", new Effect("speed", null, 1, 3_601_000).time());
        eq("", new Effect("speed", null, 1, Integer.MAX_VALUE * 50L).time());
        eq(0, Effects.decode("x").size());
        eq(0, Effects.decode("a\u001Fb\u001Fc\u001F1\u001F1\u001F0").size());
    }

    public static void testEffectRowFits() {
        Recap r = sampleRecap();
        List<Effect> many = new java.util.ArrayList<Effect>();
        for (int i = 0; i < 12; i++) many.add(new Effect("minecraft:strength", "Effect number " + i, 1, 60_000));
        r.effects = many;
        RecapText.Width w = new RecapText.Width() { @Override public int of(String s) { return s.length() * 6; } };
        for (int max = 40; max < 3000; max += 7) {
            List<Effects.Piece> row = Effects.row(r, w, max);
            Effects.Piece last = row.get(row.size() - 1);
            yes(row.size() == 1 || last.x + last.width - row.get(0).x <= max, "too wide at " + max);
            for (int i = 1; i < row.size(); i++) yes(row.get(i).x > row.get(i - 1).x + row.get(i - 1).width, "overlap at " + max);
            yes(row.size() == 12 || last.text.equals("+" + (12 - (row.size() - 1))), last.text + " at " + max);
        }
        eq(12, Effects.row(r, w, 3000).size());
        r.effects = java.util.Collections.emptyList();
        eq(0, Effects.row(r, w, 300).size());
    }

    private static Recap carrying(String type, int hits, Drop... drops) {
        List<Hit> h = new java.util.ArrayList<Hit>();
        for (int i = 0; i < hits; i++) h.add(new Hit(i * 1500, "x", "", Hit.Kind.OTHER, type, 5, 0, 0, 0, 0, 0, 5, 20 - 5 * i, i == hits - 1));
        return new Recap("Steve", "", (hits - 1) * 1500, 10_000, h, null, java.util.Arrays.asList(drops));
    }

    private static Drop item(String id, String name, int n) { return new Drop(new Gear(Gear.Slot.MAINHAND, "minecraft:" + id, name, 0, 0, null), n, false, ""); }

    public static void testCarriedButNotUsed() {
        eq("You had a Totem of Undying, but not in your hand.", RecapText.tip(carrying("lava", 3, item("totem_of_undying", "Totem of Undying", 1)), true));
        yes(!RecapText.tip(carrying("outOfWorld", 3, item("totem_of_undying", "Totem of Undying", 1)), true).contains("Totem"), "a totem doesn't help in the void");
        eq("You had a Potion of Fire Resistance you didn't drink.", RecapText.tip(carrying("lava", 3, item("potion", "Potion of Fire Resistance", 1)), true));
        yes(!RecapText.tip(carrying("lava", 3, item("potion", "Potion of Healing", 1)), true).contains("drink"), "another potion");
        eq("You still had 3 golden apples.", RecapText.tip(carrying("starve", 3, item("golden_apple", "Golden Apple", 3)), true));
        eq("", Effects.smallTip(carrying("starve", 1, item("golden_apple", "Golden Apple", 3))));
        Recap poison = carrying("wither", 3, item("milk_bucket", "Milk Bucket", 1));
        poison.effects = fx(new Effect("wither", null, 1, 5000));
        eq("You had a Milk Bucket: it takes away Wither.", Effects.smallTip(poison));
    }

    // ---- 1.10.0: /db now and close calls ----

    private static Hit mobHit(long t, String who, float dealt, float left) {
        return new Hit(t, who, "", Hit.Kind.MOB, "minecraft:mob_attack", dealt + 3, 3, 0, 0, 0, 0, dealt, left, false);
    }

    public static void testFightNow() {
        HitLog log = new HitLog(10_000);
        UUID u = UUID.randomUUID();
        eq("[Nothing hurt you in the last 10 seconds. You have 10❤.]", log.fight(u, 5000, 20, 0).lines(true, true).toString());
        log.sample(u, 0, 20, 0, 20);
        log.add(u, mobHit(1000, "Zombie", 6, 14));
        log.sample(u, 1100, 14, 0, 20);
        log.sample(u, 2000, 16, 0, 20);
        log.add(u, mobHit(3000, "Skeleton", 4, 12));
        log.add(u, mobHit(4000, "Zombie", 4, 8));
        log.sample(u, 4100, 8, 0, 20);
        log.effects(u, 4100, fx(new Effect("minecraft:strength", null, 2, 80_000)));
        Fight f = log.fight(u, 5000, 8, 0);
        eq(2f, f.healed());
        eq(14f, f.taken());
        List<String> l = new java.util.ArrayList<String>();
        for (Fight.Line x : f.lines(true, false)) l.add(x.kind + " " + x.text);
        eq("[TITLE In the last 10 seconds: 3 hits, 7❤ lost, 1❤ healed. You have 4❤ left., HIT Zombie: 2 hits, -5❤, HIT Skeleton: 1 hit, -2❤, "
                + "INFO Stopped: armor 4.5❤., INFO You have Strength II (1:20)., WARNING At this pace you have about 3 seconds left.]", l.toString());
        eq("", log.fight(u, 7500, 8, 0).pace()); // nothing for a while
        eq(3, log.fight(u, 5000, 8, 0).data.hits.size()); // looking changes nothing
        eq(1, log.fight(u, 13_500, 20, 0).data.hits.size()); // only the window
        eq(0, log.fight(u, 14_500, 20, 0).data.hits.size());
        yes(log.last(u) == null, "looking is not a death");
        eq(3, log.onDeath(u, "Steve", "x", 5000, null).hits.size());
    }

    public static void testFightNumbers() {
        HitLog log = new HitLog(10_000);
        UUID u = UUID.randomUUID();
        for (int i = 0; i < 6; i++) log.add(u, mobHit(1000 + i * 100, "Mob " + i, 1 + i * 0.1F, 19 - i));
        log.add(u, new Hit(1700, "Steve", "", Hit.Kind.PLAYER, "x", 7, 0, 0, 0, 0, 7, 0, 13, false));
        List<Fight.Line> l = log.fight(u, 1700, 13.333334F, 4).lines(true, true);
        yes(l.get(0).text.endsWith("You have 6.7❤ + 2❤ gold left."), l.get(0).text);
        eq("Mob 5: 1 hit, -0.8❤", l.get(1).text);
        eq("and 3 more: -1.1❤", l.get(5).text);
        yes(l.get(6).text.contains("shield 3.5❤"), l.get(6).text);
        yes(log.fight(u, 1700, 0.05F, 0).lines(true, true).get(0).text.endsWith("You have 0.1❤ left."), "never 0 for someone alive");
        yes(log.fight(u, 1700, 13, 0).lines(false, true).get(0).text.endsWith("You have 13 left."), "points");
    }

    public static void testCloseCall() {
        HitLog log = new HitLog(10_000);
        UUID u = UUID.randomUUID();
        log.sample(u, 0, 20, 0, 20);
        log.add(u, mobHit(1000, "Zombie", 8, 12));
        log.add(u, mobHit(2000, "Creeper", 10, 2));
        log.sample(u, 2100, 2, 0, 20);
        yes(log.closeCall(u, 6900, 4) == null, "the fight is not over yet");
        log.add(u, mobHit(6950, "Zombie", 2, 3)); // healed a little, hit again: still the same fight
        yes(log.closeCall(u, 11_000, 4) == null, "still fighting");
        Fight f = log.closeCall(u, 11_950, 4);
        eq("Close call! 1❤ left after Creeper.", f.closeCall(true));
        eq("Close call! 2 left after Creeper.", f.closeCall(false));
        eq("In 10 seconds: 2 hits, 9❤ lost. You had 1❤ left.\nCreeper: 1 hit, -5❤\nZombie: 1 hit, -4❤\nStopped: armor 3❤.", f.details(true, false));
        eq("Your last close call, 9 s ago: 1❤ left after Creeper.".replace("9 s ago", "just now"), f.closeCallAgo(11_000, true));
        yes(log.closeCall(u, 12_000, 4) == null, "only once");
        yes(log.lastCloseCall(u) == f, "kept for /db close");
        log.add(u, mobHit(20_000, "Zombie", 2, 2));
        yes(log.closeCall(u, 26_000, 4) == null, "at most one a minute");
        log.add(u, mobHit(90_000, "Zombie", 2, 5));
        yes(log.closeCall(u, 96_000, 4) == null, "2.5 hearts is not close with the setting at 2");
        log.add(u, mobHit(100_000, "Zombie", 2, 5));
        eq("Close call! 2.5❤ left after Zombie.", log.closeCall(u, 106_000, 10).closeCall(true));
        log.add(u, mobHit(200_000, "Zombie", 2, 1));
        yes(log.closeCall(u, 206_000, new RecapConfig().closePoints()) != null, "on by default");
        RecapConfig off = new RecapConfig();
        off.closeCalls = false;
        log.add(u, mobHit(300_000, "Zombie", 2, 1));
        yes(log.closeCall(u, 306_000, off.closePoints()) == null, "turned off");
        log.add(u, mobHit(400_000, "Zombie", 2, 1));
        log.onDeath(u, "Steve", "x", 401_000, null);
        yes(log.closeCall(u, 406_000, 4) == null, "a death is not a close call");
        log.add(u, mobHit(500_000, "Creeper", 30, 0)); // a totem
        eq("Close call! A hit by Creeper should have killed you.", log.closeCall(u, 506_000, 4).closeCall(true));
        log.add(u, new Hit(600_000, "Zombie", "", Hit.Kind.MOB, "x", 5, 0, 0, 0, 0, 5, 0, 1, false));
        yes(log.closeCall(u, 606_000, 4) == null, "a blocked hit is not a close call");
        log.forget(u);
        yes(log.lastCloseCall(u) == null, "gone when they leave");
    }

    /** Steve and Alex are online. */
    private static final UUID STEVE = new UUID(0, 1), ALEX = new UUID(0, 2);
    private static final Shares.Players ONLINE = new Shares.Players() {
        @Override public UUID id(String name) { return name.equalsIgnoreCase("steve") ? STEVE : name.equalsIgnoreCase("alex") ? ALEX : null; }
        @Override public String name(UUID id) { return id.equals(STEVE) ? "Steve" : "Alex"; }
    };

    private static List<Recap> threeDeaths() {
        List<Recap> h = new ArrayList<Recap>();
        for (int i = 1; i <= 3; i++) {
            Recap r = new Recap("Steve", "Steve died " + i, i * 100_000L, 10_000, java.util.Collections.singletonList(
                    new Hit(i * 100_000L, "Mob " + i, "", Hit.Kind.MOB, "x", 20, 0, 0, 0, 0, 0, 20, 0, true)), null,
                    java.util.Collections.singletonList(new Drop(new Gear(Gear.Slot.MAINHAND, "minecraft:diamond", "Diamond", 0, 0, null), 3, false, "")));
            r.level = 12;
            h.add(r);
        }
        return h;
    }

    public static void testShare() {
        Shares s = new Shares();
        RecapConfig c = new RecapConfig();
        List<Recap> h = threeDeaths();
        Shares.Result a = s.share(STEVE, "Steve", h, "", ONLINE, c, 301_000);
        eq("Steve shared a death: Killed by Mob 3: 10❤ in 1 hit.", a.share.line(true));
        eq("/deathbreakdown shared 1", a.share.command());
        yes(a.share.recap.foreign && a.share.recap.drops.isEmpty() && a.share.recap.level == 0, "what was dropped stays private");
        yes(!h.get(2).foreign && h.get(2).level == 12, "their own recap isn't touched");
        eq("You just shared a death. Wait 30 seconds.", s.share(STEVE, "Steve", h, "2", ONLINE, c, 301_000).problem);
        eq("You just shared a death. Wait 1 second.", s.share(STEVE, "Steve", h, "2", ONLINE, c, 330_500).problem);
        c.shareItems = true;
        Shares.Result b = s.share(STEVE, "Steve", h, "2 with alex", ONLINE, c, 331_000);
        eq("Steve shared a death with you (2 min ago): Killed by Mob 2: 20 in 1 hit.", b.share.line(false));
        eq("Steve, just now, only for Alex: Killed by Mob 2: 10❤ in 1 hit.", b.share.listLine(332_000, true));
        yes(b.share.recap.dropCount() == 3 && b.share.recap.level == 12, "with the items when the server allows it");
        UUID eve = new UUID(0, 3);
        yes(s.get(2, eve) == null && s.get(2, ALEX) == b.share && s.get(2, STEVE) == b.share && s.get(9, ALEX) == null, "only for Alex");
        eq(1, s.visible(eve).size());
        yes(s.visible(ALEX).get(0) == b.share, "newest first");
        yes(s.tells(a.share, eve) && !s.tells(b.share, eve) && s.tells(b.share, ALEX), "who hears about it");
        s.hide(ALEX, true);
        yes(!s.tells(a.share, ALEX) && s.get(1, ALEX) != null, "/db shared off");
        eq("Alex doesn't want to see shared deaths right now.", s.share(STEVE, "Steve", h, "Alex", ONLINE, c, 999_000).problem);
        s.forget(ALEX);
        yes(s.tells(a.share, ALEX), "back after rejoining");
        eq("Killed by Mob 1", RecapText.summary(s.share(STEVE, "Steve", h, "@100000", ONLINE, c, 999_000).share.recap, true).split(":")[0]);
        c.shareSeconds = 0;
        for (int i = 0; i < 30; i++) yes(s.share(ALEX, "Alex", h, "everyone", ONLINE, c, 999_000 + i).share != null, "no wait");
        eq(Shares.KEPT, s.visible(ALEX).size());
        yes(s.get(1, ALEX) == null, "the oldest one is gone");
        yes(s.on("world").visible(ALEX).isEmpty() && s.on("world") == s, "another world starts empty");
    }

    public static void testShareProblems() {
        Shares s = new Shares();
        RecapConfig c = new RecapConfig();
        List<Recap> h = threeDeaths();
        eq("No death to share yet.", s.share(STEVE, "Steve", new ArrayList<Recap>(), "", ONLINE, c, 1).problem);
        eq("Bob isn't online.", s.share(STEVE, "Steve", h, "Bob", ONLINE, c, 1).problem);
        eq("Bob isn't online.", s.share(STEVE, "Steve", h, "Alex Bob", ONLINE, c, 1).problem);
        eq("That's you. /db share shows it to everyone.", s.share(STEVE, "Steve", h, "steve", ONLINE, c, 1).problem);
        eq("You have 3 deaths saved. /db history lists them.", s.share(STEVE, "Steve", h, "4", ONLINE, c, 1).problem);
        eq("You have 3 deaths saved. /db history lists them.", s.share(STEVE, "Steve", h, "0", ONLINE, c, 1).problem);
        eq("That death isn't saved any more.", s.share(STEVE, "Steve", h, "@5", ONLINE, c, 1).problem);
        yes(s.share(STEVE, "Steve", h, "3 alex", ONLINE, c, 1).share != null, "a mistake doesn't start the wait");
        c.shareDeaths = false;
        eq("Sharing deaths is turned off here.", s.share(ALEX, "Alex", h, "", ONLINE, c, 1).problem);
    }

    public static void testSomeoneElsesRecap() {
        Recap r = threeDeaths().get(0);
        r.deathNumber = 4;
        r.sessionDeaths = 2;
        r.killerDeaths = 3;
        r.effects = java.util.Collections.singletonList(new Effect("minecraft:fire_resistance", null, 1, 100, 2000, false));
        eq("Death number 4, 2 since you joined. Mob 1 killed you 3 times.", RecapText.countLine(r));
        Recap o = Shares.forOthers(r, true);
        eq("Death number 4, 2 since they joined. Mob 1 killed them 3 times.", RecapText.countLine(o));
        eq("Fire Resistance ran out 2.0s before they died.", Effects.line(o));
        eq("Their gear stopped it. They had more than they need, in their bag.", RecapText.who(o, "Your gear stopped it. You had more than you need, in your bag."));
        eq("Items they dropped", RecapText.who(o, "Items you dropped"));
        eq("Steve's death", RecapText.whose(o));
        Recap back = RecapCodec.decode(RecapCodec.encodeReplay(o));
        yes(back.foreign && back.dropCount() == 3 && back.effects.size() == 1 && back.deathNumber == 4, "travels to the client");
        yes(!RecapCodec.decode(RecapCodec.encodeReplay(r)).foreign, "your own stays yours");
        Recap bare = Shares.forOthers(new Recap("Alex", "x", 5, 10_000, r.hits), false);
        back = RecapCodec.decode(RecapCodec.encodeReplay(bare));
        yes(back.foreign && back.gear.isEmpty() && back.drops.isEmpty() && back.health.isEmpty() && back.effects.isEmpty() && back.level == 0, "also with nothing else in it");
    }

    public static void testCloseCallStats() {
        DeathStats.Counts c = new DeathStats.Counts();
        eq("", c.closeLine(true));
        yes(!c.encode().split("\n")[0].contains("\t0\t"), "nothing new in the file without a close call");
        HitLog log = new HitLog(10_000);
        UUID u = UUID.randomUUID();
        float[] left = {3, 1, 2};
        for (int i = 0; i < 3; i++) {
            log.add(u, mobHit(100_000 * (i + 1), "Mob " + i, 5, left[i]));
            c.addClose(log.closeCall(u, 100_000 * (i + 1) + 6000, 4));
        }
        eq("Close calls: 3. The closest: 0.5❤ left after Mob 1.", c.closeLine(true));
        c.total = 7;
        DeathStats.Counts back = DeathStats.Counts.decode(c.encode());
        eq(7, back.total);
        eq(c.closeLine(false), back.closeLine(false));
        yes(back.lines().contains(c.closeLine(true)), back.lines().toString());
        eq(0, DeathStats.Counts.decode("DS1\t4\n4\tLava\n").close); // a file from before 1.10.0
        eq(4, DeathStats.Counts.decode("DS1\t4\tx\ty\t\n4\tLava\n").total);
    }

    // ---- 1.12.0: all deaths in one list, search, pins ----

    private static Recap death(long t, String killer, int hits, Drop... drops) {
        List<Hit> h = new ArrayList<Hit>();
        for (int i = 0; i < hits; i++) h.add(new Hit(t - hits + 1 + i, killer, "", Hit.Kind.MOB, "minecraft:mob_attack", 5, 0, 0, 0, 0, 0, 5, 0, i == hits - 1));
        return new Recap("Steve", "Steve was slain by " + killer, t, 10_000, h, null, java.util.Arrays.asList(drops));
    }

    private static Drop drop(String name, int n, String inside) {
        return new Drop(new Gear(Gear.Slot.values()[0], "minecraft:x", name, 0, 0, null), n, false, inside);
    }

    private static List<Recap> four() {
        List<Recap> h = new ArrayList<Recap>();
        h.add(death(1000, "Zombie", 3, drop("Diamond Pickaxe", 1, "")));
        h.add(death(2000, "Creeper", 1));
        h.add(death(3000, "Iron Golem", 2, drop("Dirt", 64, ""), drop("Purple Shulker Box", 1, "12x Diamond")));
        h.add(death(4000, "Creeper", 2, drop("Torch", 5, "")));
        return h;
    }

    public static void testListSearch() {
        List<Recap> h = four();
        eq("[0, 1, 2, 3]", DeathList.rows(h, " ", false, DeathList.Sort.NEWEST).toString());
        eq("[0, 2]", DeathList.rows(h, "creepers", false, DeathList.Sort.NEWEST).toString());
        eq("[1]", DeathList.rows(h, "iron golem", false, DeathList.Sort.NEWEST).toString());
        eq("[1, 3]", DeathList.rows(h, "Diamond", false, DeathList.Sort.NEWEST).toString());
        eq("[0]", DeathList.rows(h, "torch creeper", false, DeathList.Sort.NEWEST).toString()); // every word fits something
        eq("[]", DeathList.rows(h, "torch zombie", false, DeathList.Sort.NEWEST).toString());
        eq("Dropped Diamond Pickaxe", DeathList.found(h.get(0), "diamond"));
        eq("Dropped Purple Shulker Box with it inside", DeathList.found(h.get(2), "diamond"));
        eq("", DeathList.found(h.get(1), "creeper"));
        eq("2 of 4 deaths", DeathList.count(2, h));
        eq("None of your 4 saved deaths match \"x\".", DeathList.findTitle(0, h, " x "));
    }

    public static void testListSort() {
        List<Recap> h = four();
        eq("[3, 2, 1, 0]", DeathList.rows(h, "", false, DeathList.Sort.OLDEST).toString());
        eq("[1, 0, 3, 2]", DeathList.rows(h, "", false, DeathList.Sort.ITEMS).toString());
        eq("[3, 0, 1, 2]", DeathList.rows(h, "", false, DeathList.Sort.HITS).toString());
        eq("[0, 2, 1, 3]", DeathList.rows(h, "", false, DeathList.Sort.KILLER).toString());
        DeathList.Sort s = DeathList.Sort.NEWEST;
        for (int i = 0; i < DeathList.Sort.values().length; i++) s = s.next();
        eq(DeathList.Sort.NEWEST, s);
        eq("Iron Golem, 1 min ago", DeathList.title(h.get(2), 63_000));
        eq("2 hits, 65 items lost", DeathList.info(h.get(2)));
        eq("1 hit", DeathList.info(h.get(1)));
        yes(DeathList.tooltip(h.get(2), "diamond", true).toString().contains("with it inside"), "tooltip says what was found");
        yes(DeathList.chatLine(h.get(0), 4, "diamond", 5000, true).endsWith("Dropped Diamond Pickaxe."), "chat line");
    }

    public static void testPins() throws Exception {
        HitLog log = new HitLog(10_000);
        log.setHistorySize(2);
        UUID id = UUID.randomUUID();
        eq("No deaths saved yet.", DeathList.pin(log, id, "", true).text);
        log.restore(id, new ArrayList<Recap>(four().subList(0, 2)));
        DeathList.Result a = DeathList.pin(log, id, "@1000", true);
        yes(a.changed != null && a.text.startsWith("Pinned: Zombie, "), a.text);
        yes(DeathList.pin(log, id, "2", true).text.startsWith("Already pinned"), "twice");
        yes(DeathList.pin(log, id, "3", true).changed == null && DeathList.pin(log, id, "x", true).changed == null && DeathList.pin(log, id, "@7", true).changed == null, "no such death");
        for (int i = 0; i < 4; i++) log.onDeath(id, "Steve", "m" + i, 5000 + i, hit(5000 + i, "Lava", 5, 5));
        List<Recap> h = log.history(id);
        eq(3, h.size()); // the pinned one, plus the newest two
        eq(1000L, h.get(0).timeMs);
        eq("[2]", DeathList.rows(h, "", true, DeathList.Sort.NEWEST).toString());
        eq("3 deaths, 1 pinned", DeathList.count(3, h));
        // saved and loaded again
        List<Recap> back = RecapStore.decodeAll(RecapStore.encodeAll(h));
        yes(back.get(0).pinned && !back.get(1).pinned, "pins are saved");
        // unpinned: goes with the next death
        yes(DeathList.pin(log, id, "3", false).changed != null && log.history(id).size() == 3, "unpin");
        yes(DeathList.pin(log, id, "", false).text.startsWith("That one isn't pinned"), "unpin twice");
        log.onDeath(id, "Steve", "m", 6000, hit(6000, "Lava", 5, 5));
        eq(2, log.history(id).size());
        // no more than 10
        log.setHistorySize(50);
        for (int i = 0; i < 12; i++) log.onDeath(id, "Steve", "m", 7000 + i, hit(7000 + i, "Lava", 5, 5));
        for (int i = 1; i <= 10; i++) yes(DeathList.pin(log, id, "" + i, true).changed != null, "pin " + i);
        yes(DeathList.pin(log, id, "11", true).text.startsWith("You can pin 10"), "the 11th");
    }

    public static void testListPackets() {
        Recap r = death(1000, "Zombie", 1);
        r.pinned = true;
        String s = RecapCodec.encodeList(r);
        yes(RecapCodec.isList(s) && RecapCodec.knowsList(s) && RecapCodec.decode(s).pinned, "list packet");
        eq(Boolean.FALSE, RecapCodec.isDeath(s));
        yes(!RecapCodec.isList(RecapCodec.encodeReplay(r)) && RecapCodec.knowsList(RecapCodec.encodeReplay(r)), "replay packet");
        String old = "DB1\nSteve\tx\t1000\t10000\tR\n"; // from before 1.12.0
        yes(!RecapCodec.isList(old) && !RecapCodec.knowsList(old) && !RecapCodec.decode(old).pinned && !RecapCodec.knowsList(null), "old packet");
    }

    public static void testHealedAndHitInOneMoment() {
        HitLog log = new HitLog(10_000);
        UUID id = UUID.randomUUID();
        log.sample(id, 1000, 20, 0, 20);
        log.add(id, new Hit(2000, "Lava", "", Hit.Kind.ENVIRONMENT, "lava", 8, 0, 0, 0, 0, 0, 8, 12, false));
        log.sample(id, 3000, 16, 0, 20); // healed, and the last hit comes in the same millisecond
        log.add(id, new Hit(3000, "Fall", "", Hit.Kind.ENVIRONMENT, "fall", 40, 0, 0, 0, 0, 0, 16, 0, false));
        near(4, HealthLine.healed(log.onDeath(id, "Steve", "x", 3000, null).health));
    }

    // ---- 1.13.0: charts, times and records ----

    public static void testNumbers() {
        DeathStats s = new DeathStats();
        UUID id = UUID.randomUUID();
        long now = 1_800_000_000_000L, day = 86_400_000L;
        s.join(id, null, null);
        eq("[Total deaths: 0, 0 since you joined.]", s.of(id).facts(true).toString());
        yes(s.of(id).chart(DeathNumbers.View.DAYS, now).isEmpty() && s.of(id).chart(DeathNumbers.View.KILLERS, now).isEmpty(), "nothing yet");
        s.alive(id, 1000);
        for (int t = 1002; t <= 73_000; t += 2) s.alive(id, t); // an hour
        s.alive(id, 90_000); // a jump doesn't count
        Recap a = death(now - 2 * day, "Zombie", 2, drop("Dirt", 64, ""));
        a.level = 7;
        s.onDeath(id, a);
        s.alive(id, 5); // a new body after respawning
        for (int t = 7; t <= 24_005; t += 2) s.alive(id, t); // 20 minutes
        List<Hit> boom = new ArrayList<Hit>();
        boom.add(new Hit(now, "Creeper", "", Hit.Kind.EXPLOSION, "x", 43, 0, 0, 0, 0, 0, 20, 0, true));
        s.onDeath(id, new Recap("Steve", "x", now, 10_000, boom));
        s.onDeath(id, death(now, "Zombie", 1));
        for (int t = 10; t <= 1210; t += 2) s.alive(id, t); // a minute
        List<String> f = s.of(id).facts(true);
        eq("Total deaths: 3, 3 since you joined.", f.get(0));
        eq("Alive for 1 min. Your longest life: 1 h.", f.get(1));
        eq("You die about every 26 min.", f.get(2)); // 80 minutes over three lives
        eq("Biggest hit: 21.5\u2764 by Creeper.", f.get(3));
        eq("Most items lost at once: 64.", f.get(4));
        eq("Highest level lost: 7.", f.get(5));
        yes(f.get(6).startsWith("Charts and records count since 20"), f.get(6));
        List<DeathNumbers.Bar> k = s.of(id).chart(DeathNumbers.View.KILLERS, now);
        eq("Zombie 2 (67%) 1.0", k.get(0).label + " " + k.get(0).amount() + " " + k.get(0).size);
        eq("\u2588\u2588\u2588\u2588\u2588 Creeper: 1 (33%)", k.get(1).blocks() + k.get(1).text());
        eq("Mobs", s.of(id).chart(DeathNumbers.View.KINDS, now).get(0).label);
        List<DeathNumbers.Bar> d = s.of(id).chart(DeathNumbers.View.DAYS, now);
        eq(14, d.size());
        eq("Today 2, Yesterday 0", d.get(0).label + " " + d.get(0).count + ", " + d.get(1).label + " " + d.get(1).count);
        eq(1, d.get(2).count);
        eq("Yesterday: 0", d.get(1).blocks() + d.get(1).text());
        // saved, loaded and sent
        DeathStats.Counts back = DeathStats.Counts.decode(s.snapshot(id)), sent = DeathStats.Counts.decodePacket(s.of(id).encodePacket());
        eq(s.of(id).encode(), back.encode());
        eq(f.toString(), sent.facts(true).toString());
        eq(null, DeathStats.Counts.decodePacket("DB1\nx\ny"));
        eq(null, DeathStats.Counts.decodePacket(null));
        // an older version reads "count, tab, killer" and skips what isn't a number
        for (String line : s.snapshot(id).split("\n")) if (line.startsWith("+")) yes(!line.split("\t")[0].matches("\\+?[0-9]+"), line);
        DeathStats.Counts junk = DeathStats.Counts.decode("DS1\t2\n2\tLava\n+life\tx\n+kind\tNOPE\t3\n+day\t1\n+new\t1\n+best\t1\t2\t-3\t\n");
        eq(2, junk.by("Lava"));
        yes(!junk.facts(true).isEmpty(), "junk is skipped");
    }

    public static void testNumbersFromOlderVersions() throws Exception {
        File dir = Files.createTempDirectory("dbstats13").toFile();
        UUID id = UUID.randomUUID();
        Files.write(DeathStats.fileFor(dir, id).toPath(), "DS1\t9\n9\tCreeper\n".getBytes("UTF-8"));
        DeathStats s = new DeathStats();
        s.join(id, dir, four());
        eq(9, s.of(id).total); // not counted twice
        eq(4, s.of(id).chart(DeathNumbers.View.KINDS, 5000).get(0).count);
        yes(s.of(id).lines(true).contains("Most items lost at once: 65."), "records from the saved deaths: " + s.of(id).lines(true));
        yes(DeathStats.fileFor(dir, id).delete() && dir.delete(), "cleaned up");
        yes(RecapCodec.knowsCharts(RecapCodec.encodeReplay(four().get(0))), "says it has charts");
        eq(DeathNumbers.View.DAYS, DeathNumbers.View.of(" Days"));
        eq(null, DeathNumbers.View.of("x"));
        eq("59 s, 1 min, 2 h, 2 h 5 min", DeathNumbers.time(59_999) + ", " + DeathNumbers.time(60_000) + ", " + DeathNumbers.time(7_200_000) + ", " + DeathNumbers.time(7_500_000));
    }

    /** The statistics screen in a small and a big window: nothing outside of it, no text on other text. */
    public static void testChartLayout() {
        final DeathStats st = new DeathStats();
        UUID id = UUID.randomUUID();
        long now = 1_800_000_000_000L;
        String[] who = {"Zombie", "Creeper", "An extremely long name of some modded boss monster", "Lava", "Fall", "Skeleton", "Bee", "Witch", "Blaze", "Ghast", "Husk", "Wolf"};
        for (int i = 0; i < 60; i++) st.onDeath(id, death(now - i * 7_000_000L, who[i * 7 % who.length], 1 + i % 3, drop("Dirt", 64, "")));
        for (final int[] size : new int[][]{{320, 240}, {427, 240}, {640, 360}, {960, 540}}) {
            for (DeathNumbers.View v : DeathNumbers.View.values()) {
                final List<int[]> texts = new ArrayList<int[]>();
                int n = ChartLayout.draw(new ChartLayout.Pen() {
                    @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
                        yes(x0 >= 0 && x1 <= size[0] && x0 < x1 && y0 >= 48 && y1 <= size[1] - 32 && y0 < y1, "bar inside " + size[0] + ": " + x0 + "," + y0 + "," + x1 + "," + y1);
                    }
                    @Override public void text(String s, int x, int y, int rgb) {
                        int[] t = {x, y, x + width(s), y + 8};
                        yes(x >= 0 && t[2] <= size[0] && y >= 48 && t[3] <= size[1] - 30, "text inside " + size[0] + ": " + s + " at " + x + "," + y);
                        for (int[] o : texts) yes(t[0] >= o[2] || o[0] >= t[2] || t[1] >= o[3] || o[1] >= t[3], "text over text at " + size[0] + ": " + s);
                        texts.add(t);
                    }
                    @Override public int width(String s) { return s.length() * 6; }
                    @Override public String cut(String s, int max) { return s.substring(0, Math.max(0, Math.min(s.length(), max / 6))); }
                }, st.of(id), v, true, new RecapConfig().palette(), size[0], 48, size[1] - 32, now);
                yes(n >= (v == DeathNumbers.View.KINDS ? 1 : size[1] == 240 ? 4 : 9), v + " at " + size[0] + ": " + n + " bars");
            }
        }
    }
}
