package com.lbp.recomp;

import java.nio.ByteBuffer;

/**
 * What the lower screen shows of the running game, read from its memory and never written.
 * The addresses are those of update 1.30 of BCUS98208, the only version this port runs. They follow the
 * game's own script functions (GetPlayerScore, GetDeathCount, GetNumCollectablesInLevel, GetBestCheckpoint).
 * The game runs on while this reads, so every pointer and count is checked and a read may fail.
 */
final class GameState {
    /** Copies guest memory, big-endian as the game left it; false when there is none (game/main.cpp). */
    private static native boolean nativeRead(int at, byte[] out, int count);

    interface Memory { boolean read(int at, byte[] out, int count); }

    static final int MAX_POINTS = 64, MAX_PLAYERS = 4;
    static final int INTRODUCTION = 0xA783;     // its slot number, as CurrentLevelIsIntro compares it
    static final int GAME = 0x866758;           // where the pointer to the running game is
    private static final int PLAYER = 0x240, PRIZE = 0x24;

    boolean running, pod, level;
    int slotType, slot, players, deaths, prizes, points;
    final int[] number = new int[MAX_PLAYERS];
    final float[] score = new float[MAX_PLAYERS];
    final float[] pointX = new float[MAX_POINTS];
    final int[] pointOrder = new int[MAX_POINTS];      // -1: not reached, else the order it was reached in
    float x = Float.NaN;       // the first player's place along the level

    private final Memory memory;
    private final byte[] raw = new byte[4096];
    private final ByteBuffer big = ByteBuffer.wrap(raw);       // big-endian, as the PS3

    GameState() { this(GameState::nativeRead); }

    /** GameStateTest brings its own memory. */
    GameState(Memory memory) { this.memory = memory; }

    private boolean get(int at, int count) { return at != 0 && memory.read(at, raw, count); }
    private int word(int at) { return get(at, 4) ? big.getInt(0) : 0; }

    /** The x of a thing in the level, or NaN. */
    private float place(int thing) {
        int pos = thing == 0 ? 0 : word(thing + 0x1c), matrix = pos == 0 ? 0 : word(pos + 0x190);
        float v = matrix != 0 && get(matrix + 0x70, 4) ? big.getFloat(0) : Float.NaN;
        return Math.abs(v) < 1e7f ? v : Float.NaN;
    }

    void update() {
        int game = word(GAME);
        running = game != 0;
        level = pod = false;
        players = prizes = points = deaths = 0;
        x = Float.NaN;
        if (!running || !get(game, 0x160)) return;
        slotType = big.getInt(0x120);
        slot = big.getInt(0x124);
        pod = raw[0x159] != 0;
        int list = big.getInt(0x138), count = big.getInt(0x13c);
        int prizeList = big.getInt(0x7c), prizeCount = big.getInt(0x80), current = big.getInt(0x78);

        for (int i = 0; i < count && i < 8 && players < MAX_PLAYERS && list != 0; i++) {
            if (!get(list + i * PLAYER, 0x90) || big.getInt(0x0c) <= 0) continue;      // has not appeared yet
            float s = big.getFloat(0x14);
            if (Float.isNaN(s) || Math.abs(s) > 1e9f) continue;
            number[players] = big.getInt(0x84);
            score[players++] = s;
        }
        if (prizeCount > 0 && prizeCount <= 512 && prizeList != 0)
            for (int i = 0; i < prizeCount; i++) if (get(prizeList + i * PRIZE, PRIZE) && big.getInt(0x20) == 0) prizes++;

        int thing = current == 0 ? 0 : word(current + 0x50), world = thing == 0 ? 0 : word(thing + 0x14);
        if (world == 0) return;
        level = true;
        deaths = Math.max(0, word(world + 0x520));
        if (!get(world + 0x8c, 8)) return;
        int heads = big.getInt(0), headCount = big.getInt(4);
        for (int i = 0; i < headCount && i < 8 && heads != 0; i++) {
            int head = word(heads + 4 * i);
            if (head == 0 || players > 0 && word(head + 0x2c) != number[0]) continue;
            x = place(word(head + 8));
            break;
        }
        if (!get(world + 0xec, 8)) return;
        int marks = big.getInt(0), markCount = big.getInt(4);
        for (int i = 0; i < markCount && points < MAX_POINTS && marks != 0; i++) {
            int mark = word(marks + 4 * i);
            if (mark == 0 || !get(mark, 0x14)) continue;
            boolean active = raw[0x0c] != 0;
            int order = big.getInt(0x10), owner = big.getInt(8);
            float at = place(owner);
            if (Float.isNaN(at)) continue;
            pointX[points] = at;
            pointOrder[points++] = active ? Math.max(0, order) : -1;
        }
    }

    /** Changes whenever something on the page would look different. */
    long print() {
        long h = (running ? 1 : 0) + (pod ? 2 : 0) + (level ? 4 : 0);
        h = h * 31 + slot + 31L * deaths + 977L * prizes + 7919L * players;
        for (int i = 0; i < players; i++) h = h * 31 + Float.floatToIntBits(score[i]);
        for (int i = 0; i < points; i++) h = (h * 31 + pointOrder[i]) * 31 + Math.round(pointX[i]);
        return h * 31 + (Float.isNaN(x) ? 0 : Math.round(x / 8));
    }
}
