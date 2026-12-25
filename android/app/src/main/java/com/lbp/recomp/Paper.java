package com.lbp.recomp;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.TextView;

import java.util.Random;

/** The launcher's own art, drawn by code: a torn, stitched piece of coloured paper, or (color 0) the cardboard behind it all. It glows when a button has the focus. */
final class Paper extends Drawable {
    static final int PINK = 0xFFD62668, BLUE = 0xFF188091, ORANGE = 0xFFB06118, GREEN = 0xFF5B8027, PURPLE = 0xFF785296, CREAM = 0xFFF3E8D2;
    static final int INK = 0xFF3A2A20, PALE = 0xFFFFF6E4;
    private static final int CARDBOARD = 0xFF6B4C31;
    private static final Typeface ROUND = Typeface.create("sans-serif-black", Typeface.NORMAL);

    private final int color;
    private final float unit;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), grain = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path edge = new Path(), stitches = new Path();
    private boolean lit;

    Paper(Activity a, int color) {
        this.color = color;
        unit = unit(a);
        Random random = new Random(1);      // the same paper every time
        int size = 128;
        int[] dots = new int[size * size];
        for (int i = 0; i < dots.length; i++) dots[i] = (random.nextInt(34) << 24) | (random.nextBoolean() ? 0xFFFFFF : 0);
        grain.setShader(new BitmapShader(Bitmap.createBitmap(dots, size, size, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        line.setStyle(Paint.Style.STROKE);
    }

    /** One pixel of the design, which was drawn 1080 high. */
    static float unit(Activity a) {
        android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
        return Math.min(m.widthPixels, m.heightPixels) / 1080f;
    }

    /** Text in the design's size, following the player's own font size as far as the screen has room. */
    static <T extends TextView> T text(Activity a, T view, CharSequence words, float size, int color) {
        float larger = Math.max(1, Math.min(size > 32 ? 1.3f : 2, a.getResources().getConfiguration().fontScale));
        view.setText(words);
        view.setTypeface(ROUND);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(size * unit(a), smallest(view)) * larger);
        view.setTextColor(color);
        return view;
    }

    /** Text smaller than this cannot be read on a phone. */
    private static float smallest(TextView view) { return 12 * view.getResources().getDisplayMetrics().density; }

    static Button button(Activity a, String label, int color, float size) {
        Button b = text(a, new Button(a), label, size, Color.WHITE);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setStateListAnimator(null);
        b.setDefaultFocusHighlightEnabled(false);       // it makes the paper pale; the glow is enough
        b.setBackground(new Paper(a, color));
        int side = Math.round(56 * unit(a)), top = Math.round(34 * unit(a));
        b.setPadding(side, top, side, top);
        b.setMinWidth(0);
        return b;
    }

    /** A button's name with a smaller line under it. */
    static CharSequence lines(Button b, String label, String under) {
        SpannableString s = new SpannableString(label + "\n" + under);
        s.setSpan(new RelativeSizeSpan(Math.max(.62f, smallest(b) / b.getTextSize())), label.length(), s.length(), 0);
        return s;
    }

    @Override protected void onBoundsChange(Rect b) {
        edge.reset();
        stitches.reset();
        if (color == 0) return;
        float in = 12 * unit, l = b.left + in, t = b.top + in, r = b.right - in, d = b.bottom - in;
        Random random = new Random(color * 31L + b.width());
        int parts = 9;
        edge.moveTo(l, t);
        for (int i = 1; i <= parts; i++) point(random, l + (r - l) * i / parts, t);
        point(random, r, (t + d) / 2);
        for (int i = parts; i >= 0; i--) point(random, l + (r - l) * i / parts, d);
        point(random, l, (t + d) / 2);
        edge.close();
        float sew = 14 * unit;
        stitches.moveTo(l + 2 * sew, t + sew);
        stitches.lineTo(r - 2 * sew, t + sew);
        stitches.moveTo(l + 2 * sew, d - sew);
        stitches.lineTo(r - 2 * sew, d - sew);
    }

    private void point(Random random, float x, float y) {
        edge.lineTo(x + (random.nextFloat() - .5f) * 10 * unit, y + (random.nextFloat() - .5f) * 10 * unit);
    }

    @Override public void draw(Canvas c) {
        if (color == 0) {
            c.drawColor(CARDBOARD);
            line.setColor(0x14000000);
            line.setStrokeWidth(6 * unit);
            for (float x = 0; x < getBounds().right; x += 14 * unit) c.drawLine(x, 0, x, getBounds().bottom, line);
            c.drawRect(getBounds(), grain);
            return;
        }
        fill.setColor(color);
        fill.setShadowLayer((lit ? 14 : 8) * unit, 0, lit ? 0 : 6 * unit, lit ? 0xFFFFF0A0 : 0xB0000000);
        c.drawPath(edge, fill);
        c.drawPath(edge, grain);
        line.setPathEffect(null);
        line.setColor(lit ? 0xFFFFE27A : PALE);
        line.setStrokeWidth((lit ? 8 : 4) * unit);
        c.drawPath(edge, line);
        line.setPathEffect(new DashPathEffect(new float[] { 14 * unit, 12 * unit }, 0));
        line.setColor(color == CREAM ? 0x803A2A20 : 0xD0FFFFFF);
        line.setStrokeWidth(3 * unit);
        c.drawPath(stitches, line);
    }

    @Override public boolean isStateful() { return true; }

    @Override protected boolean onStateChange(int[] state) {
        boolean now = false;
        for (int s : state) now |= s == android.R.attr.state_focused || s == android.R.attr.state_pressed;
        if (now == lit) return false;
        lit = now;
        invalidateSelf();
        return true;
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
