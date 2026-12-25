package com.lbp.recomp;

import com.lbp.recomp.TouchLayout.Button;

/** The on-screen pad's rules, on a PC: scripts/test_touch.sh */
final class TouchLayoutTest {
    static int checks;

    static void eq(String what, long want, long got) {
        checks++;
        if (want != got) throw new AssertionError(what + ": want 0x" + Long.toHexString(want) + ", got 0x" + Long.toHexString(got));
    }

    static long sticks(int lx, int ly, int rx, int ry) { return (long) lx << 16 | (long) ly << 24 | (long) rx << 32 | (long) ry << 40; }

    static final long REST = sticks(128, 128, 128, 128);

    public static void main(String[] args) {
        for (float aspect : new float[] { 4f / 3, 16f / 9, 20f / 9 })
        for (float size : new float[] { 0.7f, 1, 1.3f })
        for (float inset : new float[] { 0, 0.12f }) {
            int all = 0;
            String at = " at " + aspect + ", size " + size + ", inset " + inset;
            for (Button b : Button.values()) {
                TouchLayout p = new TouchLayout();
                p.aspect = aspect;
                p.size = size;
                p.inset = inset;
                p.down(0, p.x(b), p.y(b));
                eq(b + " alone" + at, REST | b.mask, p.state());
                p.up(0);
                eq(b + " released", REST, p.state());
                eq(b + " bit is its own", 0, all & b.mask);
                all |= b.mask;
                eq(b + " on the screen" + at, 1, p.x(b) * aspect - p.halfWidth(b) >= -1e-5 && (1 - p.x(b)) * aspect - p.halfWidth(b) >= -1e-5
                    && p.y(b) - p.r(b) >= 0 && p.y(b) + p.r(b) <= 1 ? 1 : 0);
            }
            TouchLayout s = new TouchLayout();
            s.aspect = aspect;
            s.size = size;
            s.inset = inset;
            s.down(0, s.stickX(), s.stickY());
            s.move(0, 1, s.stickY());
            eq("the drawn stick steers" + at, sticks(255, 128, 128, 128), s.state());
            s.clear();
            s.down(0, s.stickX() + 0.97f * s.stickR() / aspect, s.stickY());
            s.move(0, 1, s.stickY());
            eq("also from its edge" + at, sticks(255, 128, 128, 128), s.state());
            s.clear();
            s.down(1, 0.51f, 0.40f);
            s.move(1, 0.51f, 1);
            eq("the right half is never the left stick" + at, sticks(128, 128, 128, 255), s.state());
            s.clear();
            s.down(0, s.stickX(), s.stickY());
            s.move(0, 1, s.stickY());
            s.down(1, 0.65f, 0.40f);
            s.move(1, 0.65f, 1);
            eq("room for the right stick" + at, sticks(255, 128, 128, 255), s.state());
            eq("every pad button", 0xFFFF, all);
        }

        TouchLayout p = new TouchLayout();
        p.down(3, 0.13f, 0.72f);
        eq("stick at rest under the thumb", REST, p.state());
        p.move(3, 0.13f + 0.12f / p.aspect, 0.72f);
        eq("full right", sticks(255, 128, 128, 128), p.state());
        p.move(3, 0.13f, 0.72f - 0.03f);
        eq("a quarter up", sticks(128, 96, 128, 128), p.state());
        p.move(3, 0.0f, 1.0f);
        eq("never past the end", sticks(1, 255, 128, 128), p.state());
        p.move(3, Button.LEFT.x, Button.LEFT.y);
        eq("the stick thumb crosses the d-pad and presses nothing", 0, p.state() & 0xFFFF);
        eq("and still steers", 255, p.state() >> 16 & 0xFF);

        p.down(5, Button.CROSS.x, Button.CROSS.y);
        p.down(6, Button.R1.x, Button.R1.y);
        eq("move, jump and grab at once", 0x4800, p.state() & 0xFFFF);
        p.move(5, Button.SQUARE.x, Button.SQUARE.y);
        eq("a thumb rolls from cross to square", 0x8800, p.state() & 0xFFFF);
        p.move(5, 0.65f, 0.40f);
        eq("off the buttons: only grab is left, no stick", sticks(0, 0, 128, 128) | 0x0800, p.state() & 0xFFFF0000FFFFL);
        p.clear();
        eq("cancelled", REST, p.state());

        p.down(1, 0.8525f, 0.76f);
        eq("between cross and square", REST, p.state());
        p.move(1, Button.CROSS.x, Button.CROSS.y);
        eq("and onto cross", REST | 0x4000, p.state());
        p.clear();
        p.down(1, Button.UP.x, 0.82f);
        eq("the middle of the d-pad", REST, p.state());
        p.move(1, Button.LEFT.x, Button.LEFT.y);
        eq("and onto left", REST | 0x0080, p.state());
        p.clear();

        p.down(1, 0.65f, 0.40f);
        p.move(1, 0.65f, 0.55f);
        eq("right stick is held while the thumb is still", sticks(128, 128, 128, 255), p.state());
        eq("still held", sticks(128, 128, 128, 255), p.state());
        p.down(2, 0.60f, 0.50f);
        p.up(2);
        eq("a second finger there changes nothing", sticks(128, 128, 128, 255), p.state());
        p.up(9);
        p.move(9, 0.5f, 0.5f);
        eq("unknown fingers are ignored", sticks(128, 128, 128, 255), p.state());
        p.clear();
        p.size = 1.3f;
        p.down(1, (Button.CROSS.x + Button.CIRCLE.x) / 2 - 0.002f, (Button.CROSS.y + Button.CIRCLE.y) / 2);
        eq("where large buttons meet, only the nearer one", 0x4000, p.state() & 0xFFFF);
        System.out.println("PASS TouchLayoutTest, " + checks + " checks");
    }
}
