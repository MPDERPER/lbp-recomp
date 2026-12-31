package com.lbp.recomp;

import com.lbp.recomp.Settings.Key;

import java.io.BufferedReader;
import java.io.File;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** settings.txt, on a PC: scripts/test_touch.sh */
final class SettingsTest {
    static int checks;

    static void eq(String what, Object want, Object got) {
        checks++;
        if (!want.equals(got)) throw new AssertionError(what + ": want " + want + ", got " + got);
    }

    static int lower(String log, int now) throws Exception { return Settings.lowerResolution(new BufferedReader(new StringReader(log)), now); }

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
                "LBP_RESOLUTION=100", "LBP_STRETCH=0", "LBP_DRIVER=0", "LBP_SMOKE=1", "LBP_LANGUAGE=-1", "LBP_OVERLAY=0", "LBP_TOUCH=2", "LBP_TOUCH_SIZE=85", "LBP_TOUCH_OPACITY=100", "LBP_TOUCH_INSET=0"),
                Files.readAllLines(file, StandardCharsets.UTF_8));
        eq("saved and read again", 85, new Settings(folder).get(Key.LBP_TOUCH_SIZE));
        eq("no half file left", 1, folder.list().length);
        Files.write(file, List.of("LBP_RESOLUTION=2"));
        eq("double resolution of an older version", 200, new Settings(folder).get(Key.LBP_RESOLUTION));
        Files.delete(file);
        Files.delete(folder.toPath());

        String slow = "[RSX FPS] display=19.90 guest=19.90 avg_ms=50.25 p95_ms=66.70 max_ms=70.00 age_s=0.00 clock=host_present_call window=1 gpu_busy=97%\n";
        eq("graphics chip too slow", 50, lower(slow.repeat(20), 100));
        String high = "[RSX vulkan] internal resolution x1.5: 1280x1080\n", low = "[RSX vulkan] internal resolution x0.5: 1280x360\n";
        eq("from a high one", 100, lower(high + slow.repeat(20), 150));
        eq("already the lowest", 0, lower(low + slow.repeat(20), 50));
        eq("lower chosen since", 0, lower(high + slow.repeat(20), 100));
        eq("driver of their own", Settings.DRIVER_REFUSED, lower("[RSX vulkan] own driver a.so: does not work here, using the device's own\n" + slow, 100));
        eq("only a moment", 0, lower(slow.repeat(19), 100));
        eq("the processor is too slow", 0, lower(slow.replace("97%", "60%").repeat(99), 100));
        eq("fast enough", 0, lower(slow.replace("guest=19.90", "guest=29.97").repeat(99), 100));
        eq("not measured", 0, lower(slow.replace("97%", "?").repeat(99), 100));
        eq("their language", 5, Language.of(-1, Locale.ITALY));
        eq("a Norwegian phone", 15, Language.of(-1, Locale.forLanguageTag("nb-NO")));
        eq("one the game does not have", 1, Language.of(-1, Locale.forLanguageTag("tr")));
        eq("Japanese, number 0", 0, Language.of(0, Locale.ITALY));
        System.out.println("PASS SettingsTest, " + checks + " checks");
    }
}
