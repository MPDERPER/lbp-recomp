package com.lbp.recomp;

/** The second screen's controls, on a PC: scripts/test_touch.sh */
final class DuoPadTest {
    static void yes(boolean ok, Object what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        DuoPad p = new DuoPad();
        yes(p.state() == DuoPad.REST, Long.toHexString(p.state()));
        for (DuoPad.Key k : DuoPad.Key.values()) {
            yes(p.down(1, k.x, k.y) && p.held(k) && p.state() == (DuoPad.REST | k.mask), k);
            p.up(1);
            yes(p.state() == DuoPad.REST, k);
        }
        // both arms at once, each with its trigger and its own stick, never past the rim
        yes(p.down(1, DuoPad.LEFT_X, DuoPad.ARM_Y) && p.down(2, DuoPad.RIGHT_X, DuoPad.ARM_Y), "");
        yes(p.state() == (DuoPad.REST | 0x300), "");
        p.move(1, DuoPad.LEFT_X - 900, DuoPad.ARM_Y);
        p.move(2, DuoPad.RIGHT_X, DuoPad.ARM_Y + 900);
        yes(p.state() == (0xFF8080010000L | 0x300), Long.toHexString(p.state()));
        // a second finger on a held arm does nothing; lifting one leaves the other
        yes(!p.down(3, DuoPad.LEFT_X, DuoPad.ARM_Y), "");
        p.up(1);
        yes(p.left == null && p.right != null && (p.state() & 0xFFFF) == 0x200, "");
        p.clear();
        yes(p.state() == DuoPad.REST && !p.down(1, 620, 300), "");
        // no control overlaps another
        for (DuoPad.Key k : DuoPad.Key.values()) {
            yes(Math.hypot(k.x - DuoPad.LEFT_X, k.y - DuoPad.ARM_Y) > DuoPad.KEY_R + DuoPad.ARM_R, k);
            yes(Math.hypot(k.x - DuoPad.RIGHT_X, k.y - DuoPad.ARM_Y) > DuoPad.KEY_R + DuoPad.ARM_R, k);
            for (DuoPad.Key o : DuoPad.Key.values()) yes(o == k || Math.hypot(k.x - o.x, k.y - o.y) > 2 * DuoPad.KEY_R, k + " " + o);
        }
        // the two screens together
        yes(DuoPad.join(DuoPad.REST, DuoPad.REST) == DuoPad.REST, "");
        yes(DuoPad.join(DuoPad.REST | 0x4000, 0x808010200000L | 0x100) == (0x808010200000L | 0x4100), "");
        yes(DuoPad.join(0x808030400000L, 0x112210200000L) == 0x112230400000L, "");
        System.out.println("DuoPadTest: ok");
    }
}
