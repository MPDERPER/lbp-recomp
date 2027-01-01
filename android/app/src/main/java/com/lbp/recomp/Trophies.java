package com.lbp.recomp;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The trophy list and pictures from the player's own disc copy, and which ones the port has written down as earned. */
final class Trophies {
    static final class Trophy {
        int id;
        char kind;          // P, G, S or B
        String name, detail;
        long earned;        // seconds since 1970, 0: not yet
        Bitmap picture;
    }

    private static final Pattern ONE = Pattern.compile(
            "<trophy id=\"(\\d+)\"[^>]*?ttype=\"(\\w)\"[^>]*>\\s*<name>(.*?)</name>\\s*<detail>(.*?)</detail>", Pattern.DOTALL);
    private static final Pattern GOT = Pattern.compile("\"id\"\\s*:\\s*(\\d+)\\s*,\\s*\"timestamp\"\\s*:\\s*(\\d+)");

    final List<Trophy> all = new ArrayList<>();
    private final File pack, earned;
    private final Map<String, long[]> places = new HashMap<>();
    private long read = -1;

    Trophies(File folder) {
        pack = new File(folder, "disc/PS3_GAME/TROPDIR/NPWR00160_00/TROPHY.TRP");
        earned = new File(folder, "gamedata/trophies/NPWR00160.json");
    }

    /** Slow: not on the screen's thread. */
    void load() throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(pack, "r")) {
            if (f.readInt() != 0xDCA24D00) throw new IOException("not a trophy pack");
            f.seek(16);
            int count = f.readInt(), size = f.readInt();
            if (count < 0 || count > 1000 || size < 48) throw new IOException("a damaged trophy pack");
            byte[] name = new byte[32];
            for (int i = 0; i < count; i++) {
                f.seek(64 + (long) i * size);
                f.readFully(name);
                places.put(new String(name, StandardCharsets.ISO_8859_1).split("\0", 2)[0], new long[] { f.readLong(), f.readLong() });
            }
            Matcher m = ONE.matcher(new String(part(f, "TROP.SFM"), StandardCharsets.UTF_8));
            List<Trophy> found = new ArrayList<>();
            while (m.find()) {
                Trophy t = new Trophy();
                t.id = Integer.parseInt(m.group(1));
                t.kind = m.group(2).charAt(0);
                t.name = plain(m.group(3));
                t.detail = plain(m.group(4));
                byte[] png = part(f, "TROP" + m.group(1) + ".PNG");
                BitmapFactory.Options half = new BitmapFactory.Options();
                half.inSampleSize = 2;
                t.picture = png.length == 0 ? null : BitmapFactory.decodeByteArray(png, 0, png.length, half);
                found.add(t);
            }
            synchronized (this) { all.addAll(found); }
        }
        refresh();
    }

    private byte[] part(RandomAccessFile f, String name) throws IOException {
        long[] at = places.get(name);
        if (at == null || at[1] < 0 || at[1] > 4 << 20) return new byte[0];
        byte[] b = new byte[(int) at[1]];
        f.seek(at[0]);
        f.readFully(b);
        return b;
    }

    private static String plain(String s) {
        return s.trim().replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }

    /** True when a trophy came since the last call. */
    synchronized boolean refresh() {
        long changed = earned.lastModified();
        if (changed == read || all.isEmpty()) return false;
        try {
            Matcher m = GOT.matcher(new String(Files.readAllBytes(earned.toPath()), StandardCharsets.UTF_8));
            Map<Integer, Long> got = new HashMap<>();
            while (m.find()) got.put(Integer.parseInt(m.group(1)), Long.parseLong(m.group(2)));
            for (Trophy t : all) t.earned = got.getOrDefault(t.id, 0L);
            // newest first, then the ones still to come in the game's order
            all.sort((a, b) -> a.earned != b.earned ? Long.compare(b.earned, a.earned) : Integer.compare(a.id, b.id));
        } catch (IOException | NumberFormatException e) {
            if (changed != 0) return false;     // being written: again next time
        }
        read = changed;
        return true;
    }

    synchronized int count() {
        int n = 0;
        for (Trophy t : all) if (t.earned != 0) n++;
        return n;
    }
}
