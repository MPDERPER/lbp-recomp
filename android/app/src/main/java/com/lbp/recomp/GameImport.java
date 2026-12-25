package com.lbp.recomp;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLConnection;
import java.nio.channels.FileChannel;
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
 * Brings the player's own copy of the game into the app's folder: finds the disc copy in one picked folder, gets Sony's
 * official 1.30 update and unpacks it (Ps3Files), and copies what is missing. Every file is checked against game_files.txt
 * (scripts/list_game_files.py). An installed update with a decrypted EBOOT.elf in the folder is used instead of a download.
 * No Android classes, so GameImportTest runs on a PC.
 */
final class GameImport implements Closeable {
    static final String TITLE = "BCUS98208", VERSION = "01.30";
    private static final String DISC = "disc/PS3_GAME/", UPDATE = "hdd0/game/" + TITLE + "/", PROGRAM = "EBOOT.ELF";
    private static final String ENCRYPTED = "USRDIR/EBOOT.BIN", PATCH = "USRDIR/patch.sdat";     // in the update's packages
    private static final int MAX_DEPTH = 5;

    /** A file or folder of the player's copy. */
    interface Source {
        String name();
        boolean isFolder();
        long size();
        List<Source> children() throws IOException;
        void copyTo(OutputStream out) throws IOException;
        /** To read a disc image in any order; the caller closes it. */
        FileChannel channel() throws IOException;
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

    private final List<Item> items, downloads;
    private final Map<Item, Source> packages = new HashMap<>();
    private final List<Ps3Files.Pkg> open = new ArrayList<>();
    private final Map<Source, Map<String, Source>> folders = new IdentityHashMap<>();
    private final List<IsoImage> images = new ArrayList<>();
    /** What search() found: the PS3_GAME folder, the update's folder and the program. */
    Source disc, update, program;
    /** Things that look right but are not, in words for the player. */
    final List<String> notes = new ArrayList<>();

    /** downloads: downloads.txt, with a web address for a path: RPCS3's two key files, then the update's packages, oldest first. */
    GameImport(List<Item> items, List<Item> downloads) {
        this.items = items;
        this.downloads = downloads;
    }

    void search(Source picked, Progress p) throws IOException { search(picked, 0, p); }

    @Override public void close() throws IOException {
        for (IsoImage i : images) i.close();
        for (Ps3Files.Pkg p : open) p.close();
    }

    /** A decrypted disc image as a folder; null when it is something else. */
    private Source image(Source file) throws IOException {
        try {
            IsoImage image = IsoImage.open(file.channel(), 0, -1);
            images.add(image);
            IsoImage.Entry program = image.find("PS3_GAME/USRDIR/EBOOT.BIN");
            if (program == null) return null;       // another game system's
            byte[] magic = image.read(program, 4);
            if (magic.length == 4 && magic[0] == 'S' && magic[1] == 'C' && magic[2] == 'E') return new IsoFolder(image, "");
            notes.add(file.name() + " is still encrypted. A decrypted copy of your disc is needed.");
        } catch (IOException e) {
            notes.add(file.name() + " is not a readable disc image: " + e.getMessage());
        }
        return null;
    }

    /** A folder in a disc image. */
    private static final class IsoFolder implements Source {
        private final IsoImage image;
        private final String path;      // "" or "PS3_GAME/"

        IsoFolder(IsoImage image, String path) {
            this.image = image;
            this.path = path;
        }

        @Override public String name() { return path.isEmpty() ? "" : path.substring(path.lastIndexOf('/', path.length() - 2) + 1, path.length() - 1); }
        @Override public boolean isFolder() { return true; }
        @Override public long size() { return 0; }
        @Override public void copyTo(OutputStream out) { throw new UnsupportedOperationException(); }
        @Override public FileChannel channel() { throw new UnsupportedOperationException(); }

        @Override public List<Source> children() {
            Map<String, Source> all = new HashMap<>();
            for (IsoImage.Entry e : image.files()) {
                if (!e.path.startsWith(path)) continue;
                int slash = e.path.indexOf('/', path.length());
                if (slash < 0) all.put(e.path, new IsoFile(image, e));
                else all.computeIfAbsent(e.path.substring(0, slash + 1), folder -> new IsoFolder(image, folder));
            }
            return new ArrayList<>(all.values());
        }
    }

