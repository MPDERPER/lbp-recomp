package com.lbp.recomp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The player's own graphics driver, on a PC: scripts/test_touch.sh */
final class DriverTest {
    static int checks;

    static void eq(String what, Object want, Object got) {
        checks++;
        if (want == null ? got != null : !want.equals(got)) throw new AssertionError(what + ": want " + want + ", got " + got);
    }

    static byte[] elf(int machine) {
        byte[] b = new byte[64];
        b[0] = 0x7F; b[1] = 'E'; b[2] = 'L'; b[3] = 'F'; b[4] = 2; b[18] = (byte)machine;
        return b;
    }

    static byte[] zip(Object... files) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (int i = 0; i < files.length; i += 2) {
                z.putNextEntry(new ZipEntry((String)files[i]));
                z.write(files[i + 1] instanceof String ? ((String)files[i + 1]).getBytes(StandardCharsets.UTF_8) : (byte[])files[i + 1]);
            }
        }
        return out.toByteArray();
    }

    static String error(Driver d, byte[] zip) {
        try { d.install(new ByteArrayInputStream(zip), 33); return null; } catch (IOException e) { return e.getMessage().substring(0, 21); }
    }

    public static void main(String[] args) throws Exception {
        File inner = Files.createTempDirectory("driver").toFile();
        Driver d = new Driver(inner);
        String meta = "{ \"schemaVersion\": 1, \"name\": \"Turnip\", \"driverVersion\" : \"26.1\", \"minApi\": 28, \"libraryName\": \"vulkan.ad.so\" }";
        eq("none", null, d.name());
        eq("good", null, error(d, zip("meta.json", meta, "vulkan.ad.so", elf(0xB7), "../evil.so", elf(0xB7), "a/b.so", "x", "..", "x")));
        eq("name", "Turnip 26.1", d.name());
        eq("library", "vulkan.ad.so", d.library());
        eq("nothing outside or in folders", 2, new File(d.path()).list().length);
        eq("alone", 1, inner.list().length);
        d.inUse(true);
        eq("crashed", true, d.crashed());
        eq("no zip", "This is not a driver ", error(d, "hello".getBytes()));
        eq("no meta", "This is not a driver ", error(d, zip("vulkan.ad.so", elf(0xB7))));
        eq("wrong chip", "This driver has no li", error(d, zip("meta.json", meta, "vulkan.ad.so", elf(0x3E))));
        eq("library missing", "This driver has no li", error(d, zip("meta.json", meta)));
        eq("library elsewhere", "This driver has no li", error(d, zip("meta.json", meta.replace("vulkan.ad", "../vulkan.ad"), "vulkan.ad.so", elf(0xB7))));
        byte[] big = new byte[130 << 20];
        eq("a zip of something else", "This is not a driver ", error(d, zip("game/a", big, "game/b", big)));
        eq("a driver that is too big", "This file is too big ", error(d, zip("meta.json", meta, "a", big, "b", big)));
        eq("too new", "This driver needs a n", error(d, zip("meta.json", meta.replace("28", "36"), "vulkan.ad.so", elf(0xB7))));
        eq("the old one is still there", "Turnip 26.1", d.name());
        eq("replace", null, error(d, zip("meta.json", meta.replace("26.1", "26.2"), "vulkan.ad.so", elf(0xB7))));
        eq("replaced", "Turnip 26.2", d.name());
        eq("a new one has not crashed", false, d.crashed());
        eq("in a folder of its own", null, error(d, zip("My Turnip/", "", "My Turnip/meta.json", meta.replace("26.1", "26.3"), "My Turnip/vulkan.ad.so", elf(0xB7), "evil.so", "x")));
        eq("from the folder", "Turnip 26.3", d.name());
        eq("only the folder's files", 2, new File(d.path()).list().length);
        for (File f : new File(d.path()).listFiles()) f.delete();
        Files.delete(new File(d.path()).toPath());
        Files.delete(inner.toPath());
        System.out.println("PASS DriverTest, " + checks + " checks");
    }
}
