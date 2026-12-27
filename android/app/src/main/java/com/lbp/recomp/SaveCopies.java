package com.lbp.recomp;

import android.app.ActivityManager;
import android.app.ActivityManager.RunningAppProcessInfo;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore.Files;
import android.provider.MediaStore.MediaColumns;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.file.StandardCopyOption;

/** Copies of the save in Documents/LittleBigPlanet. Android deletes the app's own folder with the app, but not these. */
final class SaveCopies {
    static final String PLACE = Environment.DIRECTORY_DOCUMENTS + "/LittleBigPlanet";
    private static final int KEEP = 8;      // as RACiT's launcher does
    private static final Uri FILES = Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);

    /** In the background, and a failure only goes to the log: it must never stop the game. */
    static void makeSoon(Context context) {
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                make(app);
                prune(app.getContentResolver());
            } catch (IOException | InterruptedException | RuntimeException e) {
                Log.w("lbp", "no copy of the save", e);
            }
        }, "save copy").start();
    }

    /** Copies the save, unless it already has a copy. The launcher and the game are two processes, hence the lock file. */
    static synchronized void make(Context app) throws IOException, InterruptedException {
        Saves saves = new Saves(app.getExternalFilesDir(null));
        if (saves.name() == null) return;
        try (RandomAccessFile l = new RandomAccessFile(new File(app.getFilesDir(), "save-copies.lock"), "rw");
             FileLock lock = l.getChannel().lock()) {
            saves.settle(2000);
            String name = saves.name();
            ContentResolver files = app.getContentResolver();
            try (Cursor c = mine(files)) {
                while (c.moveToNext()) if (c.getString(1).contains(name.substring(name.length() - 8))) return;     // the sum: the date changes with the time zone
            }
            ContentValues v = new ContentValues();
            v.put(MediaColumns.DISPLAY_NAME, name + ".zip");
            v.put(MediaColumns.MIME_TYPE, "application/zip");
            v.put(MediaColumns.RELATIVE_PATH, PLACE);
            v.put(MediaColumns.IS_PENDING, 1);      // hidden until it is whole; Android 11 and newer remove a forgotten one
            Uri copy = files.insert(FILES, v);
            if (copy == null) throw new IOException("Android gave no file in " + PLACE);
            try {
                try (ParcelFileDescriptor f = files.openFileDescriptor(copy, "w"); OutputStream out = new FileOutputStream(f.getFileDescriptor())) {
                    saves.copyTo(out);
                    f.getFileDescriptor().sync();
                }
                v.clear();
                v.put(MediaColumns.IS_PENDING, 0);
                files.update(copy, v, null, null);
            } catch (IOException | RuntimeException e) {
                files.delete(copy, null, null);
                throw e;
            }
        }
    }

    /** The game's last log beside the copies, where a player can reach it to attach it to a report. */
    static void log(Context app) throws IOException {
        File log = new File(app.getExternalFilesDir(null), "log.txt");
        if (!log.exists()) throw new IOException("There is no log yet. Start the game first.");
        ContentValues v = new ContentValues();
        v.put(MediaColumns.DISPLAY_NAME, "LBP Recomp log.txt");     // Android numbers a second one
        v.put(MediaColumns.MIME_TYPE, "text/plain");
        v.put(MediaColumns.RELATIVE_PATH, PLACE);
        Uri copy = app.getContentResolver().insert(FILES, v);
        if (copy == null) throw new IOException("Android gave no file in " + PLACE);
        try (OutputStream out = app.getContentResolver().openOutputStream(copy)) {
            if (out == null) throw new IOException("Android gave no file in " + PLACE);
            java.nio.file.Files.copy(log.toPath(), out);
        } catch (IOException | RuntimeException e) {
            app.getContentResolver().delete(copy, null, null);
            throw e;
        }
    }

    private static synchronized void prune(ContentResolver files) {
        try (Cursor c = mine(files)) {
            for (int i = 0; c.moveToNext(); i++)
                if (i >= KEEP) files.delete(ContentUris.withAppendedId(FILES, c.getLong(0)), null, null);
        }
    }

    static boolean gameRuns(Context context) {
        for (RunningAppProcessInfo p : context.getSystemService(ActivityManager.class).getRunningAppProcesses())
            if (p.processName.endsWith(":game")) return true;
        return false;
    }

    /** Puts the copy the player picked back, after a copy of the save it replaces. */
    static synchronized void restore(Context app, Uri picked) throws IOException, InterruptedException {
        File zip = new File(app.getCacheDir(), "save.zip");
        try {       // first the picked file: the right to read it ends with the settings screen
            try (InputStream in = app.getContentResolver().openInputStream(picked)) {
                if (in == null) throw new IOException("This file cannot be read.");
                java.nio.file.Files.copy(in, zip.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            make(app);
            if (gameRuns(app)) throw new IOException("Close the game first.");
            new Saves(app.getExternalFilesDir(null)).restore(zip);
        } finally {
            zip.delete();
        }
    }

    /** The newest copy's name without ".zip", or null. */
    static String newest(Context context) {
        try (Cursor c = mine(context.getContentResolver())) {
            return c.moveToNext() ? c.getString(1).replace(".zip", "") : null;
        } catch (RuntimeException e) {
            return null;        // no reason to lose the settings screen
        }
    }

    /** This installation's copies, newest first: Android does not show an app what an earlier installation left. */
    private static Cursor mine(ContentResolver files) {
        Cursor c = files.query(FILES, new String[] { MediaColumns._ID, MediaColumns.DISPLAY_NAME },
                MediaColumns.RELATIVE_PATH + "=? AND " + MediaColumns.DISPLAY_NAME + " LIKE '% LittleBigPlanet%.zip'",
                new String[] { PLACE + "/" }, MediaColumns._ID + " DESC");     // not by date: the clock may have been wrong
        if (c == null) throw new IllegalStateException("Android's file list does not answer");
        return c;
    }
}
