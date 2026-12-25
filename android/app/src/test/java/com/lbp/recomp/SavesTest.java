package com.lbp.recomp;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The save's copies with made-up saves, on a PC: scripts/test_touch.sh */
final class SavesTest {
    static int checks;
    static final String GAME = "hdd0/game/" + Saves.FOLDER + "/";

    static void ok(String what, boolean good) {
        checks++;
        if (!good) throw new AssertionError(what);
    }

    static void put(Path base, String name, String text, long time) throws IOException {
        Path f = base.resolve(name);
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
        f.toFile().setLastModified(time);
    }

    /** Every file under base: name, text and time in seconds. */
    static Map<String, String> all(Path base) throws IOException {
        Map<String, String> m = new TreeMap<>();
        try (Stream<Path> s = Files.walk(base)) {
            for (Path p : (Iterable<Path>) s.filter(Files::isRegularFile)::iterator)
                m.put(base.relativize(p).toString().replace('\\', '/'), Files.readString(p, StandardCharsets.ISO_8859_1) + "@" + p.toFile().lastModified() / 1000);
        }
        return m;
    }

    static File file(Path dir, String name, byte[] data) throws IOException { return Files.write(dir.resolve(name), data).toFile(); }

    static byte[] zip(String... namesAndTexts) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            for (int i = 0; i < namesAndTexts.length; i += 2) {
                z.putNextEntry(new ZipEntry(namesAndTexts[i]));
                z.write(namesAndTexts[i + 1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return o.toByteArray();
    }

    static void refused(String what, Path base, File copy) throws IOException {
        Map<String, String> before = all(base);
        boolean stopped = false;
        try {
            new Saves(base.toFile()).restore(copy);
        } catch (IOException e) {
            stopped = true;
        }
        ok(what + " is refused", stopped);
        ok(what + " changes nothing", all(base).equals(before));
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("saves"), a = root.resolve("a"), b = root.resolve("b"), zips = root.resolve("zips");
        Files.createDirectories(zips);
        Files.createDirectories(a);
        ok("no save, no name", new Saves(a.toFile()).name() == null);

        long t = 1_766_692_213_250L;      // a zip keeps whole seconds only
        put(a, GAME + "ICON0.PNG", "icon", t - 60_000);
        ok("a picture alone is no save", new Saves(a.toFile()).name() == null);
        put(a, GAME + "USRDIR/bigfart1", "levels", t);
        put(a, GAME + "USRDIR/littlefart18", "profile", t - 1000);
        Saves s = new Saves(a.toFile());
        String name = s.name();
        ok("the name is a date: " + name, name.matches("\\d{4}-\\d\\d-\\d\\d \\d\\d\\.\\d\\d\\.\\d\\d LittleBigPlanet [0-9a-f]{8}"));
        s.settle(1);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        s.copyTo(o);
        byte[] copy = o.toByteArray();
        File good = file(zips, "good.zip", copy);

        // A new installation: nothing there yet.
        Files.createDirectories(b);
        new Saves(b.toFile()).restore(good);
        ok("the same files, texts and times", all(b).equals(all(a)));
        ok("and so the same name", new Saves(b.toFile()).name().equals(name));

        // Another save there: replaced whole, nothing left of it, nothing else touched.
        put(b, GAME + "USRDIR/littlefart99", "newer", t + 5000);
        put(b, "hdd0/game/BCUS98208/EBOOT.BIN", "game", t);
        new Saves(b.toFile()).restore(good);
        Map<String, String> want = all(a);
        want.put("hdd0/game/BCUS98208/EBOOT.BIN", "game@" + t / 1000);
        ok("the old save is replaced, the game is not", all(b).equals(want));

        // One file dated in the future: later saves still get names of their own.
        put(b, GAME + "USRDIR/bigfart1", "levels", t + 90_000_000_000L);
        String first = new Saves(b.toFile()).name();
        put(b, GAME + "USRDIR/littlefart18", "profile", t + 60_000);
        ok("a save after a wrong clock is a new one", !new Saves(b.toFile()).name().equals(first));
        new Saves(b.toFile()).restore(good);

        // Copies that must not get in.
        String in = Saves.FOLDER + "/";
        refused("a text file", b, file(zips, "text.zip", "hello".getBytes()));
        refused("an empty file", b, file(zips, "none.zip", new byte[0]));
        refused("another zip", b, file(zips, "other.zip", zip("photo.jpg", "x")));
        refused("a zip without a save", b, file(zips, "icon.zip", zip(in + "ICON0.PNG", "x")));
        refused("a path that climbs out", b, file(zips, "climb.zip", zip(in + "USRDIR/littlefart1", "x", in + "../../env.txt", "x")));
        refused("a neighbour with a longer name", b, file(zips, "long.zip", zip(in + "USRDIR/littlefart1", "x", Saves.FOLDER + "2/x", "x")));
        for (int cut = 1; cut < copy.length; cut += 7)
            refused("a copy cut at " + cut, b, file(zips, "cut.zip", java.util.Arrays.copyOf(copy, cut)));
        byte[] bad = zip(in + "USRDIR/littlefart1", "x".repeat(50) + "abcdefghijklmnopqrstuvwxyz");
        int at = 30 + (in + "USRDIR/littlefart1").length() + 12;
        bad[at] ^= 1;
        refused("a copy with a wrong bit", b, file(zips, "bit.zip", bad));

        // Killed between the two renames.
        Files.move(b.resolve(GAME), b.resolve("save-old"));
        ok("the save comes back", name.equals(new Saves(b.toFile()).name()) && all(b).equals(want));

        // The game saves during the copy.
        boolean noticed = false;
        try {
            new Saves(b.toFile()).copyTo(new OutputStream() {
                @Override public void write(int x) throws IOException { put(b, GAME + "USRDIR/littlefart19", "new", t + 9000); }
            });
        } catch (IOException e) {
            noticed = true;
        }
        ok("a save during the copy is noticed", noticed);

        // The game is still saving when the copy wants to start.
        Thread game = new Thread(() -> {
            try {
                for (int i = 0; i < 9; i++) {
                    put(b, GAME + "USRDIR/littlefart20", "x".repeat(i), t + 10_000);
                    Thread.sleep(100);
                }
            } catch (IOException | InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        game.start();
        Thread.sleep(50);
        new Saves(b.toFile()).settle(300);
        ok("settle waits for the last write", all(b).get(GAME + "USRDIR/littlefart20").startsWith("x".repeat(8) + "@"));

        try (Stream<Path> f = Files.walk(root)) { f.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        System.out.println("PASS SavesTest, " + checks + " checks");
    }
}
