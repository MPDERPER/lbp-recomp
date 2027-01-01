package com.lbp.recomp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.widget.OverScroller;

import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.Date;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** The lower screen: the running level, controls that only a touch screen can offer, trophies and the device. All of its art is drawn here. */
final class DuoView extends View {
    private static final int W = 1240, H = 1080, TABS = 960;
    private static final int INK = Paper.INK, PALE = Paper.PALE;
    private static final Typeface BOLD = Typeface.create("sans-serif-black", Typeface.NORMAL), PLAIN = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private enum Page { PLAY("Play", Paper.PINK), TROPHIES("Trophies", Paper.ORANGE), DEVICE("Device", Paper.BLUE);
        final String name; final int color;
        Page(String name, int color) { this.name = name; this.color = color; } }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Map<Page, Paper> tabs = new EnumMap<>(Page.class);
    private final Paper board, pink, orange, blue, cream, green, purple;
    private final GameState game = new GameState();
    private final DuoPad pad = new DuoPad();
    private final Trophies trophies;
    private final OverScroller scroller;
    private final Runnable tick = this::tick;
    private final long began = SystemClock.elapsedRealtime();
    private final float[] stats = new float[5];

    private Page page = Page.PLAY;
    private boolean dark, scrolling;
    private long print, second;
    private String clock = "", battery = "", heat = "";
    private float scroll, lastY, marker = Float.NaN;
    private int peek = -1, finger = -1;
    private VelocityTracker speed;

