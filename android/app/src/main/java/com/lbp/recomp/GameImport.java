package com.lbp.recomp;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Brings the player's own copy of the game into the app's folder: finds the disc copy, the installed 1.30 update and the
 * decrypted program in one picked folder, and copies what is missing. Every file is checked against game_files.txt
 * (scripts/list_game_files.py). No Android classes, so GameImportTest runs on a PC.
 */
final class GameImport {
    static final String TITLE = "BCUS98208", VERSION = "01.30";
    private static final String DISC = "disc/PS3_GAME/", UPDATE = "hdd0/game/" + TITLE + "/", PROGRAM = "EBOOT.ELF";
    private static final int MAX_DEPTH = 5;

    /** A file or folder of the player's copy. */
    interface Source {
        String name();
        boolean isFolder();
        long size();
        List<Source> children() throws IOException;
        InputStream open() throws IOException;
    }

    interface Progress {
        void update(String file, long done, long total);
        boolean cancelled();
    }

    /** Something the player can act on; the message is shown as it is. */
    static final class Problem extends IOException {
        Problem(String message) { super(message); }
    }

    /** One line of game_files.txt; the path is the one in the app's folder. */
    static final class Item {
        final String sha256, path;
        final long size;

        Item(String line) {
            String[] part = line.split(" ", 3);
            sha256 = part[0];
            size = Long.parseLong(part[1]);
            path = part[2];
        }

        /** PARAM.SFO has no hash: dump tools rewrite it. search() has read what matters in it. */
        boolean fixed() { return !sha256.equals("-"); }

        boolean sizeOk(long found) { return fixed() ? found == size : found > 0; }
    }