    private record IsoFile(IsoImage image, IsoImage.Entry entry) implements Source {
        @Override public String name() { return entry.path.substring(entry.path.lastIndexOf('/') + 1); }
        @Override public boolean isFolder() { return false; }
        @Override public long size() { return entry.size; }
        @Override public List<Source> children() { return List.of(); }
        @Override public void copyTo(OutputStream out) throws IOException { image.copy(entry, out, null); }
        @Override public FileChannel channel() throws IOException { throw new IOException("it is inside another disc image"); }
    }

    private static final class Download implements Source {
        private final Item item;

        Download(Item item) { this.item = item; }

        @Override public String name() { return item.path.substring(item.path.lastIndexOf('/') + 1); }
        @Override public boolean isFolder() { return false; }
        @Override public long size() { return item.size; }
        @Override public List<Source> children() { return List.of(); }
        @Override public FileChannel channel() { throw new UnsupportedOperationException(); }

        @Override public void copyTo(OutputStream out) throws IOException {
            URL url = new URL(item.path);
            try {
                URLConnection c = url.openConnection();
                c.setConnectTimeout(20_000);
                c.setReadTimeout(20_000);
                try (InputStream in = c.getInputStream()) {
                    byte[] buffer = new byte[1 << 16];
                    long left = item.size;
                    for (int n; left > 0 && (n = in.read(buffer, 0, (int) Math.min(left, buffer.length))) > 0; left -= n) out.write(buffer, 0, n);
                }
            } catch (Problem e) {
                throw e;
            } catch (IOException e) {
                throw new Problem("Could not download " + name() + " from " + url.getHost() + ". Check your internet connection, then choose the folder again to go on from here.\n(" + e + ")");
            }
        }
    }

    /** A file of the update, unpacked while it is copied. */
    private record Unpacked(Ps3Files.Pkg pkg, String path, Ps3Files.Keys keys) implements Source {
        @Override public String name() { return path; }
        @Override public boolean isFolder() { return false; }
        @Override public long size() { throw new UnsupportedOperationException(); }
        @Override public List<Source> children() { return List.of(); }
        @Override public FileChannel channel() { throw new UnsupportedOperationException(); }

