package com.cosmiclogic.deathbreakdown.paper;

import com.cosmiclogic.deathbreakdown.core.DeathFilter;
import com.cosmiclogic.deathbreakdown.core.DeathList;
import com.cosmiclogic.deathbreakdown.core.DeathStats;
import com.cosmiclogic.deathbreakdown.core.Hit;
import com.cosmiclogic.deathbreakdown.core.HitLog;
import com.cosmiclogic.deathbreakdown.core.Recap;
import com.cosmiclogic.deathbreakdown.core.RecapConfig;
import com.cosmiclogic.deathbreakdown.core.RecapStore;
import com.cosmiclogic.deathbreakdown.core.RecapText;
import com.cosmiclogic.deathbreakdown.core.Shares;
import com.cosmiclogic.logiclib.paper.LogicConfigs;
import com.cosmiclogic.logiclib.paper.LogicText;
import com.cosmiclogic.logiclib.paper.LogicVersion;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Death Breakdown for Paper 1.12.2 - 26.x: the recap in chat (with hover details) or as a book. */
public final class DeathBreakdownPlugin extends JavaPlugin implements Listener {
    static final String PREFIX = "&6[Death Breakdown]&r";

    final HitLog hits = new HitLog(10_000L);
    final DeathStats stats = new DeathStats();
    /** 1.11.0: the deaths players showed to each other. */
    final Shares shares = new Shares();
    /** The server's defaults (also what the console sees). Each player's own settings: {@link #settings}. */
    RecapConfig view = new RecapConfig();
    PlayerSettings settings;
    PaperMarker marker;
    boolean chatOnDeath = true, bookOnRespawn = false;
    /** What was wrong in config.yml on the last load (shown in the console and by /db reload). */
    final List<String> problems = new ArrayList<String>();

    /** 0.2.0 keeps a broken config.yml and warns about wrong types (LR-015); 0.3.0 has the marker's particles (LR-018). */
    static final String NEEDS_LOGICLIB = "0.3.0";

    @Override
    public void onEnable() {
        Plugin lib = Bukkit.getPluginManager().getPlugin("LogicLib");
        String libVersion = lib == null ? "none" : lib.getDescription().getVersion();
        if (!atLeast(libVersion, NEEDS_LOGICLIB)) {
            getLogger().severe("Death Breakdown needs LogicLib Plugin " + NEEDS_LOGICLIB + " or newer (this server has "
                    + libVersion + "). Get it from https://www.curseforge.com/minecraft/bukkit-plugins/logiclib-plugin");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        settings = new PlayerSettings(new File(getDataFolder(), "players"));
        marker = new PaperMarker(this);
        loadSettings();
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, marker, 1L, 1L);
        Bukkit.getScheduler().runTaskTimer(this, new Runnable() { // ten times a second: healing shows in the recap too (1.8.0)
            @Override public void run() {
                long now = System.currentTimeMillis();
                for (Player p : Bukkit.getOnlinePlayers()) if (!p.isDead()) sample(p, now);
            }
        }, 1L, 2L);
        for (Player p : Bukkit.getOnlinePlayers()) loadHistory(p.getUniqueId()); // after /reload
        getLogger().info("Death Breakdown (Paper) " + getDescription().getVersion() + " running on Minecraft "
                + LogicVersion.current() + " (damage parts: " + PaperDamage.mode() + ", LogicLib " + libVersion + ")");
    }

    private static final java.lang.reflect.Method GOLD = goldMethod();

    /** Player.getAbsorptionAmount (gold hearts); servers before Minecraft 1.15 don't have it. */
    private static java.lang.reflect.Method goldMethod() {
        try {
            return Player.class.getMethod("getAbsorptionAmount");
        } catch (Throwable old) {
            return null;
        }
    }

    private void sample(Player p, long now) {
        stats.alive(p.getUniqueId(), p.getTicksLived());
        hits.sample(p.getUniqueId(), now, (float) p.getHealth(), gold(p), p.getFoodLevel());
        hits.effects(p.getUniqueId(), now, PaperEffects.read(p.getActivePotionEffects()));
        RecapConfig v = settings.of(p.getUniqueId());
        com.cosmiclogic.deathbreakdown.core.Fight f = hits.closeCall(p.getUniqueId(), now, v.closePoints());
        if (f == null) return;
        stats.onCloseCall(p.getUniqueId(), f); // 1.10.0: got out with almost no health left
        saveHistory(p.getUniqueId());
        RecapChat.sendCloseCall(p, f, v);
    }

