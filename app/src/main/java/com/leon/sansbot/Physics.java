package com.leon.sansbot;

/** Как двигается сердце. Клетки за шаг (1/30 секунды). Числа как в Undertale, скорость бот уточняет сам. */
final class Physics {
    static final float DT = 1f / 30;
    static final float R = 4;
    float walk = 2f, dash = 5f;
    static final int DASH_STEPS = 5;

    /** Ускорение за шаг, как в Undertale. */
    static float accel(float v) {
        if (v > 2f) return -0.1f;
        if (v > 0.5f) return -0.25f;
        if (v > -0.25f) return -0.1f;
        if (v > -4f) return -0.3f;
        return 0;
    }

    /** Новая вертикальная скорость (вверх - плюс) в синем режиме. */
    float gravity(float v, boolean hold) {
        if (!hold && v > cut) v = cut;
        return v + accel(v) * grav;
    }

    /** Во сколько раз гравитация сильнее, чем в Undertale, и скорость сразу после отпускания прыжка. */
    float grav = 1f, cut = 0.25f;

    /** Начальная скорость прыжка, бот уточняет её по настоящим прыжкам. */
    float jump = 3f;
}
