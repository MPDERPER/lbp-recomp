package com.lbp.recomp;

import java.nio.ByteBuffer;
import java.util.Random;

/** Reads a made-up game out of a made-up guest memory, on a PC: scripts/test_touch.sh */
final class GameStateTest {
    static final int FROM = 0x800000, SIZE = 0x200000;
    static final ByteBuffer ram = ByteBuffer.allocate(SIZE);
    static int checks;

    static boolean read(int at, byte[] out, int count) {
        int o = at - FROM;
        if (o < 0 || count <= 0 || o > SIZE - count) return false;
        System.arraycopy(ram.array(), o, out, 0, count);
        return true;
    }

    static void yes(String what, boolean ok) { checks++; if (!ok) throw new AssertionError(what); }
    static void word(int at, int v) { ram.putInt(at - FROM, v); }
    static void real(int at, float v) { ram.putFloat(at - FROM, v); }

    static final int GAME = 0x900000, THING = 0x901000, WORLD = 0x902000, PLAYERS = 0x904000, PRIZES = 0x906000, MARKS = 0x908000, HEADS = 0x909000;
    static int next = 0x920000;

    /** A thing at x. */
    static int thing(float x) {
        int t = next, pos = t + 0x100, matrix = t + 0x400;
        next += 0x800;
        word(t + 0x1c, pos);
        word(pos + 0x190, matrix);
        real(matrix + 0x70, x);
        return t;
    }

    public static void main(String[] args) {
        GameState g = new GameState(GameStateTest::read);
        g.update();
        yes("nothing runs yet", !g.running && !g.level);

        word(GameState.GAME, GAME);
        word(GAME + 0x120, 0);
        word(GAME + 0x124, GameState.INTRODUCTION);
        g.update();
        yes("between levels", g.running && !g.level && g.players == 0 && g.slot == GameState.INTRODUCTION);

        word(GAME + 0x138, PLAYERS);
        word(GAME + 0x13c, 3);
        int[] spawned = { 1, 0, 2 };
        float[] score = { 1250, 99, 300 };
        for (int i = 0; i < 3; i++) {
            word(PLAYERS + i * 0x240 + 0x0c, spawned[i]);
            real(PLAYERS + i * 0x240 + 0x14, score[i]);
            word(PLAYERS + i * 0x240 + 0x84, i);
        }
        word(GAME + 0x7c, PRIZES);
        word(GAME + 0x80, 5);
        word(PRIZES + 4 * 0x24 + 0x20, 1);      // a reward for finishing, not a bubble in the level
        word(GAME + 0x78, THING);
        word(THING + 0x50, THING + 0x200);
        word(THING + 0x200 + 0x14, WORLD);
        word(WORLD + 0x520, 7);
        word(WORLD + 0x8c, HEADS);
        word(WORLD + 0x90, 1);
        word(HEADS, HEADS + 0x100);
        word(HEADS + 0x100 + 0x2c, 0);
        word(HEADS + 0x100 + 8, thing(640));
        word(WORLD + 0xec, MARKS);
        word(WORLD + 0xf0, 3);
        for (int i = 0; i < 3; i++) {
            int m = MARKS + 0x100 * (i + 1);
            word(MARKS + 4 * i, m);
            word(m + 8, thing(1000 * i));
            word(m + 0xc, i < 2 ? 0x01000000 : 0);
            word(m + 0x10, i + 1);
        }
        g.update();
        yes("players that have appeared", g.players == 2 && g.score[0] == 1250 && g.score[1] == 300 && g.number[1] == 2);
        yes("prizes, without the rewards", g.prizes == 4);
        yes("deaths", g.level && g.deaths == 7);
        yes("place", g.x == 640);
        yes("checkpoints", g.points == 3 && g.pointX[2] == 2000 && g.pointOrder[1] == 2 && g.pointOrder[2] == -1);
        long before = g.print();
        g.update();
        yes("nothing changed", before == g.print());
        real(PLAYERS + 0x14, 1260);
        g.update();
        yes("a new score is seen", before != g.print());

        // The game runs on while this reads: whatever it finds, it must neither throw nor leave its bounds.
        byte[] good = ram.array().clone();
        Random random = new Random(1);
        int[] places = { GameState.GAME, GAME + 0x78, GAME + 0x7c, GAME + 0x80, GAME + 0x138, GAME + 0x13c, THING + 0x50, THING + 0x214, WORLD + 0x520,
            WORLD + 0x8c, WORLD + 0x90, WORLD + 0xec, WORLD + 0xf0, HEADS, HEADS + 0x108, MARKS, MARKS + 4, MARKS + 0x108, PLAYERS + 0x14, PLAYERS + 0x0c };
        int[] bad = { 0, -1, 1, Integer.MAX_VALUE, Integer.MIN_VALUE, 0x7fc00000, FROM + SIZE - 2 };
        for (int i = 0; i < 20000; i++) {
            System.arraycopy(good, 0x66000, ram.array(), 0x66000, 1024);
            System.arraycopy(good, 0x100000, ram.array(), 0x100000, 0xa000);
            for (int n = random.nextInt(3); n >= 0; n--) word(places[random.nextInt(places.length)], random.nextInt(3) == 0 ? random.nextInt() : bad[random.nextInt(bad.length)]);
            g.update();
            g.print();
            yes("in bounds", g.players <= GameState.MAX_PLAYERS && g.points <= GameState.MAX_POINTS && g.prizes <= 512 && g.deaths >= 0);
            for (int k = 0; k < g.points; k++) yes("a real place", Math.abs(g.pointX[k]) < 1e7f);
        }
        System.out.println("GameStateTest: " + checks + " checks pass");
    }
}
