package com.lbp.recomp;

import java.util.HashMap;
import java.util.Map;

/**
 * The on-screen PS3 pad: where the buttons are and what the fingers do to it. No Android classes, so
 * TouchLayoutTest runs on a PC. Layout, sizes and hit areas after RACiT's touch_controls.c
 * (MIT, Copyright (c) 2026 HighDrexler; see THIRD_PARTY_NOTICES.md), changed for LittleBigPlanet:
 * R1 (grab) sits by the right thumb, and the right half is a stick that can be held (arms, turning objects),
 * not a camera drag.
 */
final class TouchLayout {
    /** x is a fraction of the width, y and r of the height; mask is the CELL_PAD_CTRL_* bit (cellPad.h). */
    enum Button {
        CROSS(0.885f, 0.83f, 0.065f, 0x4000), CIRCLE(0.950f, 0.69f, 0.065f, 0x2000),
        SQUARE(0.820f, 0.69f, 0.065f, 0x8000), TRIANGLE(0.885f, 0.55f, 0.065f, 0x1000),
        R1(0.755f, 0.86f, 0.065f, 0x0800),
        UP(0.330f, 0.73f, 0.050f, 0x0010), DOWN(0.330f, 0.91f, 0.050f, 0x0040),
        LEFT(0.285f, 0.82f, 0.050f, 0x0080), RIGHT(0.375f, 0.82f, 0.050f, 0x0020),
        L1(0.060f, 0.10f, 0.055f, 0x0400), L2(0.060f, 0.26f, 0.055f, 0x0100), L3(0.060f, 0.42f, 0.045f, 0x0002),
        R2(0.940f, 0.10f, 0.055f, 0x0200), R3(0.940f, 0.26f, 0.045f, 0x0004),
        SELECT(0.400f, 0.06f, 0.035f, 0x0001), START(0.600f, 0.06f, 0.035f, 0x0008);

        final float x, y, r;
        final int mask;

        Button(float x, float y, float r, int mask) { this.x = x; this.y = y; this.r = r; this.mask = mask; }

        /** Shoulder, stick-click and menu buttons are drawn, and hit, wider than high. */
        float halfWidth() { return ordinal() >= L1.ordinal() ? r * 1.4f : r; }

        /** A quarter larger than drawn: a thumb does not see what it covers. */
        boolean hit(float px, float py, float aspect) {
            float dx = (px - x) * aspect / (halfWidth() * 1.25f), dy = (py - y) / (r * 1.25f);
            return dx * dx + dy * dy <= 1;
        }
    }

    static final float STICK_X = 0.130f, STICK_Y = 0.72f, STICK_R = 0.14f;
    /** Thumb travel for full deflection, in heights. */
    static final float STICK_RANGE = 0.12f;

    /** A stick under a thumb: it is centred where the thumb landed. */
    static final class Finger {
        float x0, y0, x, y;
    }

    private final Map<Integer, Finger> fingers = new HashMap<>();
    Finger left, right;     // null while no thumb holds that stick
    float aspect = 16f / 9f;

    /** Coordinates are fractions of the view. What a finger does is decided where it lands. */
    void down(int id, float x, float y) {
        up(id);
        Finger f = new Finger();
        f.x0 = f.x = x;
        f.y0 = f.y = y;
        fingers.put(id, f);
        // Between the buttons too: a thumb that just missed one still slides onto it.
        boolean onPad = x > 0.69f && y > 0.46f || x > 0.235f && x < 0.50f && y > 0.66f;
        if (onPad || buttonsAt(x, y) != 0) return;
        if (left == null && x < 0.40f && y > 0.33f) left = f;
        else if (right == null && x >= 0.50f) right = f;
    }

    void move(int id, float x, float y) {
        Finger f = fingers.get(id);
        if (f != null) { f.x = x; f.y = y; }
    }

    void up(int id) {
        Finger f = fingers.remove(id);
        if (f == null) return;
        if (f == left) left = null;
        if (f == right) right = null;
    }

    void clear() { fingers.clear(); left = right = null; }

    /** A finger that does not hold a stick presses whatever it is on now, so a thumb can roll over the buttons. */
    int buttons() {
        int b = 0;
        for (Finger f : fingers.values()) if (f != left && f != right) b |= buttonsAt(f.x, f.y);
        return b;
    }

    /** For cellPad_set_touch: buttons, then lx, ly, rx, ry from bit 16 up (128 = centre). */
    long state() {
        return buttons()
            | axis(left, false) << 16 | axis(left, true) << 24 | axis(right, false) << 32 | axis(right, true) << 40;
    }

    private int buttonsAt(float x, float y) {
        int b = 0;
        for (Button k : Button.values()) if (k.hit(x, y, aspect)) b |= k.mask;
        return b;
    }

    private long axis(Finger f, boolean vertical) {
        if (f == null) return 128;
        float d = (vertical ? f.y - f.y0 : (f.x - f.x0) * aspect) / STICK_RANGE;
        return Math.round(128 + 127 * Math.max(-1f, Math.min(1f, d)));
    }
}