    static List<Item> list(InputStream in) throws IOException {
        List<Item> items = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) items.add(new Item(line));
        }
        return items;
    }

    /** What is not in the app's folder yet. A file only gets its final name once its hash was right, so the size is enough. */
    static List<Item> missing(List<Item> items, File base) {
        List<Item> missing = new ArrayList<>();
        for (Item i : items) if (!i.sizeOk(new File(base, i.path).length())) missing.add(i);
        return missing;
    }

    private final List<Item> items;
    private final Map<Source, Map<String, Source>> folders = new IdentityHashMap<>();
    /** What search() found: the PS3_GAME folder, the update's folder and the program. */
    Source disc, update, program;
    /** Things that look right but are not, in words for the player. */
    final List<String> notes = new ArrayList<>();

    GameImport(List<Item> items) { this.items = items; }

    void search(Source picked, Progress p) throws IOException { search(picked, 0, p); }

    private void search(Source folder, int depth, Progress p) throws IOException {
        if (p.cancelled()) throw new Problem("Stopped.");
        Map<String, Source> in = children(folder);
        Source sfo = in.get("param.sfo");
        if (sfo != null && in.containsKey("usrdir")) {      // a game's folder: nothing else to find inside
            boolean isDisc = folder.name().equalsIgnoreCase("PS3_GAME");
            Map<String, String> values = sfo(sfo);
            String title = values.get("TITLE_ID"), version = values.get("APP_VER");
            if (title == null) {
                notes.add(folder.name() + "/PARAM.SFO is damaged.");
            } else if (!TITLE.equals(title)) {
                // Only discs: a whole RPCS3 folder holds the updates of every other game.
                if (isDisc) notes.add("Found " + title + ", but this app needs " + TITLE + ", the US Game of the Year Edition.");
            } else if (isDisc ? disc != null : update != null && VERSION.equals(version)) {
                throw new Problem("Found two copies of the " + (isDisc ? "disc" : "update") + ". Keep only one in this folder.");
            } else if (isDisc) disc = folder;
            else if (!VERSION.equals(version)) notes.add("Found update " + version + ", but this app needs update " + VERSION + ".");
            else update = folder;
        }
        Item elf = items.get(items.size() - 1);
        for (Source s : in.values()) {
            if (s.isFolder()) {
                // RPCS3 leaves the program it decrypted beside EBOOT.BIN, in the update's USRDIR.
                if ((sfo == null || update == folder && s.name().equalsIgnoreCase("USRDIR")) && depth < MAX_DEPTH) search(s, depth + 1, p);
            } else if (s.name().toLowerCase(Locale.ROOT).endsWith(".elf")) {
                if (s.size() == elf.size) program = s;
                else if (s.name().equalsIgnoreCase(PROGRAM)) notes.add(s.name() + " is not the program of update " + VERSION + ".");
            }
        }
    }

    /** Copies what the app's folder lacks. Stopped halfway, the next run goes on from there. */
    void copy(File base, long free, Progress p) throws IOException {
        new File(base, "hdd1").mkdirs();        // the game's cache drive; first, because the last file means "ready"
        List<Item> todo = missing(items, base);
        List<Source> from = new ArrayList<>();
        List<String> absent = new ArrayList<>(), damaged = new ArrayList<>();
        long total = 0, done = 0;
        for (Item i : todo) {
            Source s = find(i.path);
            from.add(s);
            total += i.size;
            free += new File(base, i.path + ".part").length();      // left by a killed import, about to be overwritten
            if (s == null) absent.add(i.path);
            else if (!i.sizeOk(s.size())) damaged.add(i.path);
        }
        if (!absent.isEmpty()) throw new Problem(incomplete(absent));
        if (!damaged.isEmpty()) throw new Problem(some(damaged) + " of another size than on the original. Copy your dump again.");
        long need = total + (512L << 20);
        if (need > free) throw new Problem("Not enough space: " + size(need) + " needed, " + size(free) + " free.");

        byte[] buffer = new byte[1 << 20];
        for (int n = 0; n < todo.size(); n++) {
            Item i = todo.get(n);
            File target = new File(base, i.path), part = new File(base, i.path + ".part");
            File folder = target.getParentFile();
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create " + folder);
            boolean good = false;
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (InputStream in = from.get(n).open(); FileOutputStream out = new FileOutputStream(part)) {
                    for (int got; (got = in.read(buffer)) >= 0; ) {
                        if (p.cancelled()) throw new Problem("Stopped. Choose the folder again to go on from here.");
                        out.write(buffer, 0, got);
                        digest.update(buffer, 0, got);
                        p.update(target.getName(), done += got, total);
                    }
                    out.getFD().sync();
                }
                if (i.fixed() && !hex(digest.digest()).equals(i.sha256))
                    throw new Problem(some(List.of(i.path)) + " not the same as on the original: damaged, or changed. Copy your dump again.");
                if (!part.renameTo(target)) throw new IOException("Cannot write " + target);
                good = true;
            } catch (NoSuchAlgorithmException e) {
                throw new IOException(e);       // every Android has SHA-256
            } finally {
                if (!good) part.delete();
            }
        }
    }

    private String incomplete(List<String> absent) {
        List<String> parts = new ArrayList<>(notes);
        if (disc == null && any(absent, DISC)) parts.add("No disc copy: a folder PS3_GAME with PARAM.SFO and USRDIR in it.");
        if (update == null && any(absent, UPDATE)) parts.add("No installed update " + VERSION + ": RPCS3's folder dev_hdd0/game/" + TITLE + ".");
        if (program == null && absent.contains(PROGRAM)) parts.add("No program: EBOOT.elf, decrypted with RPCS3 from the update's EBOOT.BIN.");
        absent.removeIf(path -> disc == null && path.startsWith(DISC) || update == null && path.startsWith(UPDATE) || path.equals(PROGRAM));
        if (!absent.isEmpty()) parts.add(some(absent) + " missing from your copy.");
        return String.join("\n", parts);
    }

    private static boolean any(List<String> paths, String prefix) {
        for (String s : paths) if (s.startsWith(prefix)) return true;
        return false;
    }

    private static String some(List<String> paths) {
        String first = paths.get(0).substring(paths.get(0).indexOf('/') + 1);
        return paths.size() == 1 ? first + " is" : paths.size() + " files (such as " + first + ") are";
    }

    private Source find(String path) throws IOException {
        if (path.equals(PROGRAM)) return program;
        Source at = path.startsWith(DISC) ? disc : update;
        for (String name : path.substring(path.startsWith(DISC) ? DISC.length() : UPDATE.length()).split("/")) {
            if (at == null || !at.isFolder()) return null;
            at = children(at).get(name.toLowerCase(Locale.ROOT));
        }
        return at == null || at.isFolder() ? null : at;
    }

    /** By lower-case name: memory cards and PC tools change the case. */
    private Map<String, Source> children(Source folder) throws IOException {
        Map<String, Source> map = folders.get(folder);
        if (map == null) {
            map = new HashMap<>();
            for (Source s : folder.children()) map.put(s.name().toLowerCase(Locale.ROOT), s);
            folders.put(folder, map);
        }
        return map;
    }

    /** The text values of a PARAM.SFO (scripts/sfo.py has the layout); none when it is damaged. */
    private static Map<String, String> sfo(Source file) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = file.open()) {
            byte[] b = new byte[4096];
            for (int n; all.size() < 1 << 16 && (n = in.read(b)) >= 0; ) all.write(b, 0, n);
        }
        byte[] d = all.toByteArray();
        Map<String, String> out = new HashMap<>();
        try {
            if (le(d, 0, 4) != 0x46535000) return out;
            int keys = le(d, 8, 4), values = le(d, 12, 4), count = le(d, 16, 4);
            for (int i = 0, at = 20; i < count; i++, at += 16)
                if (le(d, at + 2, 2) != 0x0404) out.put(text(d, keys + le(d, at, 2)), text(d, values + le(d, at + 12, 4)));
        } catch (IndexOutOfBoundsException e) {
            out.clear();
        }
        return out;
    }

    private static int le(byte[] d, int at, int bytes) {
        int v = 0;
        for (int i = 0; i < bytes; i++) v |= (d[at + i] & 255) << 8 * i;
        return v;
    }

    private static String text(byte[] d, int at) {
        int end = at;
        while (d[end] != 0) end++;
        return new String(d, at, end - at, StandardCharsets.UTF_8);
    }

    private static String hex(byte[] d) {
        StringBuilder s = new StringBuilder();
        for (byte b : d) s.append(String.format(Locale.ROOT, "%02x", b));
        return s.toString();
    }

    static String size(long bytes) { return String.format(Locale.ROOT, "%.1f GB", bytes / 1e9); }
}
