package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.Gear;
import com.cosmiclogic.deathbreakdown.core.Hit;
import com.cosmiclogic.deathbreakdown.core.HitLog;
import com.cosmiclogic.deathbreakdown.core.Recap;
import com.cosmiclogic.deathbreakdown.core.RecapText;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.util.UUID;

/**
 * "/deathbreakdown selftest" from the console. The CI runs it on every Paper version to check that everything
 * version-specific works there: the damage modifiers, chat components and the recap book.
 */
final class SelfTest {
    private SelfTest() {}

    static void run(DeathBreakdownPlugin plugin, CommandSender out) {
        StringBuilder report = new StringBuilder();
        try {
            HitLog log = new HitLog(10_000L);
            UUID id = UUID.randomUUID();
            long now = System.currentTimeMillis();
            log.add(id, new Hit(now - 3000, "Skeleton", "Bow", Hit.Kind.PROJECTILE, "PROJECTILE", 6, 2, 1, 0, 0, 0, 3, 17, false));
            log.add(id, new Hit(now - 1000, "Lava", "", Hit.Kind.ENVIRONMENT, "LAVA", 4, 0, 0, 0, 2, 0, 2, 15, false));
            log.add(id, new Hit(now, "Zombie", "Iron Sword", Hit.Kind.MOB, "ENTITY_ATTACK", 20, 5, 2, 1, 0, 0, 12, 0, false));
            // 1.3.0: the gear someone had on, read from real items of this version
            ItemStack helmet = new ItemStack(org.bukkit.Material.IRON_HELMET);
            helmet.setDurability((short) 65);
            helmet.addUnsafeEnchantment(protection(), 4);
            java.util.List<Gear> gear = new java.util.ArrayList<Gear>();
            gear.add(PaperGear.of(Gear.Slot.HEAD, helmet));
            gear.add(PaperGear.of(Gear.Slot.MAINHAND, new ItemStack(org.bukkit.Material.IRON_SWORD)));
            check(PaperGear.of(Gear.Slot.OFFHAND, new ItemStack(org.bukkit.Material.AIR)) == null, "empty slot is left out");
            check(gear.get(0).text().equals("Iron Helmet (Protection IV)") && gear.get(0).damage == 65 && gear.get(0).maxDamage > 100,
                    "gear: " + gear.get(0).text() + " " + gear.get(0).damage + "/" + gear.get(0).maxDamage);
            Recap r = log.onDeath(id, "Tester", "Tester was slain by Zombie", now, null, gear);
            check(com.cosmiclogic.deathbreakdown.core.RecapCodec.decode(com.cosmiclogic.deathbreakdown.core.RecapCodec.encodeReplay(r)).gear.size() == 2, "gear saved");
            check(RecapChat.hoverText(r, plugin.view).contains("Wearing Iron Helmet (Protection IV)") == plugin.view.showGear, "gear in the hover");
            // the fullest gear there can be still fits its pages
            java.util.List<Gear> full = new java.util.ArrayList<Gear>();
            java.util.List<String> ench = new java.util.ArrayList<String>();
            for (int i = 0; i < 12; i++) ench.add("Projectile Protection IV");
            for (Gear.Slot s : Gear.Slot.values()) full.add(new Gear(s, "minecraft:netherite_boots", "A very long item name someone typed at an anvil", 5, 481, ench));
            java.util.List<String> gearPages = RecapBook.gearPages(new Recap("Tester", "x", now, 10_000, r.hits, full), plugin.view);
            check(gearPages.size() >= 2 && gearPages.size() <= 6, "gear pages = " + gearPages.size());
            for (String page : gearPages) check(RecapBook.lines(page) <= RecapBook.PAGE_LINES, "gear page fits: " + page.replace('\n', '/'));
            report.append("gear ok; ");
            // 1.7.0: what someone drops, with the inside of a shulker box, in chat and in the book
            ItemStack box = new ItemStack(org.bukkit.Material.valueOf("PURPLE_SHULKER_BOX"));
            org.bukkit.inventory.meta.BlockStateMeta boxMeta = (org.bukkit.inventory.meta.BlockStateMeta) box.getItemMeta();
            org.bukkit.block.ShulkerBox inBox = (org.bukkit.block.ShulkerBox) boxMeta.getBlockState();
            inBox.getInventory().addItem(new ItemStack(org.bukkit.Material.TORCH, 5));
            boxMeta.setBlockState(inBox);
            box.setItemMeta(boxMeta);
            java.util.List<com.cosmiclogic.deathbreakdown.core.Drop> lost = new java.util.ArrayList<com.cosmiclogic.deathbreakdown.core.Drop>();
            lost.add(PaperGear.drop(new ItemStack(org.bukkit.Material.DIRT, 64), false));
            lost.add(PaperGear.drop(new ItemStack(org.bukkit.Material.DIRT, 20), false));
            lost.add(PaperGear.drop(box, false));
            lost = com.cosmiclogic.deathbreakdown.core.Drop.merge(lost);
            check(lost.size() == 2 && "5x Torch".equals(lost.get(0).inside) && "84x Dirt".equals(lost.get(1).label()), "drops: " + lost.get(0).lines());
            Recap died = new Recap("Tester", "x", now, 10_000, r.hits, gear, lost);
            died.level = 23;
            check(RecapChat.hoverText(died, plugin.view).contains("84x Dirt") == plugin.view.showDrops, "drops in the hover");
            boolean dropPage = false;
            for (String page : RecapBook.pages(died, plugin.view)) dropPage |= page.contains("84x Dirt") && page.contains("level 23");
            check(dropPage == plugin.view.showDrops, "drops in the book");
            java.util.List<com.cosmiclogic.deathbreakdown.core.Drop> full41 = new java.util.ArrayList<com.cosmiclogic.deathbreakdown.core.Drop>();
            for (int i = 0; i < 41; i++) full41.add(new com.cosmiclogic.deathbreakdown.core.Drop(new Gear(Gear.Slot.MAINHAND, "minecraft:dirt",
                    "A very long item name someone typed at an anvil " + i, 0, 0, null), 64, false, "64x Something with a long name, 64x Something else with a long name"));
            java.util.List<String> dropPages = RecapBook.dropPages(new Recap("Tester", "x", now, 10_000, r.hits, null, full41), plugin.view);
            check(dropPages.size() == 6, "drop pages = " + dropPages.size());
            for (String page : dropPages) check(RecapBook.lines(page) <= RecapBook.PAGE_LINES, "drop page fits: " + page.replace('\n', '/'));
            check(PaperMarker.despawnTicks("world") > 0, "item-despawn-rate");
            report.append("drops ok (items stay ").append(PaperMarker.despawnTicks("world") / 20).append(" s); ");
            // 1.8.0: the health graph, in chat and in the book
            com.cosmiclogic.deathbreakdown.core.HitLog hl = new com.cosmiclogic.deathbreakdown.core.HitLog(10_000);
            java.util.UUID someone = java.util.UUID.randomUUID();
            hl.sample(someone, now - 6000, 20, 0, 20);
            hl.add(someone, new com.cosmiclogic.deathbreakdown.core.Hit(now - 4000, "Zombie", "", com.cosmiclogic.deathbreakdown.core.Hit.Kind.MOB, "x", 8, 0, 0, 0, 0, 0, 8, 12, false));
            hl.sample(someone, now - 3000, 14, 0, 20);
            hl.add(someone, new com.cosmiclogic.deathbreakdown.core.Hit(now, "Zombie", "", com.cosmiclogic.deathbreakdown.core.Hit.Kind.MOB, "x", 14, 0, 0, 0, 0, 0, 14, 0, false));
            Recap fight = hl.onDeath(someone, "Tester", "x", now, null);
            com.cosmiclogic.deathbreakdown.core.RecapConfig hearts = new com.cosmiclogic.deathbreakdown.core.RecapConfig();
            check(RecapChat.hoverText(fight, hearts).contains("You got 1❤ back"), "healing in the hover");
            java.util.List<com.cosmiclogic.deathbreakdown.core.HealthLine.Row> rows = com.cosmiclogic.deathbreakdown.core.HealthLine.rows(fight, true);
            check(rows.size() >= 5 && RecapChat.healthRow(rows.get(rows.size() - 1), hearts).contains("Zombie -7❤"), "health rows: " + rows.size());
            boolean healthPage = false;
            for (String page : RecapBook.pages(fight, hearts)) healthPage |= page.contains("Your health") && page.contains("back on the way") && RecapBook.lines(page) <= RecapBook.PAGE_LINES;
            check(healthPage, "health in the book");
            report.append("health ok; ");
            // 1.9.0: potion effects and potion names, read from this server's own classes
            java.util.List<com.cosmiclogic.deathbreakdown.core.Effect> fx = PaperEffects.read(java.util.Arrays.asList(
                    new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION, 1200, 1),
                    new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.POISON, 80, 0)));
            check(fx.size() == 2 && "minecraft:night_vision".equals(fx.get(0).id) && "Night Vision II (1:00)".equals(fx.get(0).text())
                    && fx.get(1).kind() == -1, "effects = " + (fx.isEmpty() ? "none" : fx.get(0).id + " " + fx.get(0).text()));
            hl.effects(someone, now + 5000, java.util.Collections.singletonList(new com.cosmiclogic.deathbreakdown.core.Effect("FIRE_RESISTANCE", null, 1, 100)));
            hl.effects(someone, now + 6000, fx);
            hl.add(someone, new com.cosmiclogic.deathbreakdown.core.Hit(now + 8000, "Lava", "", com.cosmiclogic.deathbreakdown.core.Hit.Kind.ENVIRONMENT, "LAVA", 20, 0, 0, 0, 0, 0, 20, 0, false));
            Recap brewed = hl.onDeath(someone, "Tester", "x", now + 8000, null);
            String had = "You had Night Vision II (1:00), Poison (0:04). Fire Resistance ran out 2.0s before you died.";
            check(RecapChat.hoverText(brewed, hearts).contains(had), "effects in the hover: " + com.cosmiclogic.deathbreakdown.core.Effects.line(brewed));
            check(RecapChat.hoverText(brewed, hearts).contains("Your Fire Resistance ran out 2.0s before you died."), "effects tip");
            check(RecapChat.effectLine(brewed.effects.get(2), hearts).contains("Fire and lava can't hurt you."), "effects in chat");
            boolean effectPage = false;
            for (String page : RecapBook.pages(brewed, hearts)) effectPage |= page.contains(had) && RecapBook.lines(page) <= RecapBook.PAGE_LINES;
            check(effectPage, "effects in the book");
            hearts.showEffects = false;
            check(!RecapChat.hoverText(brewed, hearts).contains("Night Vision"), "effects turned off");
            hearts.showEffects = true;
            ItemStack bottle = new ItemStack(org.bukkit.Material.POTION);
            org.bukkit.inventory.meta.PotionMeta brew = (org.bukkit.inventory.meta.PotionMeta) bottle.getItemMeta();
            try {
                brew.getClass().getMethod("getBasePotionType");
                org.bukkit.inventory.meta.PotionMeta.class.getMethod("setBasePotionType", org.bukkit.potion.PotionType.class).invoke(brew, org.bukkit.potion.PotionType.FIRE_RESISTANCE);
            } catch (NoSuchMethodException old) {
                brew.setBasePotionData(new org.bukkit.potion.PotionData(org.bukkit.potion.PotionType.FIRE_RESISTANCE));
            }
            bottle.setItemMeta(brew);
            check("Potion of Fire Resistance".equals(PaperGear.of(Gear.Slot.MAINHAND, bottle).name), "potion name = " + PaperGear.of(Gear.Slot.MAINHAND, bottle).name);
            check("Splash Potion of Healing".equals(PaperEffects.potionName("SPLASH_POTION", "INSTANT_HEAL"))
                    && "Arrow of Swiftness".equals(PaperEffects.potionName("TIPPED_ARROW", "LONG_SWIFTNESS")), "potion names");
            report.append("effects ok; ");
            // 1.11.0: showing a death to others: the line, the copy without the items, "they" instead of "you", the book
            com.cosmiclogic.deathbreakdown.core.Shares shares = new com.cosmiclogic.deathbreakdown.core.Shares();
            com.cosmiclogic.deathbreakdown.core.Shares.Result shown = shares.share(someone, "Tester", java.util.Collections.singletonList(brewed), "", null, hearts, now + 9000);
            check(shown.share != null, "shared: " + shown.problem);
            check(shown.share.line(true).startsWith("Tester shared a death: Killed by Lava"), "share line = " + shown.share.line(true));
            check(RecapChat.hoverText(shown.share.recap, hearts).contains(had.replace("You had", "They had").replace("you died", "they died"))
                    && RecapChat.hoverText(shown.share.recap, hearts).contains("Their Fire Resistance ran out"), "someone else's recap");
            boolean theirPage = false;
            for (String page : RecapBook.pages(shown.share.recap, hearts)) {
                theirPage |= page.contains("Their health");
                check(!page.contains("Your ") && RecapBook.lines(page) <= RecapBook.PAGE_LINES, "a page about someone else: " + page.replace('\n', '/'));
            }
            check(theirPage, "someone else's health in the book");
            check(!shares.share(someone, "Tester", java.util.Collections.singletonList(brewed), "", null, hearts, now + 9000).problem.isEmpty(), "the wait between shares");
            check(plugin.view.shareDeaths && !plugin.view.shareItems && plugin.view.shareSeconds == 30, "share settings from config.yml");
            try {
                StringBuilder all = new StringBuilder();
                for (BaseComponent part : RecapChat.share(shown.share, hearts)) all.append(part.toPlainText());
                check(all.toString().contains("] Tester shared a death: ") && all.toString().endsWith(" [Open]"), "share in chat: " + all);
            } catch (NoClassDefFoundError e) {
                report.append("(plain text) ");
            }
            report.append("share ok; ");
            // 1.10.0: the same for someone still alive, a close call in chat, and the count in the stats file
            com.cosmiclogic.deathbreakdown.core.HitLog alive = new com.cosmiclogic.deathbreakdown.core.HitLog(10_000);
            java.util.UUID lucky = java.util.UUID.randomUUID();
            alive.sample(lucky, now - 5000, 20, 0, 20);
            alive.add(lucky, new com.cosmiclogic.deathbreakdown.core.Hit(now - 4000, "Zombie", "", com.cosmiclogic.deathbreakdown.core.Hit.Kind.MOB, "x", 9, 3, 0, 0, 0, 0, 6, 14, false));
            alive.add(lucky, new com.cosmiclogic.deathbreakdown.core.Hit(now - 1000, "Creeper", "", com.cosmiclogic.deathbreakdown.core.Hit.Kind.EXPLOSION, "x", 14, 3, 0, 0, 0, 0, 11, 3, false));
            java.util.List<com.cosmiclogic.deathbreakdown.core.Fight.Line> live = alive.fight(lucky, now, 3, 0).lines(true, false);
            check(live.size() == 5 && RecapChat.fightLine(live.get(0), hearts).endsWith("In the last 10 seconds: 2 hits, 8.5\u2764 lost. You have 1.5\u2764 left.")
                    && RecapChat.fightLine(live.get(1), hearts).endsWith("Creeper: 1 hit, -5.5\u2764") && live.get(4).text.contains("At this pace"), "fight now: " + live);
            com.cosmiclogic.deathbreakdown.core.Fight closeCall = alive.closeCall(lucky, now + 5000, 4);
            check(closeCall != null, "close call seen");
            try {
                StringBuilder told = new StringBuilder();
                for (net.md_5.bungee.api.chat.BaseComponent part : RecapChat.closeCall(closeCall, hearts)) told.append(part.toPlainText());
                check(told.toString().endsWith("Close call! 1.5\u2764 left after Creeper. [What happened]"), "close call = " + told);
            } catch (NoClassDefFoundError none) {
                // a server without that chat API gets plain text
            }
            com.cosmiclogic.deathbreakdown.core.DeathStats close = new com.cosmiclogic.deathbreakdown.core.DeathStats();
            close.join(lucky, null, null);
            close.onCloseCall(lucky, closeCall);
            check(com.cosmiclogic.deathbreakdown.core.DeathStats.save(plugin.historyDir(), lucky, close.snapshot(lucky)), "close calls saved");
            close.join(lucky, plugin.historyDir(), null);
            check("Close calls: 1. The closest: 1.5\u2764 left after Creeper.".equals(close.of(lucky).closeLine(true)), "close calls loaded back");
            check(com.cosmiclogic.deathbreakdown.core.DeathStats.fileFor(plugin.historyDir(), lucky).delete(), "close call file removed");
            check(plugin.onTabComplete(out, plugin.getCommand("deathbreakdown"), "db", new String[]{"clo"}).contains("close"), "tab complete close");
            report.append("close call ok; ");
            check(r.hits.size() == 3 && r.finalBlow().finalBlow, "recap built");
            report.append("recap ok; ");

