package com.lbp.recomp;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * settings.txt in the app's files folder, NAME=value lines: the launcher writes it, the game reads it.
 * No Android classes, so SettingsTest runs on a PC.
 */
final class Settings {
    /** The names are the ones in the file. */
    enum Key {
        LBP_RESOLUTION(100, 50, 200),   // percent of the PS3's 720 rows; the game reads it when it starts
        LBP_STRETCH(0, 0, 1),           // 1: fill a screen that is not 16:9, out of proportion
        LBP_DRIVER(0, 0, 1),            // graphics driver: 0 the device's own, 1 the player's (Driver.java)
        LBP_SMOKE(1, 0, 1),             // 0: never calculate smoke, less work for a weak processor
        LBP_LANGUAGE(-1, -1, 19),       // the PS3's number for it, -1: the device's; the game reads it when it starts
        LBP_OVERLAY(0, 0, 2),           // numbers over the game: 0 none, 1 frame rate and load, 2 everything
        LBP_SECOND(0, 0, 1),            // 1: the companion page on a second screen (DuoScreen.java)
        LBP_TOUCH(1, 0, 2),             // on-screen pad: 0 off, 1 while no controller is connected, 2 always
        LBP_TOUCH_SIZE(100, 70, 130),   // percent
        LBP_TOUCH_OPACITY(100, 20, 100),
        LBP_TOUCH_INSET(0, 0, 12);      // how far the side buttons sit from their edge, percent of the width

        final int normal, min, max;

        Key(int normal, int min, int max) { this.normal = normal; this.min = min; this.max = max; }
    }

    private static final Pattern SPEED = Pattern.compile("^\\[RSX FPS\\].* guest=([0-9.]+) .* gpu_busy=(\\d+)%");

    private static final Pattern PLAYED = Pattern.compile("^\\[RSX vulkan\\] internal resolution x([0-9.]+)");
    static final int DRIVER_REFUSED = -1;

    /** What to offer after a game whose log shows that the graphics chip slowed it down for 20 seconds or more, or 0. set: the resolution chosen now. */
    static int lowerResolution(BufferedReader log, int set) throws IOException {
        int slow = 0, now = 100;
        for (String line; (line = log.readLine()) != null; ) {
            if (line.startsWith("[RSX vulkan] own driver") && line.contains("does not work here")) return DRIVER_REFUSED;
            Matcher played = PLAYED.matcher(line);
            if (played.find()) now = (int) Math.round(Double.parseDouble(played.group(1)) * 100);
            Matcher m = SPEED.matcher(line);        // one line a second
            if (m.find() && Double.parseDouble(m.group(1)) < 27 && Integer.parseInt(m.group(2)) >= 90) slow++;
        }
        int lower = slow < 20 ? 0 : now > 100 ? 100 : now > 50 ? 50 : 0;
        return lower < set ? lower : 0;
    }

    private final Path file;
    private final Map<Key, Integer> values = new EnumMap<>(Key.class);
    private final List<String> others = new ArrayList<>();      // comments and names this version does not know

    /** A missing or unreadable file, or a value that makes no sense, gives the normal settings. */
    Settings(File folder) {
        file = new File(folder, "settings.txt").toPath();
        try {
            // Latin-1 never fails, and gives lines we do not know back byte for byte.
            for (String line : Files.readAllLines(file, StandardCharsets.ISO_8859_1)) if (!read(line)) others.add(line);
        } catch (IOException e) {
            // none yet
        }
    }

    private boolean read(String line) {
        int eq = line.indexOf('=');
        for (Key k : Key.values()) {
            if (eq < 0 || !line.substring(0, eq).trim().equals(k.name())) continue;
            try {
                int value = Integer.parseInt(line.substring(eq + 1).trim());
                boolean times = k == Key.LBP_RESOLUTION && (value == 1 || value == 2);      // how it was written before the sizes in between
                set(k, times ? value * 100 : value);
            } catch (NumberFormatException e) {
                // stays normal
            }
            return true;
        }
        return false;
    }

    int get(Key k) { return values.getOrDefault(k, k.normal); }

    void set(Key k, int value) { values.put(k, Math.max(k.min, Math.min(k.max, value))); }

    void save() throws IOException {
        List<String> lines = new ArrayList<>(others);
        for (Key k : Key.values()) lines.add(k + "=" + get(k));
        Path part = file.resolveSibling("settings.txt.part");
        Files.write(part, lines, StandardCharsets.ISO_8859_1);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
