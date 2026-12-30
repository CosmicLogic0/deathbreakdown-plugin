package com.cosmiclogic.deathbreakdown.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Counts deaths per player (1.4.0): all of them, the ones since they joined, and what killed them how often. Saved next
 * to the death history (deathbreakdown/&lt;uuid&gt;.stats), a few hundred bytes per player. A missing file starts from the
 * saved recaps; a broken one too. Never throws.
 */
public final class DeathStats {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    static final String HEADER = "DS1";
    /** The first line of the packet with the numbers for the statistics screen (1.13.0). */
    static final String PACKET = "DT1";
    /** Different killers remembered per player; the rarest are dropped first (they still count in the total). */
    static final int MAX_KILLERS = 100;

    /** One player's numbers. */
    public static final class Counts {
        public int total, session;
        /** Close calls (1.10.0): how many, and the closest one. */
        public int close;
        float closest;
        String closestBy = "";
        final Map<String, Integer> killers = new LinkedHashMap<String, Integer>();
        /** Kinds, days, times and records (1.13.0). */
        final DeathNumbers more = new DeathNumbers();

        public int by(String killer) {
            Integer n = killers.get(killer);
            return n == null ? 0 : n;
        }

        void add(Recap r, boolean live) {
            total++;
            more.add(r, live);
            String k = killer(r);
            if (k.isEmpty()) return;
            killers.put(k, by(k) + 1);
            if (killers.size() > MAX_KILLERS) {
                List<Map.Entry<String, Integer>> top = top(MAX_KILLERS + 1);
                String drop = top.get(top.size() - 1).getKey();
                if (drop.equals(k)) drop = top.get(top.size() - 2).getKey(); // the newest one stays
                killers.remove(drop);
            }
        }

        void addClose(Fight f) {
            close++;
            if (close == 1 || closestBy.isEmpty() || f.health < closest) {
                closest = f.health;
                closestBy = clean(f.by());
            }
        }

        /** "Close calls: 3. The closest: 0.5❤ left after Creeper.", or "" without any. */
        public String closeLine(boolean hearts) {
            if (close == 0) return "";
            return "Close calls: " + close + "." + (closestBy.isEmpty() ? "" : " The closest: " + Fight.closeText(closest, closestBy, hearts));
        }

        /** The most frequent killers, most deaths first. */
        public List<Map.Entry<String, Integer>> top(int n) {
            List<Map.Entry<String, Integer>> all = new ArrayList<Map.Entry<String, Integer>>(killers.entrySet());
            Collections.sort(all, new Comparator<Map.Entry<String, Integer>>() {
                @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                    int c = b.getValue().compareTo(a.getValue());
                    return c != 0 ? c : a.getKey().compareTo(b.getKey());
                }
            });
            return all.size() > n ? new ArrayList<Map.Entry<String, Integer>>(all.subList(0, n)) : all;
        }

        /** What /db stats says, one entry per chat line. */
        public List<String> lines() { return lines(true); }

        public List<String> lines(boolean hearts) {
            List<String> out = new ArrayList<String>();
            out.add("Total deaths: " + total);
            out.add("Since you joined: " + session);
            List<Map.Entry<String, Integer>> top = top(5);
            if (!top.isEmpty()) out.add("Top killers:");
            for (int i = 0; i < top.size(); i++) {
                int n = top.get(i).getValue();
                out.add(" " + (i + 1) + ". " + top.get(i).getKey() + ": " + n + (n == 1 ? " death" : " deaths"));
            }
            out.addAll(more.facts(hearts));
            if (close > 0) out.add(closeLine(hearts));
            return out;
        }

        /** The bars of one chart (1.13.0), empty when there is nothing to show yet. */
        public List<DeathNumbers.Bar> chart(DeathNumbers.View v, long nowMs) {
            return v == DeathNumbers.View.KILLERS ? DeathNumbers.bars(top(DeathNumbers.KILLERS)) : v == DeathNumbers.View.KINDS ? more.kinds() : more.days(nowMs);
        }

        /** What the screen says next to the charts. */
        public List<String> facts(boolean hearts) {
            List<String> out = new ArrayList<String>();
            out.add("Total deaths: " + total + ", " + session + " since you joined.");
            out.addAll(more.facts(hearts));
            if (close > 0) out.add(closeLine(hearts));
            if (!more.sinceLine().isEmpty()) out.add(more.sinceLine());
            return out;
        }

        /** Everything for the screen, in one packet. */
        public String encodePacket() { return PACKET + "\n" + session + "\n" + encode(); }

        /** null if this isn't such a packet. */
        public static Counts decodePacket(String s) {
            String[] p = s == null ? new String[0] : s.split("\n", 3);
            if (p.length < 3 || !p[0].equals(PACKET)) return null;
            Counts c = decode(p[2]);
            if (c != null) c.session = number(p[1]);
            return c;
        }

