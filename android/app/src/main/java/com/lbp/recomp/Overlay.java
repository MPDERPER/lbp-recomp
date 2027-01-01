package com.lbp.recomp;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.Locale;

/** Frame rate and load in a corner of the game, as chosen in the settings. Touches go through it. */
final class Overlay extends TextView {
    /** out: game frames in the last second, their average, 95th percentile and longest time in ms, graphics chip load in % or -1. Returns the busiest threads. */
    private static native String nativeStats(float[] out);

    static void stats(float[] out) { nativeStats(out); }

    private static final int EVERY_MS = 1000, CORES = Runtime.getRuntime().availableProcessors();
    private final Runnable tick = this::tick;
    private final float[] stats = new float[5];
    private int mode;
    private long cpu, at;

    Overlay(Context context) {
        super(context);
        setTypeface(Typeface.MONOSPACE);
        setTextSize(12);
        setTextColor(0xFFFFFFFF);
        setBackgroundColor(0x99000000);
        int pad = Math.round(4 * getResources().getDisplayMetrics().density);
        setPadding(2 * pad, pad, 2 * pad, pad);
        apply();
    }

    private void apply() {
        mode = new Settings(getContext().getExternalFilesDir(null)).get(Settings.Key.LBP_OVERLAY);
        setVisibility(mode == 0 ? GONE : VISIBLE);
        removeCallbacks(tick);
        cpu = Process.getElapsedCpuTime();
        at = SystemClock.elapsedRealtime();
        if (mode != 0) postDelayed(tick, EVERY_MS);
    }

    /** The player may come back from the launcher's settings. */
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) apply();
    }

    @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }

    private void tick() {
        postDelayed(tick, EVERY_MS);
        String threads = nativeStats(stats);
        long cpuNow = Process.getElapsedCpuTime(), now = SystemClock.elapsedRealtime();
        float cores = (cpuNow - cpu) / (float) Math.max(1, now - at);
        cpu = cpuNow;
        at = now;
        String gpu = stats[4] < 0 ? "?" : Math.round(stats[4]) + "%";
        int load = Math.round(cores * 100 / CORES);
        if (mode == 1) {
            setText(String.format(Locale.ROOT, "%.0f fps  CPU %d%%  GPU %s", stats[0], load, gpu));
            return;
        }
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.ROOT, "%.1f fps (full speed: 30)\nframe %.1f ms, slow %.1f, worst %.1f\n", stats[0], stats[1], stats[2], stats[3]));
        s.append(String.format(Locale.ROOT, "CPU %d%%, %.1f of %d cores\nMHz", load, cores, CORES));
        for (int i = 0; i < CORES; i++) {
            long khz = number("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            s.append(i == 4 ? "\n   " : "").append(khz < 0 ? " ?" : " " + khz / 1000);
        }
        s.append("\nGPU ").append(gpu);
        long pages = number("/proc/self/statm");       // its second number: what is really in memory
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        getContext().getSystemService(ActivityManager.class).getMemoryInfo(m);
        s.append(String.format(Locale.ROOT, "\nmemory %.1f GB, %.1f GB free", pages * Os.sysconf(OsConstants._SC_PAGESIZE) / 1e9, m.availMem / 1e9));
        Intent battery = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) s.append(String.format(Locale.ROOT, "\nbattery %.1f °C", battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f));
        s.append(", heat ").append(getContext().getSystemService(PowerManager.class).getCurrentThermalStatus()).append(" of 6");
        s.append("\nbusiest threads, last 10 s\n").append(threads.trim());
        setText(s);
    }

    /** The first number of a small system file, or the second if there is one; -1 if it cannot be read. */
    private static long number(String file) {
        try (BufferedReader r = new BufferedReader(new FileReader(file))) {
            String[] parts = r.readLine().trim().split(" ");
            return Long.parseLong(parts[Math.min(1, parts.length - 1)]);
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }
}