    /** Gold hearts, 0 where the server can't tell. */
    private static float gold(Player p) {
        if (GOLD == null) return 0;
        try {
            return ((Number) GOLD.invoke(p)).floatValue();
        } catch (Throwable t) {
            return 0; // shown without gold hearts
        }
    }

    /** True if version {@code have} (like "0.2.0" or "0.2.1-SNAPSHOT") is at least {@code need}. */
    static boolean atLeast(String have, String need) {
        String[] h = have.split("[^0-9]+"), n = need.split("[^0-9]+");
        for (int i = 0; i < n.length; i++) {
            int a = i < h.length && !h[i].isEmpty() ? Integer.parseInt(h[i]) : 0;
            int b = n[i].isEmpty() ? 0 : Integer.parseInt(n[i]);
            if (a != b) return a > b;
        }
        return true;
    }

    void loadSettings() {
        // LogicLib 0.2.0+: a config.yml with a YAML mistake is kept as config.yml.broken-<date>, and values of the
        // wrong type (window-seconds: banana) are logged; getInt/getBoolean with a default then use the default.
        FileConfiguration c = LogicConfigs.load(this);
        problems.clear();
        problems.addAll(LogicConfigs.problems(c));
        RecapConfig v = new RecapConfig();
        v.windowSeconds = range(c, "window-seconds", 10, 1, 60);
        v.hearts = c.getBoolean("hearts", true);
        v.showArmor = c.getBoolean("show.armor", true);
        v.showEnchants = c.getBoolean("show.enchants", true);
        v.showOther = c.getBoolean("show.other", true);
        v.showHealthLeft = c.getBoolean("show.health-left", true);
        v.showGear = c.getBoolean("show.gear", true);
        v.showDrops = c.getBoolean("show.drops", true);
        v.showHealth = c.getBoolean("show.health", true);
        v.showEffects = c.getBoolean("show.effects", true);
        v.showDeathCount = c.getBoolean("show.death-count", true);
        v.showTip = c.getBoolean("show-tip", true);
        v.closeCalls = c.getBoolean("close-calls", true);
        v.closeCallHearts = range(c, "close-call-hearts", 2, 1, 5);
        v.shareDeaths = c.getBoolean("share.enabled", true);
        v.shareItems = c.getBoolean("share.items", false);
        v.shareSeconds = range(c, "share.wait-seconds", 30, 0, 300);
        v.historySize = range(c, "history-size", 5, 1, DeathList.MAX_KEPT);
        v.saveHistory = c.getBoolean("save-history", true);
        // 1.2.0: what players start with for the new settings, and the limits on what they can pick.
        PlayerSettings.readDefaults(c.getConfigurationSection("player-defaults"), v, problems);
        PlayerSettings.Limits l = new PlayerSettings.Limits();
        l.enabled = c.getBoolean("player-settings.enabled", true);
        l.allowMarker = c.getBoolean("player-settings.allow-marker", true);
        l.allowBeam = c.getBoolean("player-settings.allow-beam", true);
        l.allowActionBar = c.getBoolean("player-settings.allow-action-bar", true);
        l.allowSounds = c.getBoolean("player-settings.allow-sounds", true);
        l.maxMarkerMinutes = range(c, "player-settings.max-marker-minutes", 30, 1, 120);
        l.maxMarkerRange = range(c, "player-settings.max-marker-range", 128, 8, 256);
        l.minUpdateTicks = range(c, "player-settings.min-update-ticks", 5, 1, 40);
        double size = c.getDouble("player-settings.max-particle-size", 2.0);
        l.maxParticleSize = Math.max(0.5, Math.min(4.0, size));
        if (l.maxParticleSize != size) {
            String msg = "config.yml: 'player-settings.max-particle-size' is " + size + ", outside 0.5-4. Using " + l.maxParticleSize + ".";
            problems.add(msg);
            getLogger().warning(msg);
        }
        for (String p : problems) if (p.startsWith("config.yml: player-defaults")) getLogger().warning(p);
        view = v;
        settings.configure(v, l);
        hits.setWindowMs(v.windowMs());
        hits.setHistorySize(v.historySize);
        chatOnDeath = c.getBoolean("chat-on-death", true);
        bookOnRespawn = c.getBoolean("book-on-respawn", false);
    }

