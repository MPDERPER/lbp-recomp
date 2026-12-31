package com.lbp.recomp;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * The graphics driver the player brought: a zip with meta.json and its libraries, the form Turnip builds for
 * libadrenotools come in. One at a time, in the app's inner storage: Android loads no libraries from the shared one.
 * No Android classes, so DriverTest runs on a PC.
 */
final class Driver {
    private static final long MOST = 256L << 20;
    private static final String NO_META = "This is not a driver file: it has no meta.json that names a library.";
    private final File folder, mark;

    Driver(File inner) {
        folder = new File(inner, "driver");
        mark = new File(inner, "driver-in-use");
    }

    /** With the slash at its end that libadrenotools counts on. */
    String path() { return folder.getPath() + "/"; }

    /** What it calls itself, or null without a driver. */
    String name() {
        String meta = meta(folder);
        if (meta == null) return null;
        String name = value(meta, "name"), version = value(meta, "driverVersion");
        if (name == null) name = library();
        return version == null || name.contains(version) ? name : name + " " + version;
    }

    String library() {
        String meta = meta(folder);
        return meta == null ? null : value(meta, "libraryName");
    }

    /** Unpacks and checks the file; the driver from before stays until the new one is whole. */
    void install(InputStream file, int api) throws IOException {
        File part = new File(folder.getPath() + ".part");
        delete(part);
        Files.createDirectories(part.toPath());
        try {
            // Through a file, not as a stream: some zips only tell in the list at their end how long their files are.
            File whole = new File(part, "zip");
            copy(file, whole, MOST);
            try (ZipFile zip = new ZipFile(whole)) {
                String top = null;      // the folder meta.json is in: some zips have everything one folder deeper
                for (ZipEntry e : Collections.list(zip.entries()))
                    if (e.getName().matches("([^/]*/)?meta\\.json") && (top == null || e.getName().length() < top.length() + 9))
                        top = e.getName().substring(0, e.getName().length() - 9);
                if (top == null) throw new IOException(NO_META);
                long left = MOST;
                for (ZipEntry e : Collections.list(zip.entries())) {
                    String name = e.getName().startsWith(top) ? e.getName().substring(top.length()) : "";
                    if (e.isDirectory() || name.equals("zip") || !name.matches("[\\w+-][\\w.+-]*")) continue;     // only plain names: nothing may land outside the folder
                    File out = new File(part, name);
                    try (InputStream in = zip.getInputStream(e)) { left -= copy(in, out, left); }
                    out.setReadOnly();
                }
            } catch (ZipException e) {
                throw new IOException("This is not a driver file: it is not a zip (" + e.getMessage() + ").");
            }
            whole.delete();
            String meta = meta(part), library = meta == null ? null : value(meta, "libraryName");
            if (library == null) throw new IOException(NO_META);
            if (!isArm64(new File(part, new File(library).getName())) || !library.equals(new File(library).getName()))
                throw new IOException("This driver has no library for this kind of device.");
            Matcher min = Pattern.compile("\"minApi\"\\s*:\\s*(\\d{1,4})").matcher(meta);
            if (min.find() && Integer.parseInt(min.group(1)) > api) throw new IOException("This driver needs a newer Android.");
            delete(folder);
            Files.move(part.toPath(), folder.toPath(), StandardCopyOption.ATOMIC_MOVE);
            mark.delete();
        } finally {
            delete(part);
        }
    }

    /** The game is on the screen with this driver. A crash leaves the mark. */
    void inUse(boolean yes) {
        try {
            if (yes) Files.write(mark.toPath(), new byte[0]); else mark.delete();
        } catch (IOException e) {
            // then a crash is not noticed
        }
    }

    boolean crashed() { return mark.exists(); }

    private static String meta(File folder) {
        try {
            File f = new File(folder, "meta.json");
            return f.length() > 1 << 16 ? null : new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /** A string of that small file. shortcut: no escapes, driver files have none; a JSON reader when one does. */
    private static String value(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"\\\\]+)\"").matcher(json);
        return m.find() ? m.group(1).trim() : null;
    }

    private static long copy(InputStream in, File to, long most) throws IOException {
        long all = 0;
        byte[] buffer = new byte[1 << 16];
        try (OutputStream o = Files.newOutputStream(to.toPath())) {
            for (int n; (n = in.read(buffer)) > 0; o.write(buffer, 0, n))
                if ((all += n) > most) throw new IOException("This file is too big for a driver.");
        }
        return all;
    }

    private static boolean isArm64(File library) throws IOException {
        byte[] b = new byte[20];
        try (InputStream in = Files.newInputStream(library.toPath())) {
            return in.read(b) == b.length && b[0] == 0x7F && b[1] == 'E' && b[2] == 'L' && b[3] == 'F' && b[4] == 2 && (b[18] & 0xFF) == 0xB7;
        } catch (java.nio.file.NoSuchFileException e) {
            return false;
        }
    }

    private static void delete(File folder) throws IOException {
        File[] files = folder.listFiles();      // flat: install makes no folders in it
        if (files == null) return;
        for (File f : files) f.delete();        // not Files.delete: a PC keeps read-only files from it
        if (!folder.delete()) throw new IOException("The driver from before cannot be removed.");
    }
}
