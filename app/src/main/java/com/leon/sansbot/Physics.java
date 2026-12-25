package com.leon.sansbot;

/** Как двигается сердце. Клетки за шаг (1/30 секунды). Числа как в Undertale, скорость бот уточняет сам. */
final class Physics {
    static final float DT = 1f / 30;
    static final float R = 4;
    float walk = 2f, dash = 5f;
    static final int DASH_STEPS = 5;

    /** Новая вертикальная скорость (вверх - плюс) в синем режиме. */
    static float gravity(float v, boolean hold) {
        if (!hold && v > 0.5f) v = 0.5f;
        if (v > 2f) return v - 0.1f;
        if (v > 0.5f) return v - 0.25f;
        if (v > -0.25f) return v - 0.1f;
        if (v > -4f) return v - 0.3f;
        return v;
    }

    /** Начальная скорость прыжка, бот уточняет её по настоящим прыжкам. */
    float jump = 3f;
}
