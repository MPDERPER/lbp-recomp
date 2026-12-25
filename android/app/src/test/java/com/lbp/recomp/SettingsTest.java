package com.lbp.recomp;

import com.lbp.recomp.Settings.Key;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** settings.txt, on a PC: scripts/test_touch.sh */
final class SettingsTest {
    static int checks;

    static void eq(String what, Object want, Object got) {
        checks++;
        if (!want.equals(got)) throw new AssertionError(what + ": want " + want + ", got " + got);
    }

    public static void main(String[] args) throws Exception {
        File folder = Files.createTempDirectory("settings").toFile();
        Path file = folder.toPath().resolve("settings.txt");
        for (Key k : Key.values()) eq("no file: " + k, k.normal, new Settings(folder).get(k));

        Files.write(file, "# mine é\r\nLATER=1.5\nLBP_TOUCH = 2\nLBP_TOUCH_SIZE=999\nLBP_TOUCH_OPACITY=abc\nLBP_TOUCH_INSET=-4\nno sign\n"
                .getBytes(StandardCharsets.UTF_8));
        Settings s = new Settings(folder);
        eq("read", 2, s.get(Key.LBP_TOUCH));
        eq("too big", 130, s.get(Key.LBP_TOUCH_SIZE));
        eq("not a number", 100, s.get(Key.LBP_TOUCH_OPACITY));
        eq("too small", 0, s.get(Key.LBP_TOUCH_INSET));
        s.set(Key.LBP_TOUCH_SIZE, 85);
        s.save();
        eq("other lines are kept, ours are there once", List.of("# mine é", "LATER=1.5", "no sign",
                "LBP_RESOLUTION=100", "LBP_TOUCH=2", "LBP_TOUCH_SIZE=85", "LBP_TOUCH_OPACITY=100", "LBP_TOUCH_INSET=0"),
                Files.readAllLines(file, StandardCharsets.UTF_8));
        eq("saved and read again", 85, new Settings(folder).get(Key.LBP_TOUCH_SIZE));
        eq("no half file left", 1, folder.list().length);
        Files.write(file, List.of("LBP_RESOLUTION=2"));
        eq("double resolution of an older version", 200, new Settings(folder).get(Key.LBP_RESOLUTION));
        Files.delete(file);
        Files.delete(folder.toPath());
        System.out.println("PASS SettingsTest, " + checks + " checks");
    }
}
