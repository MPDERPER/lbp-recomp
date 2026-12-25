package com.lbp.recomp;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** The game's save folder: into a zip, and back from one. No Android classes, so SavesTest runs on a PC. */
final class Saves {
    static final String FOLDER = "BCUS98148_USER1";     // the game's own name for it

    private final File save, fresh, old;

    Saves(File base) {
        save = new File(base, "hdd0/game/" + FOLDER);
        fresh = new File(base, "save-new");
        old = new File(base, "save-old");
        if (!save.exists()) old.renameTo(save);     // the app was killed between the two renames of restore()
    }

    /** Waits until nothing has changed for a while: the game may be saving. */
    void settle(long millis) throws IOException, InterruptedException {
        List<String> now = state();
        for (int i = 0; i < 10; i++) {
            Thread.sleep(millis);
            List<String> was = now;
            now = state();
            if (now.equals(was)) return;
        }
        throw new IOException("the game keeps saving");
    }

    /** The copy's name; null without a save. The date first, as file pickers cut long names off; the sum, as the device's clock may have been wrong. */
    String name() {
        if (!isSave(save)) return null;
        long last = 0;
        CRC32 sum = new CRC32();
        for (File f : files(save)) {
            last = Math.max(last, f.lastModified());
            sum.update((inside(f) + " " + f.length() + " " + f.lastModified() / 1000 + "\n").getBytes(StandardCharsets.UTF_8));   // a zip keeps whole seconds
        }
        return new SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(new Date(last)) + String.format(" LittleBigPlanet %08x", sum.getValue());
    }

    void copyTo(OutputStream out) throws IOException {
        List<String> before = state();
        ZipOutputStream zip = new ZipOutputStream(out);
        for (File f : files(save)) {
            ZipEntry e = new ZipEntry(FOLDER + "/" + inside(f));
            e.setLastModifiedTime(FileTime.fromMillis(f.lastModified()));
            zip.putNextEntry(e);
            Files.copy(f.toPath(), zip);
            zip.closeEntry();
        }
        zip.finish();
        if (!state().equals(before)) throw new IOException("the game saved meanwhile");
    }

    /** Puts a copy in the place of the save, or changes nothing. The game must not be running. */
    void restore(File copy) throws IOException {
        delete(fresh);
        try (ZipFile zip = new ZipFile(copy)) {
            String inside = new File(fresh, FOLDER).getCanonicalPath() + File.separator;
            for (ZipEntry e : Collections.list(zip.entries())) {
                if (e.isDirectory()) continue;
                File f = new File(fresh, e.getName()).getCanonicalFile();
                if (!f.getPath().startsWith(inside)) throw new IOException("This file is not a copy of your save.");
                Files.createDirectories(f.getParentFile().toPath());
                CRC32 sum = new CRC32();        // ZipFile does not check it
                try (InputStream in = new CheckedInputStream(zip.getInputStream(e), sum); FileOutputStream out = new FileOutputStream(f)) {
                    byte[] buffer = new byte[1 << 16];
                    for (int n; (n = in.read(buffer)) >= 0; ) out.write(buffer, 0, n);
                    out.getFD().sync();     // the old save is deleted soon after
                }
                if (sum.getValue() != e.getCrc()) throw new IOException("This copy is damaged.");
                f.setLastModified(e.getLastModifiedTime().toMillis());
            }
            File got = new File(fresh, FOLDER);
            if (!isSave(got)) throw new IOException("This file is not a copy of your save.");
            Files.createDirectories(save.getParentFile().toPath());
            delete(old);
            if (save.exists() && !save.renameTo(old)) throw new IOException("Your save could not be moved aside.");
            if (!got.renameTo(save)) {
                old.renameTo(save);
                throw new IOException("The copy could not be put in place.");
            }
            delete(old);
        } catch (ZipException e) {
            throw new IOException("This file is not a copy of your save, or it is damaged.", e);
        } finally {
            delete(fresh);
        }
    }

    private static boolean isSave(File folder) {
        String[] names = new File(folder, "USRDIR").list();
        if (names != null) for (String n : names) if (n.matches("(big|little)fart\\d+")) return true;
        return false;
    }

    private List<String> state() {
        List<String> all = new ArrayList<>();
        for (File f : files(save)) all.add(inside(f) + " " + f.length() + " " + f.lastModified());
        return all;
    }

    private String inside(File f) { return save.toPath().relativize(f.toPath()).toString().replace(File.separatorChar, '/'); }

    private static List<File> files(File folder) {
        List<File> all = new ArrayList<>();
        File[] here = folder.listFiles();
        if (here == null) return all;
        for (File f : here) {
            if (f.isDirectory()) all.addAll(files(f));
            else all.add(f);
        }
        Collections.sort(all);
        return all;
    }

    private static void delete(File f) {
        File[] here = f.listFiles();
        if (here != null) for (File c : here) delete(c);
        f.delete();
    }
}