        String encode() {
            StringBuilder b = new StringBuilder(HEADER).append('\t').append(total);
            // 1.10.0; older versions only read the first number of this line
            if (close > 0) b.append('\t').append(close).append('\t').append(Math.round(closest * 100)).append('\t').append(closestBy);
            b.append('\n');
            for (Map.Entry<String, Integer> e : killers.entrySet()) b.append(e.getValue()).append('\t').append(e.getKey()).append('\n');
            more.encode(b);
            return b.toString();
        }

        /** null if this isn't a stats file. Lines that can't be read are skipped. */
        static Counts decode(String s) {
            String[] lines = s.split("\n", -1);
            String[] top = lines[0].split("\t", -1);
            if (top.length < 2 || !top[0].equals(HEADER)) return null;
            Counts c = new Counts();
            int sum = 0;
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].startsWith("+")) { c.more.decode(lines[i]); continue; }
                int tab = lines[i].indexOf('\t');
                if (tab <= 0) continue;
                int n = number(lines[i].substring(0, tab));
                String k = clean(lines[i].substring(tab + 1));
                if (n <= 0 || k.isEmpty() || c.killers.size() >= MAX_KILLERS) continue;
                c.killers.put(k, n);
                sum += n;
            }
            c.total = Math.max(number(top[1]), sum);
            if (top.length >= 5) {
                c.close = number(top[2]);
                c.closest = number(top[3]) / 100F;
                c.closestBy = clean(top[4]);
            }
            return c;
        }

        private static int number(String s) {
            try { return Math.max(0, Math.min(10_000_000, Integer.parseInt(s.trim()))); } catch (NumberFormatException e) { return 0; }
        }
    }

    private final Map<UUID, Counts> players = new HashMap<UUID, Counts>();

    /** What a death is counted under: the mob, player or cause of the final blow. */
    static String killer(Recap r) {
        Hit fb = r.finalBlow();
        return fb == null ? "" : clean(fb.source);
    }

    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; s != null && i < s.length() && b.length() < 60; i++) {
            char c = s.charAt(i);
            if (c == '\u00a7') { i++; continue; }
            if (c >= ' ') b.append(c);
        }
        return b.toString().trim();
    }

    /**
     * A player joined: read their file ({@code dir} null = nothing is saved here) and start a new session. Without a
     * file, the deaths in {@code saved} (the history from before 1.4.0) are the start.
     */
    public synchronized void join(UUID player, File dir, List<Recap> saved) {
        Counts c = dir == null ? null : load(fileFor(dir, player));
        if (c == null) {
            c = new Counts();
            if (saved != null) for (Recap r : saved) c.add(r, false);
        } else if (c.more.empty() && saved != null) { // a file from before 1.13.0
            for (Recap r : saved) c.more.add(r, false);
        }
        players.put(player, c);
    }

    /** Counts this death and writes the numbers into the recap, so it can say "Death number 12". */
    public synchronized void onDeath(UUID player, Recap r) {
        Counts c = of(player);
        c.add(r, true);
        c.session++;
        r.deathNumber = c.total;
        r.sessionDeaths = c.session;
        r.killerDeaths = c.by(killer(r));
    }

    /** Called a few times a second while the player is alive, with the game's tick counter for them (1.13.0). */
    public synchronized void alive(UUID player, int tick) { of(player).more.alive(tick); }

    /** Counts a close call (1.10.0). */
    public synchronized void onCloseCall(UUID player, Fight f) { of(player).addClose(f); }

    public synchronized Counts of(UUID player) {
        Counts c = players.get(player);
        if (c == null) { c = new Counts(); players.put(player, c); }
        return c;
    }

    public synchronized void forget(UUID player) { players.remove(player); }

    /** The text to save, taken now so it can be written from another thread. */
    public synchronized String snapshot(UUID player) { return of(player).encode(); }

    public static File fileFor(File dir, UUID player) { return new File(dir, player + ".stats"); }

    static Counts load(File f) {
        if (!f.isFile() || f.length() > RecapStore.MAX_FILE_BYTES) return null;
        InputStream in = null;
        try {
            in = new FileInputStream(f);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) buf.write(b, 0, n);
            return Counts.decode(new String(buf.toByteArray(), UTF8));
        } catch (IOException e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
        }
    }

    /** Temp file first, then rename, so a crash can't leave half a file. */
    public static synchronized boolean save(File dir, UUID player, String snapshot) {
        File f = fileFor(dir, player), tmp = new File(dir, player + ".stats.tmp");
        OutputStream out = null;
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return false;
            out = new FileOutputStream(tmp);
            out.write(snapshot.getBytes(UTF8));
            out.close();
            out = null;
            if (f.exists() && !f.delete()) return false;
            return tmp.renameTo(f);
        } catch (IOException e) {
            return false;
        } finally {
            if (out != null) try { out.close(); } catch (IOException ignored) {}
        }
    }
}
