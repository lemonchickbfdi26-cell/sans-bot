package com.leon.sansbot;

/** Как двигается сердце. Клетки за шаг (1/30 секунды). Числа как в Undertale, скорость бот уточняет сам. */
final class Physics {
    static final float DT = 1f / 30;
    static final float R = 4;
    float walk = 2f;
    /** Рывок, по записям: сердце на миг белеет, потом 6 шагов летит в сторону зажатых стрелок, около 45 клеток. */
    static final int DASH_WAIT = 2, DASH_STEPS = 6;
    static final float DASH = 7f, DASH_UP = 6.2f, DASH_X = 6.8f, DASH_Y = 5.35f;
    /** Насколько центр сердца выше верхней линии платформы, когда стоит на ней. */
    static final float ON = 2.6f;

    /** Ускорение за шаг, снято с длинных прыжков и падений в записи: падает сердце заметно мягче, чем в Undertale. */
    static float accel(float v) {
        if (v > 1.5f) return -0.1f;
        if (v > 0.5f) return -0.25f;
        if (v > -0.25f) return -0.1f;
        if (v > -2.4f) return -0.2f;
        if (v > -4f) return -0.1f;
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