            String summary = RecapText.summary(r, true);
            check(summary.startsWith("Killed by Zombie (Iron Sword)"), "summary: " + summary);

            report.append("damage parts ").append(PaperDamage.mode()).append("; ");

            try {
                BaseComponent[] c = RecapChat.build(r, plugin.view);
                check(c.length > 0, "chat components");
                report.append("chat components ok; ");
            } catch (NoClassDefFoundError e) {
                report.append("chat components unavailable (plain text fallback); ");
            }

            ItemStack book = RecapBook.build(r, plugin.view);
            BookMeta meta = (BookMeta) book.getItemMeta();
            int extra = meta.getPageCount() - r.hits.size() - (plugin.view.showGear ? 1 : 0); // 1.3.0: one gear page
            check(extra == 1 || extra == 2, "book pages = " + meta.getPageCount());
            // Every page fits (14 lines): the 1.1.0 tip line used to fall off the bottom of page 1.
            for (String page : RecapBook.pages(r, plugin.view)) check(RecapBook.lines(page) <= RecapBook.PAGE_LINES,
                    "page fits: " + RecapBook.lines(page) + " lines: " + page.replace('\n', '/'));
            check(RecapBook.lines("§6§lDeath Breakdown§r") == 1 && RecapBook.lines("Offline was shot by Skeleton") == 2,
                    "line estimate");
            report.append("book ").append(meta.getPageCount()).append(" pages; ");
            boolean canOpen;
            try { org.bukkit.entity.Player.class.getMethod("openBook", ItemStack.class); canOpen = true; } catch (NoSuchMethodException e) { canOpen = false; }
            report.append(canOpen ? "book opens directly" : "no openBook (chat lines instead)").append(';');