    /** A whole number kept inside lo..hi (a warning if it had to be moved). */
    int range(FileConfiguration c, String key, int def, int lo, int hi) {
        int v = c.getInt(key, def);
        int out = Math.max(lo, Math.min(hi, v));
        if (out != v) {
            String msg = "config.yml: '" + key + "' is " + v + ", outside " + lo + "-" + hi + ". Using " + out + ".";
            problems.add(msg);
            getLogger().warning(msg);
        }
        return out;
    }

    File historyDir() { return new File(getDataFolder(), "history"); }

    void loadHistory(UUID id) {
        List<Recap> saved = view.saveHistory ? RecapStore.load(historyDir(), id) : new ArrayList<Recap>();
        hits.restore(id, saved);
        stats.join(id, view.saveHistory ? historyDir() : null, saved);
    }

    /** Saves off the main thread: a few KB, but never on the tick. */
    void saveHistory(final UUID id) {
        if (!view.saveHistory) return;
        final List<Recap> snapshot = hits.history(id);
        final String numbers = stats.snapshot(id);
        final File dir = historyDir();
        Bukkit.getScheduler().runTaskAsynchronously(this, new Runnable() {
            @Override public void run() {
                boolean ok = DeathStats.save(dir, id, numbers);
                if (!RecapStore.save(dir, id, snapshot) || !ok) getLogger().warning("Couldn't save death history to " + dir);
            }
        });
    }

    /** A few hundred bytes, right now: a player leaves, or the server stops (1.13.0). */
    private void saveNumbers(UUID id) {
        if (view.saveHistory && !DeathStats.save(historyDir(), id, stats.snapshot(id))) getLogger().warning("Couldn't save death stats to " + historyDir());
    }

