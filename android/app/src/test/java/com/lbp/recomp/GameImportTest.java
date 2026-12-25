package com.lbp.recomp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** The import's rules on made-up files, on a PC: scripts/test_import.sh [game_files.txt FOLDER_WITH_A_REAL_COPY] */
final class GameImportTest {
    static int checks;
    static long stopAfter;      // bytes, then "the player pressed Stop"
    static long copied;

    static void ok(String what, boolean good) {
        checks++;
        if (!good) throw new AssertionError(what);
    }

    record Disk(File f) implements GameImport.Source {
        public String name() { return f.getName(); }
        public boolean isFolder() { return f.isDirectory(); }
        public long size() { return f.length(); }
        public List<GameImport.Source> children() {
            List<GameImport.Source> all = new ArrayList<>();
            for (File c : f.listFiles()) all.add(new Disk(c));
            return all;
        }
        public InputStream open() throws IOException { return new FileInputStream(f); }
    }

    static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    static void le(ByteArrayOutputStream o, int v, int n) { for (int i = 0; i < n; i++) o.write(v >> 8 * i); }

    static byte[] sfo(String title, String version) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        String keys = "APP_VER\0TITLE_ID\0", values = version + "\0" + title + "\0";
        le(o, 0x46535000, 4); le(o, 0x101, 4); le(o, 52, 4); le(o, 52 + keys.length(), 4); le(o, 2, 4);
        le(o, 0, 2); le(o, 0x0204, 2); le(o, version.length() + 1, 4); le(o, 8, 4); le(o, 0, 4);
        le(o, 8, 2); le(o, 0x0204, 2); le(o, title.length() + 1, 4); le(o, 16, 4); le(o, version.length() + 1, 4);
        o.writeBytes(bytes(keys + values));
        return o.toByteArray();
    }

    static void put(Path root, String path, byte[] data) throws IOException {
        Path p = root.resolve(path);
        Files.createDirectories(p.getParent());
        Files.write(p, data);
    }

    static String line(String path, byte[] data) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) s.append(String.format("%02x", b));
        return (path.endsWith("PARAM.SFO") ? "-" : s) + " " + data.length + " " + path + "\n";
    }

    /** null when the import worked, else what the player reads. */
    static String run(List<GameImport.Item> items, Path from, Path to, long free) throws IOException {
        copied = 0;
        GameImport.Progress p = new GameImport.Progress() {
            public void update(String file, long done, long total) { copied = done; }
            public boolean cancelled() { return copied >= stopAfter; }
        };
        try {
            GameImport g = new GameImport(items);
            g.search(new Disk(from.toFile()), p);
            g.copy(to.toFile(), free, p);
            return null;
        } catch (GameImport.Problem e) {
            return e.getMessage();
        }
    }

    static void says(String what, String message, String... parts) {
        for (String s : parts) ok(what + ": " + message, message != null && message.contains(s));
    }

    static long parts(Path to) throws IOException {
        try (Stream<Path> all = Files.walk(to)) { return all.filter(p -> p.toString().endsWith(".part")).count(); }
    }

    public static void main(String[] args) throws Exception {
        stopAfter = Long.MAX_VALUE;
        Path tmp = Files.createTempDirectory("lbp-import"), from = tmp.resolve("from"), to = tmp.resolve("to");
        try {
            byte[] a = bytes("the disc's data"), b = bytes("the update's data"), elf = bytes("the program!"), sfo = sfo("BCUS98208", "01.30");
            List<GameImport.Item> items = GameImport.list(new ByteArrayInputStream(bytes(
                    line("disc/PS3_GAME/PARAM.SFO", sfo) + line("disc/PS3_GAME/USRDIR/Data/a b.farc", a)
                    + line("hdd0/game/BCUS98208/PARAM.SFO", sfo) + line("hdd0/game/BCUS98208/USRDIR/patch.farc", b) + line("EBOOT.ELF", elf))));
            Files.createDirectories(from);
            Files.createDirectories(to);
            long lots = 1L << 40;

            says("empty folder", run(items, from, to, lots), "No disc copy", "No installed update", "No program");

            put(from, "My dump/PS3_GAME/PARAM.SFO", sfo("BCES00141", "01.00"));
            Files.createDirectories(from.resolve("My dump/PS3_GAME/USRDIR"));
            put(from, "dev_hdd0/game/NPUA12345/PARAM.SFO", sfo("NPUA12345", "01.00"));
            Files.createDirectories(from.resolve("dev_hdd0/game/NPUA12345/USRDIR"));
            put(from, "dev_hdd0/game/BCUS98208/PARAM.SFO", sfo("BCUS98208", "01.21"));
            put(from, "dev_hdd0/game/BCUS98208/USRDIR/PATCH.FARC", b);
            put(from, "EBOOT.elf", bytes("other"));
            String wrong = run(items, from, to, lots);
            says("wrong copy", wrong, "BCES00141", "update 01.21", "EBOOT.elf is not the program");
            ok("other games are not named: " + wrong, !wrong.contains("NPUA12345"));

            put(from, "My dump/PS3_GAME/PARAM.SFO", sfo);
            put(from, "dev_hdd0/game/BCUS98208/PARAM.SFO", sfo);
            put(from, "EBOOT.elf", elf);
            says("one file gone", run(items, from, to, lots), "a b.farc is missing from your copy");
            put(from, "My dump/PS3_GAME/usrdir/data/A B.farc", bytes("short"));
            says("cut off", run(items, from, to, lots), "a b.farc is of another size");
            ok("nothing copied from a bad copy", to.resolve("hdd1").toFile().list().length == 0 && to.toFile().list().length == 1);

            put(from, "My dump/PS3_GAME/usrdir/data/A B.farc", bytes("the disc's dXta"));
            says("damaged", run(items, from, to, lots), "a b.farc is not the same");
            ok("a damaged file is not kept", !to.resolve("disc/PS3_GAME/USRDIR/Data/a b.farc").toFile().exists() && parts(to) == 0);

            put(from, "My dump/PS3_GAME/usrdir/data/A B.farc", a);
            says("no space", run(items, from, to, 1000), "Not enough space");
            long need = 512L << 20;
            for (GameImport.Item i : GameImport.missing(items, to.toFile())) need += i.size;
            says("a byte short", run(items, from, to, need - 1), "Not enough space");
            put(from, "Second dump/PS3_GAME/PARAM.SFO", sfo);
            Files.createDirectories(from.resolve("Second dump/PS3_GAME/USRDIR"));
            says("two discs", run(items, from, to, lots), "two copies of the disc");
            Files.delete(from.resolve("Second dump/PS3_GAME/PARAM.SFO"));
            put(from, "dev_hdd0/game/NPUA12345/PARAM.SFO", bytes("cut"));       // another game's: not our business
            Files.move(from.resolve("EBOOT.elf"), from.resolve("dev_hdd0/game/BCUS98208/USRDIR/EBOOT.elf"));   // where RPCS3 leaves it
            put(to, "disc/PS3_GAME/USRDIR/Data/a b.farc.part", new byte[9]);    // a killed import's: its space counts as free

            put(to, "hdd0/game/BCUS98148_USER1/USRDIR/littlefart1", bytes("my save"));
            stopAfter = a.length;
            says("stopped", run(items, from, to, need - 9), "Stopped");
            stopAfter = Long.MAX_VALUE;
            ok("stopped halfway", !GameImport.missing(items, to.toFile()).isEmpty() && parts(to) == 0);
            long left = 0;
            for (GameImport.Item i : GameImport.missing(items, to.toFile())) left += i.size;
            ok("goes on", run(items, from, to, lots) == null);
            ok("copied only the rest", copied == left);
            ok("complete", GameImport.missing(items, to.toFile()).isEmpty() && parts(to) == 0);
            ok("right bytes", new String(Files.readAllBytes(to.resolve("hdd0/game/BCUS98208/USRDIR/patch.farc")), StandardCharsets.UTF_8).equals("the update's data"));
            ok("the save is untouched", Files.readString(to.resolve("hdd0/game/BCUS98148_USER1/USRDIR/littlefart1")).equals("my save"));
            ok("again: nothing to do", run(items, from, to, 1L << 30) == null && copied == 0);

            put(from, "My dump/PS3_GAME/PARAM.SFO", bytes("\0PSF\1\1\0\0\u007f\u007f\u007f\u007f"));
            says("damaged PARAM.SFO", run(items, from, Files.createDirectories(tmp.resolve("other")), lots), "PS3_GAME/PARAM.SFO is damaged");

            if (args.length == 2) {     // a real copy: everything found at the right size when only the space is lacking
                Path none = Files.createDirectories(tmp.resolve("none"));
                says("real copy", run(GameImport.list(new FileInputStream(args[0])), Path.of(args[1]), none, 0), "Not enough space: 8.1 GB needed");
            }
        } finally {
            try (Stream<Path> all = Files.walk(tmp)) { all.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        }
        System.out.println("GameImportTest PASS, " + checks + " checks");
    }
}
