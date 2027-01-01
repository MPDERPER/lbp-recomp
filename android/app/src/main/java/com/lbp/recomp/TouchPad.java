package com.lbp.recomp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.system.Os;
import android.view.MotionEvent;
import android.view.View;

import com.lbp.recomp.TouchLayout.Button;

/** Draws the on-screen pad over the game and hands its state to cellPad. Hidden while a controller is connected. As a preview it only draws. */
final class TouchPad extends View {
    /** -1 before the game opened its pad library, then whether a controller is on port 0. */
    private static native int nativeGamepad();
    private static native void nativeSetTouch(long state);

    private static final int FILL = 0x38000000, HELD = 0x59FFFFFF, EDGE = 0x80FFFFFF, GLYPH = 0xCCFFFFFF;
    private static final int CHECK_MS = 500;

    private final TouchLayout pad = new TouchLayout();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Runnable check = this::check;
    private final boolean preview;
    private int mode;
    private float opacity;

    TouchPad(Context context, boolean preview) {
        super(context);
        this.preview = preview;
        if (!preview) setVisibility(GONE);
        apply(new Settings(context.getExternalFilesDir(null)));
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void apply(Settings s) {
        mode = s.get(Settings.Key.LBP_TOUCH);
        opacity = s.get(Settings.Key.LBP_TOUCH_OPACITY) / 100f;
        pad.size = s.get(Settings.Key.LBP_TOUCH_SIZE) / 100f;
        pad.inset = s.get(Settings.Key.LBP_TOUCH_INSET) / 100f;
        if (preview) setAlpha(mode == 0 ? 0.3f : 1);
        invalidate();
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (!preview) check(); }

    /** The player may come back from the launcher's settings. */
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && !preview) apply(new Settings(getContext().getExternalFilesDir(null)));
    }

    @Override protected void onDetachedFromWindow() { removeCallbacks(check); super.onDetachedFromWindow(); }

    private void check() {
        int gamepad = nativeGamepad();
        String test = Os.getenv("LBP_TOUCH");       // from env.txt, for the test scripts
        int mode = test == null ? this.mode : "2".equals(test) ? 2 : "0".equals(test) ? 0 : 1;
        boolean show = gamepad >= 0 && (mode == 2 || mode == 1 && gamepad == 0);
        if (show != (getVisibility() == VISIBLE)) {
            setVisibility(show ? VISIBLE : GONE);
            pad.clear();
            send();
        }
        postDelayed(check, CHECK_MS);
    }

    private static long first = DuoPad.REST, second = DuoPad.REST;

    private void send() { first = pad.state(); nativeSetTouch(DuoPad.join(first, second)); invalidate(); }

    /** What fingers hold on the second screen (DuoView). */
    static void second(long state) { second = state; nativeSetTouch(DuoPad.join(first, second)); }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        if (h > 0) pad.aspect = (float) w / h;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (preview) return false;
        int i = e.getActionIndex();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pad.clear();    // a new gesture: nothing from an earlier one can still be down
                // fall through
            case MotionEvent.ACTION_POINTER_DOWN:
                pad.down(e.getPointerId(i), e.getX(i) / getWidth(), e.getY(i) / getHeight());
                break;
            case MotionEvent.ACTION_MOVE:
                long before = pad.state();
                for (int p = 0; p < e.getPointerCount(); p++)
                    pad.move(e.getPointerId(p), e.getX(p) / getWidth(), e.getY(p) / getHeight());
                if (pad.state() == before) return true;     // a resting thumb trembles: nothing to send or draw
                break;
            case MotionEvent.ACTION_POINTER_UP:
                pad.up(e.getPointerId(i));
                break;
            default:            // the last finger left, or the system took the gesture
                pad.clear();
        }
        send();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        int held = pad.buttons();
        for (Button b : Button.values()) {
            float x = pad.x(b) * w, y = pad.y(b) * h, r = pad.r(b) * h, half = pad.halfWidth(b) * h, g = r * 0.45f;
            style(Paint.Style.FILL, (held & b.mask) != 0 ? HELD : FILL, 0);
            c.drawRoundRect(x - half, y - r, x + half, y + r, r, r, paint);
            style(Paint.Style.STROKE, EDGE, r * 0.08f);
            c.drawRoundRect(x - half, y - r, x + half, y + r, r, r, paint);
            switch (b) {
                case CROSS:
                    style(Paint.Style.STROKE, 0xE67DA8FF, r * 0.14f);
                    c.drawLine(x - g, y - g, x + g, y + g, paint);
                    c.drawLine(x - g, y + g, x + g, y - g, paint);
                    break;
                case CIRCLE:
                    style(Paint.Style.STROKE, 0xE6FF6B6B, r * 0.14f);
                    c.drawCircle(x, y, g, paint);
                    break;
                case SQUARE:
                    style(Paint.Style.STROKE, 0xE6F29CE0, r * 0.14f);
                    c.drawRect(x - g, y - g, x + g, y + g, paint);
                    break;
                case TRIANGLE:
                    style(Paint.Style.STROKE, 0xE670E0B5, r * 0.14f);
                    triangle(c, x, y, g, 0);
                    break;
                case UP:    style(Paint.Style.FILL, GLYPH, 0); triangle(c, x, y, g, 0); break;
                case RIGHT: style(Paint.Style.FILL, GLYPH, 0); triangle(c, x, y, g, 90); break;
                case DOWN:  style(Paint.Style.FILL, GLYPH, 0); triangle(c, x, y, g, 180); break;
                case LEFT:  style(Paint.Style.FILL, GLYPH, 0); triangle(c, x, y, g, 270); break;
                default:
                    style(Paint.Style.FILL, GLYPH, 0);
                    paint.setTextSize(r * (b == Button.SELECT || b == Button.START ? 0.6f : 0.95f));
                    c.drawText(b.name(), x, y - (paint.ascent() + paint.descent()) / 2, paint);
            }
        }
        stick(c, pad.left, w, h, true);
        stick(c, pad.right, w, h, false);
    }

    private void stick(Canvas c, TouchLayout.Finger f, float w, float h, boolean always) {
        if (f == null && !always) return;
        float r = pad.stickR() * h;
        float x = (f == null ? pad.stickX() : f.x0) * w, y = (f == null ? pad.stickY() : f.y0) * h;
        style(Paint.Style.FILL, FILL, 0);
        c.drawCircle(x, y, r, paint);
        style(Paint.Style.STROKE, EDGE, r * 0.08f);
        c.drawCircle(x, y, r, paint);
        if (f != null) {
            float dx = f.x * w - x, dy = f.y * h - y, k = Math.min(1, r * 0.85f / Math.max(1, (float) Math.hypot(dx, dy)));
            x += dx * k;
            y += dy * k;
        }
        style(Paint.Style.FILL, f == null ? EDGE : HELD, 0);
        c.drawCircle(x, y, r * 0.45f, paint);
    }

    private void triangle(Canvas c, float x, float y, float g, float turn) {
        path.rewind();
        path.moveTo(x, y - g);
        path.lineTo(x + g, y + g * 0.7f);
        path.lineTo(x - g, y + g * 0.7f);
        path.close();
        c.save();
        c.rotate(turn, x, y);
        c.drawPath(path, paint);
        c.restore();
    }

    private void style(Paint.Style style, int color, float width) {
        paint.setStyle(style);
        paint.setColor(color);
        paint.setAlpha(Math.round(paint.getAlpha() * opacity));
        paint.setStrokeWidth(width);
    }
}