    @Override
    public void onDisable() {
        if (settings == null) return; // never started
        for (Player p : Bukkit.getOnlinePlayers()) saveNumbers(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Hit h = PaperDamage.toHit((Player) e.getEntity(), e);
        if (h != null) hits.add(e.getEntity().getUniqueId(), h);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        final Player p = e.getEntity();
        String msg = e.getDeathMessage();
        Hit fallback = PaperDamage.fallback(p);
        hits.effects(p.getUniqueId(), System.currentTimeMillis(), PaperEffects.read(p.getActivePotionEffects()));
        final Recap r = hits.onDeath(p.getUniqueId(), p.getName(), msg == null ? "" : msg, System.currentTimeMillis(), fallback, PaperGear.read(p), PaperGear.drops(e));
        if (!e.getKeepLevel()) r.level = p.getLevel();
        stats.onDeath(p.getUniqueId(), r);
        saveHistory(p.getUniqueId());
        marker.onDeath(p, r);
        if (!chatOnDeath) return;
        // Next tick, so the line shows under the death message.
        Bukkit.getScheduler().runTask(this, new Runnable() {
            @Override public void run() { if (p.isOnline()) RecapChat.send(p, r, settings.of(p.getUniqueId())); }
        });
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (!bookOnRespawn) return;
        final Player p = e.getPlayer();
        final Recap r = hits.last(p.getUniqueId());
        if (r == null) return;
        Bukkit.getScheduler().runTaskLater(this, new Runnable() {
            @Override public void run() { if (p.isOnline()) openBook(p, r); }
        }, 5L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        loadHistory(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        shares.forget(e.getPlayer().getUniqueId());
        saveNumbers(e.getPlayer().getUniqueId()); // how long they stayed alive so far
        hits.forget(e.getPlayer().getUniqueId()); // live hits only; the history stays for /db after rejoining
        stats.forget(e.getPlayer().getUniqueId()); // saved at every death; read again when they join
        settings.forget(e.getPlayer().getUniqueId()); // read again from their file next time
    }

    /** The book with this player's settings (and their sound); false where books can't be opened (1.12.2 / 1.13). */
    boolean openBook(Player p, Recap r) {
        RecapConfig c = settings.of(p.getUniqueId());
        boolean ok = RecapBook.open(p, r, c);
        if (ok) PaperMarker.playSound(p, c);
        return ok;
    }

    /** "[Death Breakdown]" in the player's title color. */
    String prefix(CommandSender s) {
        if (!(s instanceof Player)) return PREFIX;
        return PaperColors.col(settings.of(((Player) s).getUniqueId()), com.cosmiclogic.deathbreakdown.core.Palette.Slot.TITLE, "&6")
                + "[Death Breakdown]&r";
    }

    /** "/db settings ...": the menu, set, reset and preview. */
    private void settingsCommand(Player p, String label, String[] args) {
        if (!p.hasPermission("deathbreakdown.settings")) { LogicText.send(p, prefix(p), "&cNo permission."); return; }
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        UUID id = p.getUniqueId();
        if (sub.equals("set") && args.length >= 3) {
            if (!settings.limits.enabled) { SettingsMenu.show(p, settings, PlayerSettings.GENERAL); return; }
            StringBuilder v = new StringBuilder();
            for (int i = 3; i < args.length; i++) v.append(i > 3 ? " " : "").append(args[i]);
            String problem = settings.set(id, args[2], v.toString());
            com.cosmiclogic.deathbreakdown.core.Option o = PlayerSettings.find(args[2]);
            if (problem != null) LogicText.send(p, prefix(p), "&e" + problem);
            if (o != null) {
                SettingsMenu.show(p, settings, PlayerSettings.page(o));
                if (o.key.equals("soundOnOpen") || o.key.equals("soundKind") || o.key.equals("soundVolume")) PaperMarker.playSound(p, settings.of(id));
            }
            return;
        }
        if (sub.equals("reset")) {
            settings.reset(id);
            LogicText.send(p, prefix(p), "&aYour settings are back to the server's defaults.");
            SettingsMenu.show(p, settings, PlayerSettings.GENERAL);
            return;
        }
        if (sub.equals("preview")) {
            String page = args.length > 2 ? SettingsMenu.page(args[2]) : null;
            RecapConfig c = settings.of(id);
            Recap sample = SettingsMenu.sample();
            RecapChat.send(p, sample, c);
            if (PlayerSettings.ACTION_BAR.equals(page) || c.hudEnabled) {
                com.cosmiclogic.deathbreakdown.core.DeathSpot s = new com.cosmiclogic.deathbreakdown.core.DeathSpot(0, 64, 0, "", System.currentTimeMillis() - 95_000, "Zombie (Iron Sword)");
                RecapConfig on = c.copy();
                on.hudMinutes = 120;
                PaperMarker.actionBar(p, PaperMarker.actionBarText(s.hudLines(on, 12, "\u2197", System.currentTimeMillis()), c));
            }
            if (PlayerSettings.MARKER.equals(page)) {
                org.bukkit.Location l = p.getLocation();
                RecapConfig m = c.copy();
                if (m.markerStyle.equals("off")) m.markerStyle = "particles";
                double yaw = Math.toRadians(l.getYaw());
                com.cosmiclogic.deathbreakdown.core.DeathSpot s = new com.cosmiclogic.deathbreakdown.core.DeathSpot(
                        l.getX() - Math.sin(yaw) * 3, l.getY(), l.getZ() + Math.cos(yaw) * 3, "", 0, "");
                for (double[] pt : s.markerPoints(m)) PaperMarker.particle(p, m, pt[0], pt[1], pt[2]);
            }
            if (PlayerSettings.SOUND.equals(page)) {
                RecapConfig snd = c.copy();
                snd.soundOnOpen = true;
                PaperMarker.playSound(p, snd);
            }
            return;
        }
        String page = sub.isEmpty() ? PlayerSettings.GENERAL : SettingsMenu.page(sub);
        if (page == null) {
            LogicText.send(p, prefix(p), "&7Pages: general, colors, marker, action-bar, sound. Or /" + label + " settings set <setting> <value>.");
            return;
        }
        SettingsMenu.show(p, settings, page);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (sub.equals("help")) { help(sender, label); return true; }
        if (sub.equals("settings")) {
            if (!(sender instanceof Player)) { LogicText.send(sender, prefix(sender), "Settings are per player. The server defaults and limits are in config.yml."); return true; }
            settingsCommand((Player) sender, label, args);
            return true;
        }
        if (sub.equals("reload")) {
            if (!sender.hasPermission("deathbreakdown.reload")) { LogicText.send(sender, prefix(sender), "&cNo permission."); return true; }
            loadSettings();
            if (problems.isEmpty()) LogicText.send(sender, prefix(sender), "&aConfig reloaded.");
            else {
                LogicText.send(sender, prefix(sender), "&eConfig reloaded with " + problems.size() + " fix(es):");
                for (String p : problems) LogicText.send(sender, " &e- " + p);
            }
            return true;
        }
        if (sub.equals("selftest")) {
            if (!sender.isOp() && sender instanceof Player) { LogicText.send(sender, prefix(sender), "&cNo permission."); return true; }
            SelfTest.run(this, sender);
            return true;
        }
        if (sub.equals("player")) {
            if (!sender.hasPermission("deathbreakdown.others")) { LogicText.send(sender, prefix(sender), "&cNo permission."); return true; }
            if (args.length < 2) { LogicText.send(sender, prefix(sender), "&7Usage: /" + label + " player <name>"); return true; }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { LogicText.send(sender, prefix(sender), "&c" + args[1] + " isn't online."); return true; }
            Recap r = hits.last(target.getUniqueId());
            if (r == null) { LogicText.send(sender, prefix(sender), "&7" + target.getName() + " has no death recap yet."); return true; }
            if (sender instanceof Player) RecapChat.send((Player) sender, Shares.forOthers(r, true), settings.of(((Player) sender).getUniqueId()));
            else for (String line : RecapText.plainText(r, view.hearts).split("\n")) sender.sendMessage(line);
            return true;
        }
        if (!(sender instanceof Player)) { LogicText.send(sender, prefix(sender), "Only players have a death recap. Try /" + label + " player <name>."); return true; }
        Player p = (Player) sender;
        RecapConfig view = settings.of(p.getUniqueId());
        if (sub.equals("now") && !p.isDead()) { // 1.10.0: the last seconds of someone still alive
            long now = System.currentTimeMillis();
            sample(p, now);
            RecapChat.sendFight(p, hits.fight(p.getUniqueId(), now, (float) p.getHealth(), gold(p)), view);
            return true;
        }
        if (sub.equals("close")) {
            RecapChat.sendLastCloseCall(p, hits.lastCloseCall(p.getUniqueId()), stats.of(p.getUniqueId()), view);
            return true;
        }
        if (sub.equals("share")) {
            if (!p.hasPermission("deathbreakdown.share")) { LogicText.send(p, prefix(p), "&cNo permission."); return true; }
            share(p, join(args, args.length), view);
            return true;
        }
        if (sub.equals("shared")) { shared(p, args.length > 1 ? args[1] : "", view); return true; }
        if (sub.equals("stats")) {
            com.cosmiclogic.deathbreakdown.core.DeathNumbers.View chart = args.length > 1 ? com.cosmiclogic.deathbreakdown.core.DeathNumbers.View.of(args[1]) : null;
            if (chart != null) { // 1.13.0: one bar a line
                List<com.cosmiclogic.deathbreakdown.core.DeathNumbers.Bar> bars = stats.of(p.getUniqueId()).chart(chart, System.currentTimeMillis());
                LogicText.send(p, prefix(p), bars.isEmpty() ? "&7" + chart.title + ": nothing yet." : "&f" + chart.title);
                for (com.cosmiclogic.deathbreakdown.core.DeathNumbers.Bar b : bars) LogicText.send(p, " " + RecapChat.chartLine(b, view));
                return true;
            }
            LogicText.send(p, prefix(p), "&fYour deaths");
            for (String line : stats.of(p.getUniqueId()).lines(view.hearts)) {
                LogicText.send(p, " " + PaperColors.col(view, com.cosmiclogic.deathbreakdown.core.Palette.Slot.INFO, "&7") + line.trim());
            }
            return true;
        }
        List<Recap> history = hits.history(p.getUniqueId());
        if (history.isEmpty()) { LogicText.send(p, prefix(p), "&7No death recap yet. It appears here after you die (/" + label + " help)."); return true; }
        Recap r = history.get(history.size() - 1);
        if (sub.equals("history")) { RecapChat.sendHistory(p, history, view, join(args, args.length)); return true; }
        if (sub.equals("find") || sub.equals("pins")) { // 1.12.0
            RecapChat.sendFound(p, history, view, sub.equals("pins") ? "" : join(args, args.length), sub.equals("pins"));
            return true;
        }
        if (sub.equals("pin") || sub.equals("unpin")) {
            DeathList.Result pin = DeathList.pin(hits, p.getUniqueId(), join(args, args.length), sub.equals("pin"));
            LogicText.send(p, prefix(p), (pin.changed == null ? "&7" : "&a") + RecapChat.safe(pin.text));
            if (pin.changed != null) saveHistory(p.getUniqueId());
            return true;
        }
        if (sub.equals("show") || sub.equals("items") || sub.equals("health") || sub.equals("effects")) {
            int n = 1;
            try { n = Integer.parseInt(args.length > 1 ? args[1] : "1"); } catch (NumberFormatException ignored) {}
            if (n < 1 || n > history.size()) {
                LogicText.send(p, prefix(p), "&7You have " + history.size() + (history.size() == 1 ? " death" : " deaths") + " saved. /" + label + " history lists them.");
                return true;
            }
            r = history.get(history.size() - n);
            if (sub.equals("items")) RecapChat.sendItems(p, r, view, marker.itemsLeft(p.getUniqueId(), r));
            else if (sub.equals("health")) RecapChat.sendHealth(p, r, view);
            else if (sub.equals("effects")) RecapChat.sendEffects(p, r, view);
            else if (!openBook(p, r)) RecapChat.sendFull(p, r, view);
            return true;
        }
        if (sub.equals("copy")) { RecapChat.sendCopy(p, r, view); return true; }
        if (sub.equals("chat")) RecapChat.send(p, r, view);
        else if (!openBook(p, r)) RecapChat.sendFull(p, r, view);
        return true;
    }

    /** The other players this one knows about: someone hidden by a vanish plugin counts as not online. */
    private static List<Player> known(Player p) {
        List<Player> out = new ArrayList<Player>();
        for (Player o : Bukkit.getOnlinePlayers()) if (o.equals(p) || p.canSee(o)) out.add(o);
        return out;
    }

    /** "/db share [player] [number]" (1.11.0) */
    private void share(Player p, String typed, RecapConfig view) {
        final List<Player> known = known(p);
        // The players' own hearts setting, but the server's rules for sharing.
        Shares.Result r = shares.share(p.getUniqueId(), p.getName(), hits.history(p.getUniqueId()), typed, new Shares.Players() {
            @Override public UUID id(String name) {
                for (Player o : known) if (o.getName().equalsIgnoreCase(name)) return o.getUniqueId();
                return null;
            }
            @Override public String name(UUID id) {
                for (Player o : known) if (o.getUniqueId().equals(id)) return o.getName();
                return "?";
            }
        }, this.view, System.currentTimeMillis());
        if (r.share == null) { LogicText.send(p, prefix(p), "&7" + RecapChat.safe(r.problem)); return; }
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (!o.equals(p) && shares.tells(r.share, o.getUniqueId())) RecapChat.sendShare(o, r.share, settings.of(o.getUniqueId()));
        }
        if (r.share.to == null) RecapChat.sendShare(p, r.share, view);
        else LogicText.send(p, prefix(p), "&7You showed that death to " + r.share.toName + ".");
    }

    /** "/db shared [number|off|on]" (1.11.0) */
    private void shared(Player p, String which, RecapConfig view) {
        UUID id = p.getUniqueId();
        if (which.equalsIgnoreCase("off") || which.equalsIgnoreCase("on")) {
            boolean off = which.equalsIgnoreCase("off");
            shares.hide(id, off);
            LogicText.send(p, prefix(p), "&7" + (off ? Shares.HIDDEN : Shares.SHOWN));
        } else if (which.isEmpty()) {
            RecapChat.sendShares(p, shares.visible(id), view);
        } else {
            Shares.Share one = which.matches("[0-9]{1,9}") ? shares.get(Integer.parseInt(which), id) : null;
            if (one == null) LogicText.send(p, prefix(p), "&7" + Shares.GONE);
            else if (!openBook(p, one.recap)) RecapChat.sendFull(p, one.recap, view);
        }
    }

    /** The words after the first one, up to (not including) {@code end}. */
    static String join(String[] args, int end) {
        StringBuilder b = new StringBuilder();
        for (int i = 1; i < end; i++) b.append(i > 1 ? " " : "").append(args[i]);
        return b.toString();
    }

    /** 1.5.0: suggests the commands this player may use, what killed them for "history", and players for "player". */
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> all = new ArrayList<String>();
        if (args.length == 1) {
            java.util.Collections.addAll(all, "help", "history", "find", "pin", "unpin", "pins", "show", "items", "health", "effects", "now", "close", "stats", "shared", "chat", "book", "copy");
            if (view.shareDeaths && sender.hasPermission("deathbreakdown.share")) all.add("share");
            if (sender.hasPermission("deathbreakdown.settings")) all.add("settings");
            if (sender.hasPermission("deathbreakdown.others")) all.add("player");
            if (sender.hasPermission("deathbreakdown.reload")) all.add("reload");
        } else if (args[0].equalsIgnoreCase("history") && sender instanceof Player) {
            all.addAll(rest(DeathFilter.causes(hits.history(((Player) sender).getUniqueId())), join(args, args.length - 1)));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("player") && sender.hasPermission("deathbreakdown.others")) {
            for (Player p : Bukkit.getOnlinePlayers()) all.add(p.getName());
        } else if (args.length == 2 && args[0].equalsIgnoreCase("share") && sender instanceof Player) {
            for (Player p : known((Player) sender)) if (!p.equals(sender)) all.add(p.getName());
        } else if (args.length == 2 && args[0].equalsIgnoreCase("stats")) {
            java.util.Collections.addAll(all, "killers", "kinds", "days");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("shared")) {
            java.util.Collections.addAll(all, "off", "on");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("settings")) {
            java.util.Collections.addAll(all, "general", "colors", "marker", "action-bar", "sound", "set", "reset", "preview");
        }
        List<String> out = new ArrayList<String>();
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        for (String s : all) if (s.toLowerCase(Locale.ROOT).startsWith(last)) out.add(s);
        return out;
    }

    /** Names can have spaces ("Iron Golem"), and the game completes one word: what comes after the words typed so far. */
    static List<String> rest(List<String> names, String typed) {
        List<String> out = new ArrayList<String>();
        for (String n : names) {
            if (typed.isEmpty()) out.add(n);
            else if (n.toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT) + " ")) out.add(n.substring(typed.length() + 1));
        }
        return out;
    }

    private void help(CommandSender s, String label) {
        String c = "/" + label;
        LogicText.send(s, prefix(s), "&fSee exactly what killed you.");
        LogicText.send(s, " &b" + c + " &7- your last death recap (a book; in chat on 1.12-1.13)");
        LogicText.send(s, " &b" + c + " chat &7- the one-line summary again, with [details] on hover");
        LogicText.send(s, " &b" + c + " history &7- your last " + view.historySize + " deaths, click one to open it");
        LogicText.send(s, " &b" + c + " history <cause> &7- only those deaths, like " + c + " history creeper");
        LogicText.send(s, " &b" + c + " find <words> &7- deaths by killer, weapon or something you dropped, like " + c + " find diamond");
        LogicText.send(s, " &b" + c + " pin &7- keep your last death when newer ones push the others out (add a number for an older one; " + c + " unpin, " + c + " pins)");
        LogicText.send(s, " &b" + c + " show <number> &7- open one from the history (1 = newest)");
        LogicText.send(s, " &b" + c + " items &7- everything you dropped when you died (add a number for an older death)");
        LogicText.send(s, " &b" + c + " health &7- how your health went up and down before you died (add a number for an older death)");
        LogicText.send(s, " &b" + c + " effects &7- the potion effects you had when you died, and the ones that had just run out");
        LogicText.send(s, " &b" + c + " now &7- while you're alive: what just hit you, what your gear stopped and how long you'd last");
        LogicText.send(s, " &b" + c + " close &7- your last close call again");
        LogicText.send(s, " &b" + c + " stats &7- how often you died, what killed you the most, your records and your close calls");
        LogicText.send(s, " &b" + c + " stats killers &7- a chart of what killed you (also: kinds, and days for the last two weeks)");
        LogicText.send(s, " &b" + c + " copy &7- copy your last recap as text");
        if (view.shareDeaths && s.hasPermission("deathbreakdown.share")) LogicText.send(s, " &b" + c + " share &7- show your last death to everyone (add a player's name, or a number for an older death)");
        LogicText.send(s, " &b" + c + " shared &7- the deaths others shared, click one to open it (off and on: hide them or not)");
        if (s.hasPermission("deathbreakdown.settings")) LogicText.send(s, " &b" + c + " settings &7- your colors, death marker, action bar and sound");
        if (s.hasPermission("deathbreakdown.others")) LogicText.send(s, " &b" + c + " player <name> &7- another player's last recap");
        if (s.hasPermission("deathbreakdown.reload")) LogicText.send(s, " &b" + c + " reload &7- reload config.yml");
    }
}