            // 1.1.0: capped hover, tip, history saved in the plugin folder, broken config values, copy link
            java.util.List<Hit> many = new java.util.ArrayList<Hit>();
            for (int i = 0; i < 30; i++) many.add(new Hit(now - 3000 + i * 100, "Bee", "", Hit.Kind.MOB, "ENTITY_ATTACK", 1, 0, 0, 0, 0, 0, 1, 20 - i * 0.5F, i == 29));
            Recap swarm = new Recap("Tester", "Tester was stung to death", now, 10_000, many);
            int lines = RecapChat.hoverText(swarm, plugin.view).split("\n").length;
            check(lines < 60, "hover fits on screen (" + lines + " lines)");
            check(!RecapText.tip(r, true).isEmpty(), "tip for the test death");
            // 1.6.0: what would have helped, with this version's own damage names
            java.util.List<Hit> burnt = new java.util.ArrayList<>();
            burnt.add(new Hit(1, "Lava", "", Hit.Kind.ENVIRONMENT, "LAVA", 20, 8, 0, 0, 0, 0, 12, 0, true));
            String help = RecapText.tip(new Recap("x", "", 1, 10_000, burnt), true);
            check("Fire Protection IV would have stopped 4.8\u2764 more.".equals(help), "tip for lava: " + help);
            report.append("tip ok; ");
            report.append("hover capped (").append(lines).append(" lines); ");

