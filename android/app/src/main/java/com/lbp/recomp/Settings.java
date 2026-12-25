package com.lbp.recomp;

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

/**
 * settings.txt in the app's files folder, NAME=value lines: the launcher writes it, the game reads it.
 * No Android classes, so SettingsTest runs on a PC.
 */
final class Settings {
    /** The names are the ones in the file. */
    enum Key {
        LBP_RESOLUTION(100, 50, 200),   // percent of the PS3's 720 rows; the game reads it when it starts
        LBP_TOUCH(1, 0, 2),             // on-screen pad: 0 off, 1 while no controller is connected, 2 always
        LBP_TOUCH_SIZE(100, 70, 130),   // percent
        LBP_TOUCH_OPACITY(100, 20, 100),
        LBP_TOUCH_INSET(0, 0, 12);      // how far the side buttons sit from their edge, percent of the width

        final int normal, min, max;

        Key(int normal, int min, int max) { this.normal = normal; this.min = min; this.max = max; }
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