    DuoView(Context context, Activity activity) {
        super(context);
        board = new Paper(activity, 0);
        pink = new Paper(activity, Paper.PINK);
        orange = new Paper(activity, Paper.ORANGE);
        blue = new Paper(activity, Paper.BLUE);
        cream = new Paper(activity, Paper.CREAM);
        green = new Paper(activity, Paper.GREEN);
        purple = new Paper(activity, Paper.PURPLE);
        for (Page t : Page.values()) tabs.put(t, new Paper(activity, t.color));
        scroller = new OverScroller(context);
        File folder = activity.getExternalFilesDir(null);
        trophies = new Trophies(folder);
        new Thread(() -> {
            try {
                trophies.load();
            } catch (IOException | RuntimeException e) {
                Log.w("lbp", "no trophy list", e);
            }
            postInvalidate();
        }, "trophies").start();
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); tick(); }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        pad.clear();
        TouchPad.second(DuoPad.REST);
        super.onDetachedFromWindow();
    }

    /** Looks at the game 15 times a second while the page with its numbers shows, and draws only what changed. */
    private void tick() {
        postDelayed(tick, dark || page != Page.PLAY ? 500 : 66);
        if (dark) return;
        long now = SystemClock.elapsedRealtime();
        boolean draw = false;
        if (now - second >= 1000) {
            second = now;
            draw = slow();
        }
        if (page == Page.PLAY) {
            game.update();
            long seen = game.print();
            draw |= seen != print;
            print = seen;
        }
        if (draw) invalidate();
    }

    private boolean slow() {
        String before = clock + battery + heat;
        clock = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date());
        Intent b = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            battery = b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)) + "%"
                    + (b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ? " +" : "");
            heat = String.format(Locale.ROOT, "%.0f °C", b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f);
        }
        boolean trophy = trophies.refresh();
        if (page == Page.DEVICE) Overlay.stats(stats);
        return trophy || page == Page.DEVICE || !before.equals(clock + battery + heat);
    }

    // ---- touch

    private float scale() { return Math.min(getWidth() / (float) W, getHeight() / (float) H); }
    private float left() { return (getWidth() - W * scale()) / 2; }
    private float top() { return (getHeight() - H * scale()) / 2; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int i = e.getActionIndex();
        float x = (e.getX(i) - left()) / scale(), y = (e.getY(i) - top()) / scale();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pad.clear();
                if (dark) { dark = false; print = 0; tick0(); return true; }
                // fall through
            case MotionEvent.ACTION_POINTER_DOWN:
                if (y > TABS) { choose(Page.values()[Math.max(0, Math.min(2, (int) (x * 3 / W)))]); break; }
                if (page == Page.PLAY) pad.down(e.getPointerId(i), x, y);
                else if (finger < 0) {
                    finger = e.getPointerId(i);
                    lastY = y;
                    scrolling = false;
                    scroller.abortAnimation();
                    speed = VelocityTracker.obtain();
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (page == Page.PLAY) {
                    for (int n = 0; n < e.getPointerCount(); n++) pad.move(e.getPointerId(n), (e.getX(n) - left()) / scale(), (e.getY(n) - top()) / scale());
                    break;
                }
                int at = finger < 0 ? -1 : e.findPointerIndex(finger);
                if (at < 0) break;
                speed.addMovement(e);
                float now = (e.getY(at) - top()) / scale();
                if (!scrolling && Math.abs(now - lastY) < 14) break;
                scrolling = true;
                scroll = limit(scroll + lastY - now);
                lastY = now;
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                pad.up(e.getPointerId(i));
                if (e.getPointerId(i) == finger) lift(x, y);
                break;
            default:
                pad.clear();
                finger = -1;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP) pad.clear();
        TouchPad.second(pad.state());
        invalidate();
        return true;
    }

    private void tick0() { removeCallbacks(tick); second = 0; tick(); invalidate(); }

    private void choose(Page to) {
        if (to == page) return;
        page = to;
        scroll = 0;
        peek = -1;
        tick0();
    }

    private void lift(float x, float y) {
        finger = -1;
        if (scrolling && page == Page.TROPHIES) {
            speed.computeCurrentVelocity(1000);
            scroller.fling(0, Math.round(scroll), 0, Math.round(-speed.getYVelocity() / scale()), 0, 0, 0, Math.round(limit(1e9f)));
        } else if (!scrolling && page == Page.TROPHIES && y > 150) {
            int row = (int) ((y - 160 + scroll) / ROW);
            peek = peek == row ? -1 : row;
        } else if (!scrolling && page == Page.DEVICE && y > 790) {
            dark = true;
        }
        if (speed != null) speed.recycle();
        speed = null;
    }

    private static final int ROW = 124;
    private float limit(float v) { return Math.max(0, Math.min(v, Math.max(0, trophies.all.size() * ROW - (TABS - 170)))); }

    // ---- drawing

    @Override protected void onDraw(Canvas c) {
        if (dark) { c.drawColor(0xFF000000); return; }
        board.setBounds(0, 0, getWidth(), getHeight());
        board.draw(c);
        if (scroller.computeScrollOffset()) { scroll = limit(scroller.getCurrY()); postInvalidateOnAnimation(); }
        c.save();
        c.translate(left(), top());
        c.scale(scale(), scale());
        switch (page) {
            case PLAY: play(c); break;
            case TROPHIES: trophies(c); break;
            default: device(c);
        }
        header(c);
        for (Page t : Page.values()) {
            float l = t.ordinal() * W / 3f;
            boolean on = t == page;
            paper(c, on ? tabs.get(t) : cream, l + 8, TABS + (on ? -6 : 8), l + W / 3f - 8, H - 4);
            text(c, t.name, l + W / 6f, TABS + (on ? 68 : 76), 40, on ? 0xFFFFFFFF : INK, Paint.Align.CENTER, BOLD);
        }
        c.restore();
    }

    private void header(Canvas c) {
        paper(c, cream, 10, 6, 820, 142);
        String title = page == Page.TROPHIES ? trophies.count() + " of " + trophies.all.size() + " trophies"
                : page == Page.DEVICE ? "Device" : !game.running ? "Starting" : game.pod ? "Your Pod" : game.level ? game.slotType == 0 && game.slot == GameState.INTRODUCTION ? "Introduction" : "In a level" : "On the way";
        fit(c, title, 52, 92, 52, 720, INK, BOLD);
        paper(c, green, 830, 6, 1230, 142);
        text(c, clock, 1030, 72, 40, 0xFFFFFFFF, Paint.Align.CENTER, BOLD);
        text(c, battery, 1030, 112, 30, PALE, Paint.Align.CENTER, PLAIN);
    }

    private void play(Canvas c) {
        boolean live = game.level && !game.pod;
        paper(c, pink, 10, 146, 560, 380);
        text(c, game.players > 1 ? "Scores" : "Score", 60, 206, 32, PALE, Paint.Align.LEFT, PLAIN);
        if (!live || game.players == 0) fit(c, "–", 60, 320, 110, 440, 0xFFFFFFFF, BOLD);
        else if (game.players == 1) fit(c, number(game.score[0]), 60, 325, 110, 440, 0xFFFFFFFF, BOLD);
        else for (int i = 0; i < game.players; i++) {
            float y = 250 + (i % 2) * 74, x = 60 + (i / 2) * 235;
            text(c, "P" + (i + 1), x, y + 30, 28, PALE, Paint.Align.LEFT, PLAIN);
            fit(c, number(game.score[i]), x + 50, y + 34, 46, 170, 0xFFFFFFFF, BOLD);
        }
        count(c, orange, 570, "Prizes here", live ? String.valueOf(game.prizes) : "–");
        count(c, blue, 900, "Lives lost", live ? String.valueOf(game.deaths) : "–");
        thread(c, live);

        arm(c, DuoPad.LEFT_X, pad.left, "Left arm");
        arm(c, DuoPad.RIGHT_X, pad.right, "Right arm");
        for (DuoPad.Key k : DuoPad.Key.values()) {
            boolean held = pad.held(k);
            float r = held ? DuoPad.KEY_R * .92f : DuoPad.KEY_R;
            if (k == DuoPad.Key.POPIT) popit(c, k.x, k.y, r, held); else face(c, k, r, held);
        }
    }

    private static String number(float v) { return String.format(Locale.getDefault(), "%,d", Math.round(v)); }

    private void count(Canvas c, Paper paper, float x, String name, String value) {
        paper(c, paper, x, 146, x + 330, 380);
        text(c, name, x + 165, 206, 32, PALE, Paint.Align.CENTER, PLAIN);
        text(c, value, x + 165, 325, 110, 0xFFFFFFFF, Paint.Align.CENTER, BOLD);
    }

    /** The level as a thread: a button for every checkpoint where it lies, and where the player is now. */
    private void thread(Canvas c, boolean live) {
        paper(c, cream, 10, 384, 1230, 560);
        float l = 90, r = 1150, y = 486;
        if (!live || game.points < 2) {
            text(c, live ? "No checkpoints to show here" : "Checkpoints show here during a level", W / 2f, 484, 34, INK, Paint.Align.CENTER, PLAIN);
            return;
        }
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        int reached = 0, newest = -1;
        for (int i = 0; i < game.points; i++) {
            min = Math.min(min, game.pointX[i]);
            max = Math.max(max, game.pointX[i]);
            if (game.pointOrder[i] < 0) continue;
            reached++;
            if (newest < 0 || game.pointOrder[i] > game.pointOrder[newest]) newest = i;
        }
        float span = Math.max(1, max - min);
        line(0x803A2A20, 6);
        p.setPathEffect(new DashPathEffect(new float[] { 22, 12 }, 0));
        c.drawLine(l, y, r, y, p);
        p.setPathEffect(null);
        for (int i = 0; i < game.points; i++) {
            float x = l + (r - l) * (game.pointX[i] - min) / span;
            button(c, x, y, i == newest ? 25 : 19, i == newest ? Paper.PINK : game.pointOrder[i] >= 0 ? Paper.GREEN : 0xFFB9A98C);
        }
        text(c, "Checkpoints " + reached + " of " + game.points, 60, 436, 28, INK, Paint.Align.LEFT, PLAIN);
        if (!Float.isNaN(game.x)) {
            float to = l + (r - l) * Math.max(-.03f, Math.min(1.03f, (game.x - min) / span));
            marker = Float.isNaN(marker) || Math.abs(to - marker) > 200 ? to : marker + (to - marker) * .35f;
            if (Math.abs(to - marker) > 1) postInvalidateOnAnimation();
            head(c, marker, y - 42, 30, null, 0xFF9B6A3C);
        }
    }

    private void button(Canvas c, float x, float y, float r, int color) {
        fill(0x50000000);
        c.drawCircle(x, y + 4, r, p);
        fill(color);
        c.drawCircle(x, y, r, p);
        line(0x60FFFFFF, 3);
        c.drawCircle(x, y, r * .72f, p);
        fill(0xB03A2A20);
        for (int i = 0; i < 4; i++) c.drawCircle(x + (i % 2 == 0 ? -1 : 1) * r * .24f, y + (i < 2 ? -1 : 1) * r * .24f, r * .11f, p);
    }

    private void arm(Canvas c, float x, DuoPad.Arm a, String name) {
        float y = DuoPad.ARM_Y, r = DuoPad.ARM_R;
        fill(0x60000000);
        c.drawCircle(x, y + 6, r, p);
        fill(Paper.PURPLE);
        c.drawCircle(x, y, r, p);
        line(0xD0FFFFFF, 4);
        p.setPathEffect(new DashPathEffect(new float[] { 18, 14 }, 0));
        c.drawCircle(x, y, r - 16, p);
        p.setPathEffect(null);
        float hx = x + (a == null ? 0 : a.x * 95), hy = y + (a == null ? 0 : a.y * 95);
        if (a != null) { line(0xFF7A4F2A, 40); p.setStrokeCap(Paint.Cap.ROUND); c.drawLine(x, y, hx, hy, p); p.setStrokeCap(Paint.Cap.BUTT); }
        fill(0xFF9B6A3C);           // a mitten
        c.drawCircle(hx, hy, 46, p);
        c.drawCircle(hx + (x < W / 2f ? 38 : -38), hy + 12, 20, p);
        line(0x90F3E8D2, 3);
        p.setPathEffect(new DashPathEffect(new float[] { 9, 8 }, 0));
        c.drawCircle(hx, hy, 36, p);
        p.setPathEffect(null);
        text(c, name, x, 612, 30, PALE, Paint.Align.CENTER, PLAIN);
    }

    private void popit(Canvas c, float x, float y, float r, boolean held) {
        fill(0x60000000);
        c.drawCircle(x, y + 6, r, p);
        fill(held ? 0xFFE84B88 : Paper.PINK);
        c.drawCircle(x, y, r, p);
        line(0xD0FFFFFF, 4);
        p.setPathEffect(new DashPathEffect(new float[] { 14, 11 }, 0));
        c.drawCircle(x, y, r - 13, p);
        p.setPathEffect(null);
        text(c, "Popit", x, y + 12, 36, 0xFFFFFFFF, Paint.Align.CENTER, BOLD);
    }

    private void face(Canvas c, DuoPad.Key k, float r, boolean held) {
        int felt = k == DuoPad.Key.HAPPY ? Paper.ORANGE : k == DuoPad.Key.ANGRY ? 0xFFB23A2E : k == DuoPad.Key.SCARED ? Paper.GREEN : Paper.BLUE;
        fill(0x60000000);
        c.drawCircle(k.x, k.y + 6, r, p);
        fill(held ? 0xFFFFE27A : felt);
        c.drawCircle(k.x, k.y, r, p);
        head(c, k.x, k.y, r * .74f, k, 0xFF9B6A3C);
    }

    /** A rag doll's head of our own: knitted, button eyes, a stitched mouth for the mood. */
    private void head(Canvas c, float x, float y, float r, DuoPad.Key mood, int wool) {
        fill(wool);
        box.set(x - r, y - r * .9f, x + r, y + r * .9f);
        c.drawOval(box, p);
        line(0x30FFFFFF, r * .05f);
        for (int i = -2; i <= 2; i++) c.drawLine(x + i * r * .3f, y - r * .7f, x + i * r * .3f, y - r * .45f, p);
        fill(0xFF1E1512);
        float e = mood == DuoPad.Key.SCARED ? .23f : .18f;
        c.drawCircle(x - r * .38f, y - r * .12f, r * e, p);
        c.drawCircle(x + r * .38f, y - r * .12f, r * e, p);
        fill(0xFFFFFFFF);
        c.drawCircle(x - r * .32f, y - r * .19f, r * .05f, p);
        c.drawCircle(x + r * .44f, y - r * .19f, r * .05f, p);
        line(0xFF1E1512, r * .09f);
        p.setStrokeCap(Paint.Cap.ROUND);
        path.rewind();
        if (mood == null || mood == DuoPad.Key.HAPPY) { box.set(x - r * .45f, y - r * .1f, x + r * .45f, y + r * .58f); path.addArc(box, 20, 140); }
        else if (mood == DuoPad.Key.SAD) { box.set(x - r * .4f, y + r * .3f, x + r * .4f, y + r * .95f); path.addArc(box, 205, 130); }
        else if (mood == DuoPad.Key.ANGRY) {
            path.moveTo(x - r * .4f, y + r * .48f);
            path.lineTo(x + r * .4f, y + r * .48f);
            path.moveTo(x - r * .62f, y - r * .48f);
            path.lineTo(x - r * .16f, y - r * .3f);
            path.moveTo(x + r * .62f, y - r * .48f);
            path.lineTo(x + r * .16f, y - r * .3f);
        } else {
            path.moveTo(x - r * .42f, y + r * .46f);
            for (int i = 1; i <= 6; i++) path.lineTo(x - r * .42f + i * r * .14f, y + r * (i % 2 == 0 ? .46f : .34f));
        }
        c.drawPath(path, p);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    private void trophies(Canvas c) {
        c.save();
        c.clipRect(0, 146, W, TABS - 4);
        synchronized (trophies) {
            if (trophies.all.isEmpty()) text(c, "No trophy list in the game's files", W / 2f, 500, 38, PALE, Paint.Align.CENTER, PLAIN);
            for (int i = Math.max(0, (int) (scroll / ROW) - 1); i < trophies.all.size(); i++) {
                float y = 160 + i * ROW - scroll;
                if (y > TABS) break;
                Trophies.Trophy t = trophies.all.get(i);
                boolean got = t.earned != 0, open = got || peek == i;
                paper(c, got ? cream : purple, 20, y, W - 20, y + ROW + 4);
                int kind = t.kind == 'P' ? 0xFF9FC4D8 : t.kind == 'G' ? 0xFFE6B422 : t.kind == 'S' ? 0xFFB8BCC2 : 0xFFB4703A;
                if (open && t.picture != null) { box.set(58, y + 20, 146, y + 108); p.setAlpha(255); c.drawBitmap(t.picture, null, box, p); }
                else button(c, 102, y + 64, 38, kind);
                int ink = got ? INK : 0xFFFFFFFF;
                fit(c, open ? t.name : "Not earned yet", 176, y + 60, 36, 800, ink, BOLD);
                fit(c, open ? t.detail : "Tap to look at it", 176, y + 98, 27, 820, ink, PLAIN);
                if (got) text(c, DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(t.earned * 1000)), W - 60, y + 74, 26, INK, Paint.Align.RIGHT, PLAIN);
                else if (open) button(c, W - 90, y + 64, 26, kind);
            }
        }
        c.restore();
    }

    private void device(Canvas c) {
        long played = (SystemClock.elapsedRealtime() - began) / 60000;
        int hot = getContext().getSystemService(PowerManager.class).getCurrentThermalStatus();
        tile(c, pink, 10, 150, "Frame rate", stats[0] > 0 ? String.format(Locale.ROOT, "%.0f", stats[0]) : "–", "full speed is 30");
        tile(c, orange, 420, 150, "Graphics chip", stats[4] < 0 || stats[0] <= 0 ? "–" : Math.round(stats[4]) + "%", "busy");
        tile(c, green, 830, 150, "Slowest frame", stats[3] > 0 ? Math.round(stats[3]) + " ms" : "–", "in the last second");
        tile(c, blue, 10, 460, "Battery", battery.replace(" +", ""), battery.endsWith("+") ? "charging" : "on battery");
        tile(c, purple, 420, 460, "Battery heat", heat, hot == 0 ? "cool enough" : hot < 3 ? "getting warm" : "too warm");
        tile(c, orange, 830, 460, "This session", played < 60 ? played + " min" : played / 60 + " h " + played % 60, "since the game started");
        paper(c, cream, 10, 780, W - 10, 944);
        text(c, "Turn this screen black", W / 2f, 860, 42, INK, Paint.Align.CENTER, BOLD);
        text(c, "Tap it again to bring it back", W / 2f, 904, 28, INK, Paint.Align.CENTER, PLAIN);
    }

    private void tile(Canvas c, Paper paper, float x, float y, String name, String value, String under) {
        paper(c, paper, x, y, x + 400, y + 300);
        text(c, name, x + 200, y + 72, 34, PALE, Paint.Align.CENTER, PLAIN);
        p.setTypeface(BOLD);
        p.setTextSize(96);
        float size = Math.min(96, 96 * 330 / Math.max(1, p.measureText(value)));
        text(c, value, x + 200, y + 184, size, 0xFFFFFFFF, Paint.Align.CENTER, BOLD);
        text(c, under, x + 200, y + 244, 28, PALE, Paint.Align.CENTER, PLAIN);
    }

    private static void paper(Canvas c, Paper paper, float l, float t, float r, float b) {
        int w = Math.round(r - l), h = Math.round(b - t);
        if (paper.getBounds().width() != w || paper.getBounds().height() != h) paper.setBounds(0, 0, w, h);
        c.save();
        c.translate(l, t);
        paper.draw(c);
        c.restore();
    }

    private void fill(int color) { p.setStyle(Paint.Style.FILL); p.setColor(color); }
    private void line(int color, float width) { p.setStyle(Paint.Style.STROKE); p.setColor(color); p.setStrokeWidth(width); }

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align align, Typeface face) {
        fill(color);
        p.setTypeface(face);
        p.setTextSize(size);
        p.setTextAlign(align);
        c.drawText(s, x, y, p);
    }

    /** Smaller, then cut, so it never leaves its paper. */
    private void fit(Canvas c, String s, float x, float y, float size, float room, int color, Typeface face) {
        p.setTypeface(face);
        p.setTextSize(size);
        float wide = p.measureText(s);
        if (wide > room) size = Math.max(size * .62f, size * room / wide);
        p.setTextSize(size);
        if (p.measureText(s) > room) s = s.substring(0, p.breakText(s, true, room - p.measureText("…"), null)).trim() + "…";
        text(c, s, x, y, size, color, Paint.Align.LEFT, face);
    }
}