            HitLog hist = new HitLog(10_000L);
            hist.setHistorySize(3);
            for (int i = 0; i < 5; i++) {
                hist.add(id, new Hit(now + i, "Lava", "", Hit.Kind.ENVIRONMENT, "LAVA", 4, 0, 0, 0, 0, 0, 4, 0, false));
                hist.onDeath(id, "Tester", "death " + i, now + i, null);
            }
            java.util.List<Recap> h = hist.history(id);
            check(h.size() == 3 && "death 4".equals(h.get(2).deathMessage), "history keeps the newest 3");
            java.io.File dir = new java.io.File(plugin.getDataFolder(), "selftest-history");
            UUID tmp = UUID.randomUUID();
            check(com.cosmiclogic.deathbreakdown.core.RecapStore.save(dir, tmp, h), "history saved");
            check(com.cosmiclogic.deathbreakdown.core.RecapStore.load(dir, tmp).size() == 3, "history loaded back");
            check(com.cosmiclogic.deathbreakdown.core.RecapStore.fileFor(dir, tmp).delete() && dir.delete(), "test files removed");
            // 1.4.0: death stats, saved next to the history
            com.cosmiclogic.deathbreakdown.core.DeathStats st = new com.cosmiclogic.deathbreakdown.core.DeathStats();
            st.join(tmp, dir, h); // no stats file yet: starts from the saved recaps
            st.onDeath(tmp, r);
            check(com.cosmiclogic.deathbreakdown.core.DeathStats.save(dir, tmp, st.snapshot(tmp)), "stats saved");
            st.join(tmp, dir, null);
            check(st.of(tmp).total == 4 && st.of(tmp).session == 0 && st.of(tmp).by("Lava") == 3, "stats loaded back: " + st.of(tmp).lines());
            check(com.cosmiclogic.deathbreakdown.core.DeathStats.fileFor(dir, tmp).delete() && dir.delete(), "stats files removed");
            String line = "Death number 4, 1 since you joined.";
            check(RecapChat.hoverText(r, plugin.view).contains(line) == plugin.view.showDeathCount, "death count in the hover");
            boolean inBook = false;
            for (String page : RecapBook.pages(r, plugin.view)) {
                inBook |= page.contains(line);
                check(RecapBook.lines(page) <= RecapBook.PAGE_LINES, "page with the death count fits: " + page.replace('\n', '/'));
            }
            check(inBook == plugin.view.showDeathCount, "death count in the book");
            report.append("stats ok; ");
            report.append("history + save ok; ");
            // 1.5.0: /db history <cause> and tab complete
            check(com.cosmiclogic.deathbreakdown.core.DeathFilter.newestFirst(h, "lava").size() == 3
                    && com.cosmiclogic.deathbreakdown.core.DeathFilter.newestFirst(h, "creepers").isEmpty()
                    && com.cosmiclogic.deathbreakdown.core.DeathFilter.matches(r, r.finalBlow().source), "death filter");
            check("[Golem]".equals(DeathBreakdownPlugin.rest(java.util.Arrays.asList("Iron Golem", "Lava"), "iron").toString())
                    && DeathBreakdownPlugin.rest(java.util.Arrays.asList("Iron Golem", "Lava"), "").size() == 2, "cause suggestions");
            org.bukkit.command.PluginCommand cmd = plugin.getCommand("deathbreakdown");
            java.util.List<String> tab = cmd.tabComplete(org.bukkit.Bukkit.getConsoleSender(), "db", new String[]{"h"});
            check(tab.contains("help") && tab.contains("history") && !tab.contains("stats"), "tab complete: " + tab);
            report.append("filter ok; ");
            // 1.12.0: a pinned death survives the ones after it, in the file too, and can be found by what was dropped
            HitLog pins = new HitLog(10_000);
            pins.setHistorySize(1);
            pins.onDeath(tmp, "Tester", "lost it all", now - 60_000, new Hit(now - 60_000, "Lava", "", Hit.Kind.ENVIRONMENT, "lava", 20, 0, 0, 0, 0, 0, 20, 0, true), null,
                    java.util.Collections.singletonList(PaperGear.drop(new org.bukkit.inventory.ItemStack(org.bukkit.Material.DIAMOND, 5), false)));
            com.cosmiclogic.deathbreakdown.core.DeathList.Result pinned = com.cosmiclogic.deathbreakdown.core.DeathList.pin(pins, tmp, "", true);
            check(pinned.text.startsWith("Pinned: Lava, 1 min ago"), "pin = " + pinned.text);
            for (int i = 0; i < 3; i++) pins.onDeath(tmp, "Tester", "x", now + i, new Hit(now, "Creeper", "", Hit.Kind.MOB, "mob", 20, 0, 0, 0, 0, 0, 20, 0, true));
            check(com.cosmiclogic.deathbreakdown.core.RecapStore.save(dir, tmp, pins.history(tmp)), "pins saved");
            java.util.List<Recap> kept = com.cosmiclogic.deathbreakdown.core.RecapStore.load(dir, tmp);
            check(kept.size() == 2 && kept.get(0).pinned && com.cosmiclogic.deathbreakdown.core.DeathList.rows(kept, "diamond", true,
                    com.cosmiclogic.deathbreakdown.core.DeathList.Sort.NEWEST).size() == 1, "pinned death kept: " + kept.size());
            check(com.cosmiclogic.deathbreakdown.core.RecapStore.fileFor(dir, tmp).delete() && dir.delete(), "pin files removed");
            net.md_5.bungee.api.chat.BaseComponent[] row = RecapChat.historyLine(kept.get(0), 2, "diamond", plugin.view);
            String text = net.md_5.bungee.api.chat.TextComponent.toPlainText(row);
            check(text.startsWith("2. \u2605 1 min ago: Killed by Lava") && text.contains("Dropped 5x Diamond.") && text.endsWith(" [unpin]")
                    && ("/deathbreakdown unpin @" + (now - 60_000)).equals(row[1].getClickEvent().getValue()), "line in the list: " + text);
            report.append("pins ok; ");
            // 1.13.0: kinds, days, time alive and records: counted, saved, and a chart in chat
            com.cosmiclogic.deathbreakdown.core.DeathStats ns = new com.cosmiclogic.deathbreakdown.core.DeathStats();
            ns.join(tmp, null, null);
            for (int t = 100; t <= 72_100; t += 2) ns.alive(tmp, t);
            ns.onDeath(tmp, r);
            check(com.cosmiclogic.deathbreakdown.core.DeathStats.save(dir, tmp, ns.snapshot(tmp)), "numbers saved");
            ns.join(tmp, dir, null);
            String numbers = ns.of(tmp).facts(true).toString();
            check(numbers.contains("Your longest life: 1 h.") && numbers.contains("Biggest hit: 10\u2764 by Zombie."), "numbers loaded back: " + numbers);
            String bar = org.bukkit.ChatColor.stripColor(com.cosmiclogic.logiclib.paper.LogicText.color(RecapChat.chartLine(ns.of(tmp).chart(com.cosmiclogic.deathbreakdown.core.DeathNumbers.View.KINDS, now).get(0), plugin.view)));
            check(bar.equals("\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588 Mobs: 1 (100%)"), "chart line: " + bar);
            check(com.cosmiclogic.deathbreakdown.core.DeathStats.fileFor(dir, tmp).delete() && dir.delete(), "numbers file removed");
            report.append("numbers ok; ");