        @Override public void copyTo(OutputStream out) throws IOException {
            if (path.equals(ENCRYPTED)) out.write(Ps3Files.program(pkg.bytes(path), keys));
            else if (path.equals(PATCH)) out.write(Ps3Files.sdat(pkg.bytes(path), keys));
            else pkg.copy(path, out);
        }
    }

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
            else if (VERSION.equals(version)) update = folder;
        }
        Item elf = items.get(items.size() - 1);
        for (Source s : in.values()) {
            if (s.isFolder()) {
                // RPCS3 leaves the program it decrypted beside EBOOT.BIN, in the update's USRDIR.
                if ((sfo == null || update == folder && s.name().equalsIgnoreCase("USRDIR")) && depth < MAX_DEPTH) search(s, depth + 1, p);
            } else if (depth < MAX_DEPTH && s.name().toLowerCase(Locale.ROOT).endsWith(".iso")) {
                Source image = image(s);
                if (image != null) search(image, depth, p);
            } else if (s.name().toLowerCase(Locale.ROOT).endsWith(".elf")) {
                if (s.size() == elf.size) program = s;
            } else if (s.name().toLowerCase(Locale.ROOT).endsWith(".pkg")) {
                for (Item d : downloads) if (d.size == s.size()) packages.put(d, s);
            }
        }
    }

    /** Copies what the app's folder lacks. Stopped halfway, the next run goes on from there. */
    void copy(File base, long free, Progress p) throws IOException {
        new File(base, "hdd1").mkdirs();        // the game's cache drive; first, because the last file means "ready"
        File updates = new File(base, "update");
        List<Item> todo = missing(items, base), fetch = new ArrayList<>();
        List<Source> from = new ArrayList<>();
        List<String> absent = new ArrayList<>(), damaged = new ArrayList<>();
        boolean unpack = false;
        long total = 0;
        for (Item i : todo) {
            Source s = find(i.path);
            if (s != null && !i.path.startsWith(DISC) && !i.sizeOk(s.size())) s = null;     // Sony's own is right
            from.add(s);
            total += i.size;
            free += new File(base, i.path + ".part").length();      // left by a killed import, about to be overwritten
            if (s == null && !i.path.startsWith(DISC)) unpack = true;
            else if (s == null) absent.add(i.path);
            else if (!i.sizeOk(s.size())) damaged.add(i.path);
        }
        if (!absent.isEmpty()) throw new Problem(incomplete(absent));
        if (!damaged.isEmpty()) throw new Problem(some(damaged) + " of another size than on the original. Copy your dump again.");
        List<Item> pkgs = unpack ? downloads.subList(2, downloads.size()) : List.of();
        for (Item d : pkgs) {
            File f = new File(updates, new Download(d).name());
            free += new File(f + ".part").length();
            if (d.sizeOk(f.length())) continue;
            fetch.add(d);
            total += d.size;
        }
        long need = total + (512L << 20);
        if (need > free) throw new Problem("Not enough space: " + size(need) + " needed, " + size(free) + " free.");

        long[] done = { 0 };
        if (unpack) {
            Ps3Files.Keys keys = new Ps3Files.Keys(small(downloads.get(0)), small(downloads.get(1)));       // never stored
            for (Item d : fetch) save(d, packages.getOrDefault(d, new Download(d)), new File(updates, new Download(d).name()), p, done, total);
            for (Item d : pkgs) open.add(0, new Ps3Files.Pkg(new FileInputStream(new File(updates, new Download(d).name())).getChannel(), keys));
            for (int n = 0; n < todo.size(); n++) {
                if (from.get(n) != null) continue;
                String path = todo.get(n).path, packed = path.equals(PROGRAM) ? ENCRYPTED : path.substring(UPDATE.length());
                for (Ps3Files.Pkg k : open) {       // newest first
                    if (!k.files.containsKey(packed)) continue;
                    from.set(n, new Unpacked(k, packed, keys));
                    break;
                }
                if (from.get(n) == null) throw new IOException(path + " is not in the update");
            }
        }
        for (int n = 0; n < todo.size(); n++) save(todo.get(n), from.get(n), new File(base, todo.get(n).path), p, done, total);
        for (Ps3Files.Pkg k : open) k.close();
        File[] left = updates.listFiles();      // also what a stopped import downloaded and this one did not need
        if (left != null) for (File f : left) f.delete();
        updates.delete();
    }

    /** A file only gets its name when its hash is right. */
    private static void save(Item i, Source from, File target, Progress p, long[] done, long all) throws IOException {
        File part = new File(target + ".part"), folder = target.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create " + folder);
        String shown = target.getName().endsWith(".pkg") ? "The official update, from Sony" : target.getName();
        boolean good = false;
        try {
            MessageDigest digest = sha256();
            try (FileOutputStream out = new FileOutputStream(part)) {
                from.copyTo(new OutputStream() {
                    @Override public void write(int b) throws IOException { write(new byte[] { (byte) b }, 0, 1); }

                    @Override public void write(byte[] b, int at, int count) throws IOException {
                        if (p.cancelled()) throw new Problem("Stopped. Choose the folder again to go on from here.");
                        try {
                            out.write(b, at, count);
                        } catch (IOException e) {
                            throw new Problem("Could not save " + shown + ". Is this device full? Choose the folder again to go on from here.\n(" + e.getMessage() + ")");
                        }
                        digest.update(b, at, count);
                        p.update(shown, done[0] += count, all);
                    }
                });
                out.getFD().sync();
            }
            if (i.fixed()) check(i, from, digest.digest());
            if (!part.renameTo(target)) throw new IOException("Cannot write " + target);
            good = true;
        } finally {
            if (!good) part.delete();
        }
    }

    private static String small(Item i) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        Source from = new Download(i);
        from.copyTo(all);
        check(i, from, sha256().digest(all.toByteArray()));
        return new String(all.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void check(Item i, Source from, byte[] digest) throws Problem {
        if (hex(digest).equals(i.sha256)) return;
        if (from instanceof Download)
            throw new Problem(from.name() + " did not arrive as it should. Check your internet connection, then choose the folder again to go on from here.");
        throw new Problem(from.name() + " is not the same as the original: damaged, or changed. "
                + (i.path.startsWith(DISC) ? "Copy your disc again." : "Remove it from your folder, and the app downloads the right one."));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);     // every Android has it
        }
    }

    private String incomplete(List<String> absent) {
        List<String> parts = new ArrayList<>(notes);
        if (disc == null) parts.add("No disc copy: a decrypted disc image (.iso), or the folder PS3_GAME.");
        else parts.add(some(absent) + " missing from your copy.");
        return String.join("\n", parts);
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
        Map<String, String> out = new HashMap<>();
        if (file.size() > 1 << 16) return out;
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        file.copyTo(all);
        byte[] d = all.toByteArray();
        try {
            if (le(d, 0, 4) != 0x46535000) return out;
            int keys = le(d, 8, 4), values = le(d, 12, 4), count = le(d, 16, 4);
            if (keys < 0 || values < 0) return out;     // the game's own reader would trip over it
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
