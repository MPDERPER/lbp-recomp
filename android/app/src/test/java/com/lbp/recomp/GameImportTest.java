package com.lbp.recomp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import java.util.zip.Deflater;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** The import's rules on made-up files, keys and packages, on a PC: scripts/test_import.sh */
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
        public void copyTo(OutputStream out) throws IOException { Files.copy(f.toPath(), out); }
        public FileChannel channel() throws IOException { return new FileInputStream(f).getChannel(); }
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

    // Made-up keys, and an update packed with them the way Sony packs one.
    static final byte[] PKG = random(1, 16), KLIC = random(2, 16), FREE = random(3, 16), SDAT = random(4, 16), EDAT = random(5, 16),
            SELF = random(6, 32), SELF_IV = random(7, 16);

    static byte[] random(int seed, int size) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    static byte[] aes(String mode, int direction, byte[] key, byte[] iv, byte[] in) throws Exception {
        Cipher c = Cipher.getInstance("AES/" + mode + "/NoPadding");
        c.init(direction, new SecretKeySpec(key, "AES"), iv == null ? null : new IvParameterSpec(iv));
        return c.doFinal(in);
    }

    static byte[] lock(String mode, byte[] key, byte[] iv, byte[] in) throws Exception { return aes(mode, Cipher.ENCRYPT_MODE, key, iv, in); }

    static String hex(byte[] b, String format) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format(format, x));
        return s.toString();
    }

    static byte[] keyHeader() {
        String[] names = { "PKG_AES_KEY_IDU", "PKG_AES_KEY", "NP_KLIC_FREE", "NP_KLIC_KEY", "SDAT_KEY", "EDAT_KEY_0" };
        byte[][] keys = { random(8, 16), PKG, FREE, KLIC, SDAT, EDAT };
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < keys.length; i++) s.append("constexpr u8 " + names[i] + "[0x10] = {\n\t" + hex(keys[i], "0x%02X, ") + "\n};\n\n");
        return bytes(s.toString());
    }

    static byte[] keySource() {
        return bytes("arr.emplace_back(0x0001000000000000, 0x0001000000000000, 0x0001, KEY_NPDRM,\n\t\t\"" + hex(SELF, "%02X") + "\",\n\t\t\"" + hex(SELF_IV, "%02X") + "\",\n");
    }

    static byte[] pkg(Object... namesAndData) throws Exception {
        int count = namesAndData.length / 2, at = count * 32;
        byte[] iv = new byte[16];
        Arrays.fill(iv, (byte) 0xFF);       // the counter must carry
        ByteBuffer d = ByteBuffer.allocate(1 << 16);
        for (int i = 0; i < count; i++) {
            byte[] name = bytes((String) namesAndData[2 * i]), data = (byte[]) namesAndData[2 * i + 1];
            d.putInt(32 * i, at).putInt(32 * i + 4, name.length).putInt(32 * i + 24, data == null ? 4 : 3).put(at, name);
            at += name.length;              // unaligned on purpose
            if (data == null) continue;
            d.putLong(32 * i + 8, at).putLong(32 * i + 16, data.length).put(at, data);
            at += data.length;
        }
        return ByteBuffer.allocate(0x80 + at).putInt(0x7F504B47).putInt(0x80000001).putInt(0x14, count).putLong(0x20, 0x80)
                .put(0x70, iv).put(0x80, lock("CTR", PKG, iv, Arrays.copyOf(d.array(), at))).array();
    }

    /** Two segments, a gap between them, one section header. */
    static byte[] elf(byte[] code, byte[] data) {
        int one = 0x100, two = one + code.length + 50, end = two + data.length;
        return ByteBuffer.allocate(end + 0x40).putInt(0x7F454C46).putLong(0x20, 0x40).putLong(0x28, end).putShort(0x38, (short) 2).putShort(0x3C, (short) 1)
                .putLong(0x48, one).putLong(0x60, code.length).putLong(0x80, two).putLong(0x98, data.length)
                .put(one, code).put(two, data).put(end, random(9, 0x40)).array();
    }

    /** The program encrypted: the first segment compressed too, the second not. */
    static byte[] self(byte[] elf, byte[] code, byte[] data) throws Exception {
        int meta = 0x160, headers = 0x280;
        Deflater z = new Deflater();
        z.setInput(code);
        z.finish();
        byte[] packed = new byte[code.length + 100], key = random(10, 16), iv = random(11, 16);
        packed = lock("CTR", key, iv, Arrays.copyOf(packed, z.deflate(packed)));
        byte[] info = Arrays.copyOf(random(12, 16), 0x40), infoIv = random(13, 16);
        System.arraycopy(infoIv, 0, info, 32, 16);
        ByteBuffer m = ByteBuffer.allocate(headers - meta - 0x40).putInt(0xC, 2);
        m.putLong(0x20, headers).putLong(0x28, packed.length).putInt(0x30, 2).putInt(0x34, 0).putInt(0x40, 3).putInt(0x44, 0).putInt(0x48, 1).putInt(0x4C, 2);
        m.putLong(0x50, headers + packed.length).putLong(0x58, data.length).putInt(0x60, 2).putInt(0x64, 1).putInt(0x70, 3).putInt(0x74, 0).putInt(0x78, 1).putInt(0x7C, 1);
        m.put(0x80, key).put(0x90, iv);
        byte[] licence = aes("ECB", Cipher.DECRYPT_MODE, KLIC, null, FREE);
        return ByteBuffer.allocate(headers + packed.length + data.length).putInt(0x53434500).putShort(8, (short) 1).putInt(0xC, meta - 0x20)
                .putLong(0x10, headers).putLong(0x30, 0x70).putLong(0x38, 0xB0).putLong(0x40, 0x120)
                .put(0x70, elf, 0, 0x40).put(0xB0, elf, 0x40, 0x70).put(0x120, elf, elf.length - 0x40, 0x40)
                .put(meta, lock("CBC", licence, new byte[16], lock("CBC", SELF, SELF_IV, info)))
                .put(meta + 0x40, lock("CTR", random(12, 16), infoIv, m.array()))
                .put(headers, packed).put(headers + packed.length, lock("CTR", key, iv, data)).array();
    }

    static byte[] sdat(byte[] plain) throws Exception {
        int block = 0x40, count = (plain.length + block - 1) / block;
        byte[] digest = random(14, 16), id = random(15, 16), key = id.clone();
        for (int i = 0; i < 16; i++) key[i] ^= SDAT[i];
        ByteBuffer b = ByteBuffer.allocate(0x100 + count * (block + 0x20)).putInt(0x4E504400).putInt(0x80, 0x0100003C).putInt(0x84, block).putLong(0x88, plain.length)
                .put(0x40, digest).put(0x60, id);
        for (int n = 0; n < count; n++) {
            ByteBuffer.wrap(id).putInt(12, n);
            byte[] blockKey = aes("CBC", Cipher.DECRYPT_MODE, EDAT, new byte[16], lock("ECB", key, null, id));
            b.put(0x120 + n * (block + 0x20), lock("CBC", blockKey, digest, Arrays.copyOfRange(plain, n * block, (n + 1) * block)));
        }
        return b.array();
    }

    /** null when the import worked, else what the player reads. */
    static String run(List<GameImport.Item> items, Path from, Path to, long free) throws IOException { return run(items, List.of(), from, to, free); }

    static String run(List<GameImport.Item> items, List<GameImport.Item> downloads, Path from, Path to, long free) throws IOException {
        copied = 0;
        GameImport.Progress p = new GameImport.Progress() {
            public void update(String file, long done, long total) { copied = done; }
            public boolean cancelled() { return copied >= stopAfter; }
        };
        try (GameImport g = new GameImport(items, downloads)) {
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

            says("empty folder", run(items, from, to, lots), "No disc copy");

            put(from, "My dump/PS3_GAME/PARAM.SFO", sfo("BCES00141", "01.00"));
            Files.createDirectories(from.resolve("My dump/PS3_GAME/USRDIR"));
            put(from, "dev_hdd0/game/NPUA12345/PARAM.SFO", sfo("NPUA12345", "01.00"));
            Files.createDirectories(from.resolve("dev_hdd0/game/NPUA12345/USRDIR"));
            put(from, "dev_hdd0/game/BCUS98208/PARAM.SFO", sfo("BCUS98208", "01.21"));
            put(from, "dev_hdd0/game/BCUS98208/USRDIR/PATCH.FARC", b);
            put(from, "EBOOT.elf", bytes("other"));
            String wrong = run(items, from, to, lots);
            says("wrong copy", wrong, "BCES00141");
            ok("other games are not named: " + wrong, !wrong.contains("NPUA12345"));

            put(from, "My dump/PS3_GAME/PARAM.SFO", sfo);
            put(from, "dev_hdd0/game/BCUS98208/PARAM.SFO", sfo);
            put(from, "EBOOT.elf", elf);
            says("one file gone", run(items, from, to, lots), "a b.farc is missing from your copy");
            put(from, "My dump/PS3_GAME/usrdir/data/A B.farc", bytes("short"));
            says("cut off", run(items, from, to, lots), "a b.farc is of another size");
            ok("nothing copied from a bad copy", to.resolve("hdd1").toFile().list().length == 0 && to.toFile().list().length == 1);

            put(from, "My dump/PS3_GAME/usrdir/data/A B.farc", bytes("the disc's dXta"));
            says("damaged", run(items, from, to, lots), "A B.farc is not the same", "Copy your disc again");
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

            // The same disc as an image, made by Windows (scripts/make_iso.ps1).
            put(from, "My dump/PS3_GAME/PARAM.SFO", sfo);
            put(from, "My dump/PS3_GAME/USRDIR/EBOOT.BIN", bytes("SCE\0encrypted program"));
            Path iso = from.resolve("My game.ISO"), fromIso = tmp.resolve("from-iso");
            Process make = new ProcessBuilder("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", "scripts/make_iso.ps1",
                    from.resolve("My dump").toString(), iso.toString()).inheritIO().start();
            ok("made an image", make.waitFor() == 0);
            says("folder and image", run(items, from, Files.createDirectories(tmp.resolve("both")), lots), "two copies of the disc");
            Files.move(from.resolve("My dump"), tmp.resolve("My dump"));
            put(from, "other.iso", bytes("not an image"));
            ok("import from an image", run(items, from, Files.createDirectories(fromIso), lots) == null);
            ok("right bytes from an image", Files.mismatch(fromIso.resolve("disc/PS3_GAME/USRDIR/Data/a b.farc"), to.resolve("disc/PS3_GAME/USRDIR/Data/a b.farc")) < 0);
            byte[] image = Files.readAllBytes(iso);
            int at = new String(image, StandardCharsets.ISO_8859_1).indexOf("SCE\0encrypted");
            image[at] ^= 1;
            Files.write(iso, image);
            says("encrypted image", run(items, from, Files.createDirectories(tmp.resolve("enc")), lots), "My game.ISO is still encrypted", "other.iso is not a readable disc image");
            Files.write(iso, java.util.Arrays.copyOf(image, image.length / 2 / 2048 * 2048));
            says("image cut off", run(items, from, Files.createDirectories(tmp.resolve("cut")), lots), "My game.ISO is not a readable disc image");

            // Only the disc copy: the update is downloaded and unpacked.
            byte[] code = random(20, 5000), data = random(21, 333), program = elf(code, data), patch = random(22, 200), big = random(23, 3000), old = bytes("old");
            Path web = tmp.resolve("web"), only = tmp.resolve("only"), got = Files.createDirectories(tmp.resolve("got"));
            put(web, "key_vault.h", keyHeader());
            put(web, "key_vault.cpp", keySource());
            put(web, "A0121.pkg", pkg("USRDIR", null, "USRDIR/big.farc", big, "PARAM.SFO", sfo("BCUS98208", "01.21"), "USRDIR/patch.farc", old));
            put(web, "A0130.pkg", pkg("PARAM.SFO", sfo, "USRDIR/EBOOT.BIN", self(program, code, data), "USRDIR/patch.sdat", sdat(patch), "USRDIR/patch.farc", b));
            StringBuilder list = new StringBuilder();
            for (String name : new String[] { "key_vault.h", "key_vault.cpp", "A0121.pkg", "A0130.pkg" })
                list.append(line(web.resolve(name).toUri().toURL().toString(), Files.readAllBytes(web.resolve(name))));
            List<GameImport.Item> downloads = GameImport.list(new ByteArrayInputStream(bytes(list.toString())));
            String update = "hdd0/game/BCUS98208/";
            List<GameImport.Item> full = GameImport.list(new ByteArrayInputStream(bytes(
                    line("disc/PS3_GAME/PARAM.SFO", sfo) + line("disc/PS3_GAME/USRDIR/Data/a b.farc", a) + line(update + "PARAM.SFO", sfo)
                    + line(update + "USRDIR/big.farc", big) + line(update + "USRDIR/patch.farc", b) + line(update + "USRDIR/patch.sdat", patch) + line("EBOOT.ELF", program))));
            Files.createDirectories(only);
            says("no disc: nothing is downloaded", run(full, downloads, only, got, lots), "No disc copy");
            ok("nothing downloaded", !got.resolve("update").toFile().exists());
            Files.move(tmp.resolve("My dump"), only.resolve("My dump"));

            Files.move(web.resolve("A0130.pkg"), web.resolve("away"));
            says("a package cannot be had", run(full, downloads, only, got, lots), "Could not download A0130.pkg", "internet connection");
            ok("the other one is kept", got.resolve("update/A0121.pkg").toFile().exists() && parts(got) == 0);
            byte[] spoiled = Files.readAllBytes(web.resolve("away"));
            spoiled[spoiled.length - 1] ^= 1;
            put(web, "A0130.pkg", spoiled);
            says("a spoiled download", run(full, downloads, only, got, lots), "A0130.pkg did not arrive", "internet connection");
            put(only, "half.pkg", new byte[(int) Files.size(web.resolve("away"))]);
            says("a bad package in the folder", run(full, downloads, only, got, lots), "half.pkg is not the same", "Remove it");
            Files.delete(only.resolve("half.pkg"));
            put(only, "BCUS98208/PARAM.SFO", sfo);
            put(only, "BCUS98208/USRDIR/patch.farc", bytes("cut off"));     // an installed update that is not whole
            Files.delete(web.resolve("A0121.pkg"));     // must not be downloaded again
            Files.move(web.resolve("away"), only.resolve("renamed by a browser (1).pkg"));
            ok("one package kept, the other from the folder", run(full, downloads, only, got, lots) == null);
            ok("unpacked", GameImport.missing(full, got.toFile()).isEmpty() && parts(got) == 0 && !got.resolve("update").toFile().exists());
            ok("the program", Arrays.equals(Files.readAllBytes(got.resolve("EBOOT.ELF")), program));
            ok("the newest update's PARAM.SFO", Arrays.equals(Files.readAllBytes(got.resolve(update + "PARAM.SFO")), sfo));
            put(web, "key_vault.h", bytes("changed"));
            says("changed keys", run(full, downloads, only, Files.createDirectories(tmp.resolve("keys")), lots), "key_vault.h did not arrive");

            // Your own copy in input/: the disc is found, and Sony's real packages with the real keys give the real program. Needs internet.
            Path input = Path.of("input"), assets = Path.of("android/app/src/main/assets");
            if (Files.exists(input.resolve("disc/PS3_GAME")) && Files.exists(input.resolve("updates"))) {
                List<GameImport.Item> real = GameImport.list(new FileInputStream(assets.resolve("game_files.txt").toFile()));
                List<GameImport.Item> sony = GameImport.list(new FileInputStream(assets.resolve("downloads.txt").toFile()));
                says("real copy", run(real, sony, input.resolve("disc"), Files.createDirectories(tmp.resolve("none")), 0), "Not enough space: 8.5 GB needed");
                real.removeIf(i -> i.path.startsWith("disc/"));
                Path done = Files.createDirectories(tmp.resolve("real"));
                String said = run(real, sony, input.resolve("updates"), done, lots);
                ok("real update: " + said, said == null && GameImport.missing(real, done.toFile()).isEmpty());
                System.out.println("real update unpacked: " + real.size() + " files right");
            }
        } finally {
            try (Stream<Path> all = Files.walk(tmp)) { all.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        }
        System.out.println("GameImportTest PASS, " + checks + " checks");
    }
}