            org.bukkit.configuration.file.YamlConfiguration bad = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                    new java.io.StringReader("window-seconds: banana\nhearts: maybe\nhistory-size: 999\n"));
            bad.setDefaults(plugin.getConfig().getDefaults());
            check(com.cosmiclogic.logiclib.paper.LogicConfigs.problems(bad).size() == 2, "LogicLib reports 2 wrong types: "
                    + com.cosmiclogic.logiclib.paper.LogicConfigs.problems(bad));
            check(bad.getInt("window-seconds", 10) == 10, "bad number falls back to 10");
            check(bad.getBoolean("hearts", true), "bad true/false falls back");
            java.util.List<String> saved = new java.util.ArrayList<String>(plugin.problems);
            check(plugin.range(bad, "history-size", 5, 1, com.cosmiclogic.deathbreakdown.core.DeathList.MAX_KEPT) == 50, "history-size clamped to 50");
            plugin.problems.clear();
            plugin.problems.addAll(saved);
            check(DeathBreakdownPlugin.atLeast("0.2.0", "0.2.0") && DeathBreakdownPlugin.atLeast("0.10.1", "0.2.0")
                    && DeathBreakdownPlugin.atLeast("1.0", "0.2.0") && !DeathBreakdownPlugin.atLeast("0.1.0", "0.2.0")
                    && !DeathBreakdownPlugin.atLeast("none", "0.2.0"), "LogicLib version check");
            report.append("broken config ok; ");

            report.append(SettingsSelfTest.run(plugin));

            boolean copy = RecapChat.copyLink("x", "y", "z") != null;
            report.append(copy ? "copy link ok; " : "no copy links before 1.15 (text instead); ");

            plugin.getLogger().info("Death Breakdown selftest PASS: " + report);
            if (!(out instanceof org.bukkit.command.ConsoleCommandSender)) out.sendMessage("Death Breakdown selftest PASS: " + report);
        } catch (Throwable t) {
            plugin.getLogger().severe("Death Breakdown selftest FAIL: " + t);
            t.printStackTrace();
            if (!(out instanceof org.bukkit.command.ConsoleCommandSender)) out.sendMessage("Death Breakdown selftest FAIL: " + t);
        }
    }

    @SuppressWarnings("deprecation")
    private static org.bukkit.enchantments.Enchantment protection() {
        for (org.bukkit.enchantments.Enchantment e : org.bukkit.enchantments.Enchantment.values()) {
            if (PaperGear.enchant(e, 4).equals("Protection IV")) return e;
        }
        throw new IllegalStateException("no Protection enchantment");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("check failed: " + what);
    }
}
