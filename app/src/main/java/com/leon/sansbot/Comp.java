package com.leon.sansbot;

/** Один предмет в рамке боя: кость, луч, платформа. Координаты в клетках (1 клетка = 2 пикселя игры). */
final class Comp {
    static final int WHITE = 1, CYAN = 2, ORANGE = 3, PLATFORM = 4;
    int type, n;
    int[] xs, ys;
    int x0, y0, x1, y1;
    /** Скорость, клеток в секунду. */
    float vx, vy;
    boolean known;
    /** Сколько кадров подряд предмет не виден сам по себе и ведётся по памяти. */
    int ghost;
    long born;
    // история краёв для измерения скорости
    final float[] hx = new float[10], hy = new float[10];
    final long[] ht = new long[10];
    int hn;

    int w() { return x1 - x0 + 1; }
    int h() { return y1 - y0 + 1; }
}
