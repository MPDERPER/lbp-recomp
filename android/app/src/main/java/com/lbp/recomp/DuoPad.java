package com.lbp.recomp;

import java.util.HashMap;
import java.util.Map;

/** What fingers on the lower screen do to the pad. No Android classes, so DuoPadTest runs on a PC. Design pixels: 1240 x 1080. */
final class DuoPad {
    /** mask: the CELL_PAD_CTRL_* bit. Moods: the d-pad, each press makes the mood stronger, up to three. */
    enum Key {
        HAPPY(450, 690, 0x0010), ANGRY(620, 690, 0x0020), SCARED(450, 860, 0x0080), SAD(620, 860, 0x0040),
        POPIT(790, 775, 0x8000);

        final float x, y;
        final int mask;
        Key(float x, float y, int mask) { this.x = x; this.y = y; this.mask = mask; }
    }

    static final float KEY_R = 78, ARM_R = 165, LEFT_X = 200, RIGHT_X = 1040, ARM_Y = 765, REACH = 120;
    private static final int L2 = 0x0100, R2 = 0x0200;
    static final long REST = 0x808080800000L;

    static final class Arm { float x, y; }

    private final Map<Integer, Key> keys = new HashMap<>();
    private final Map<Integer, Arm> arms = new HashMap<>();
    Arm left, right;

    boolean down(int id, float x, float y) {
        up(id);
        for (Key k : Key.values()) if (Math.hypot(x - k.x, y - k.y) < KEY_R * 1.08) { keys.put(id, k); return true; }
        boolean l = Math.hypot(x - LEFT_X, y - ARM_Y) < ARM_R * 1.1, r = Math.hypot(x - RIGHT_X, y - ARM_Y) < ARM_R * 1.1;
        if (!(l && left == null) && !(r && right == null)) return false;
        Arm a = new Arm();
        arms.put(id, a);
        if (l) left = a; else right = a;
        move(id, x, y);
        return true;
    }

    void move(int id, float x, float y) {
        Arm a = arms.get(id);
        if (a == null) return;
        float dx = (x - (a == left ? LEFT_X : RIGHT_X)) / REACH, dy = (y - ARM_Y) / REACH, far = Math.max(1, (float) Math.hypot(dx, dy));
        a.x = dx / far;
        a.y = dy / far;
    }

    void up(int id) {
        keys.remove(id);
        Arm a = arms.remove(id);
        if (a == null) return;
        if (a == left) left = null;
        if (a == right) right = null;
    }

    void clear() { keys.clear(); arms.clear(); left = right = null; }

    boolean held(Key k) { return keys.containsValue(k); }

    /** As TouchLayout.state(): buttons, then lx, ly, rx, ry from bit 16 up, 128 in the middle. */
    long state() {
        long b = 0;
        for (Key k : keys.values()) b |= k.mask;
        if (left != null) b |= L2;
        if (right != null) b |= R2;
        return b | axis(left == null ? 0 : left.x) << 16 | axis(left == null ? 0 : left.y) << 24
                | axis(right == null ? 0 : right.x) << 32 | axis(right == null ? 0 : right.y) << 40;
    }

    private static long axis(float v) { return Math.round(128 + 127 * v); }

    /** Both screens together: every button, and a stick from whichever screen moves it (the first one wins). */
    static long join(long a, long b) {
        long s = (a | b) & 0xFFFF;
        for (int at = 16; at < 48; at += 16) {
            long stick = a >> at & 0xFFFF;
            s |= (stick != 0x8080 ? stick : b >> at & 0xFFFF) << at;
        }
        return s;
    }
}
