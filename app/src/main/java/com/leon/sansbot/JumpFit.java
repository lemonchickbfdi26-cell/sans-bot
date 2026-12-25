package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;

/** Сверяет настоящие прыжки сердца с расчётом и замечает, если кнопка прыжка не работает. */
final class JumpFit {
    private static final class Jump {
        final float[] t = new float[60], y = new float[60];
        int n;
        float hold;
    }

    private final Physics ph;
    private final List<Jump> jumps = new ArrayList<>();
    private Jump cur;
    private long start;
    private boolean rising;
    int count;
    /** Сколько раз подряд нажали, а сердце не взлетело. */
    int dud;
    /** Последний прыжок для панельки: держали мс, высота в пикселях, сколько летели мс. */
    int lastHold, lastTop, lastAir;
    float error;

    JumpFit(Physics p) { ph = p; }

    void press(long now, int holdMs) {
        cur = new Jump();
        cur.hold = holdMs / 1000f;
        start = now;
        rising = false;
    }

    void cancel() { cur = null; }

    /** up - высота над полом в клетках. Возвращает задержку прыжка в секундах, если прыжок закончился, иначе -1. */
    float see(long now, float up) {
        if (cur == null) return -1;
        float t = (now - start) / 1000f;
        if (!rising && t > 0.45f) dud++;
        if (t > 1.9f || cur.n >= 60 || (!rising && t > 0.45f)) {
            cur = null;
            return -1;
        }
        if (cur.n == 0 && up > 1.8f) { // прыгнули не с пола - такой прыжок не показателен
            cur = null;
            return -1;
        }
        cur.t[cur.n] = t;
        cur.y[cur.n++] = Math.max(0, up);
        if (up > 2.5f) {
            rising = true;
            dud = 0;
        }
        if (!rising || up > 1.2f) return -1;
        Jump j = cur;
        cur = null;
        float top = 0, first = -1;
        for (int i = 0; i < j.n; i++) {
            top = Math.max(top, j.y[i]);
            if (first < 0 && j.y[i] > 1) first = j.t[i];
        }
        lastHold = Math.round(j.hold * 1000);
        lastTop = Math.round(top * 2);
        lastAir = Math.round((t - first) * 1000);
        jumps.add(j);
        if (jumps.size() > 6) jumps.remove(0);
        count++;
        // Числа прыжка измерены по записи боя и больше не меняются: сорванные прыжки их только портили.
        float[] lag = new float[1];
        float e = error = loss(j, ph.jump, ph.grav, ph.cut, lag);
        return e < 3 ? lag[0] : -1;
    }

    /** Средний квадрат ошибки (клетки) при самой подходящей задержке. */
    private float loss(Jump q, float j, float g, float c, float[] lagOut) {
        final float dt = 1f / 60;
        float[] m = new float[130];
        float v = j, y = 0;
        int land = m.length;
        for (int i = 1; i < m.length; i++) {
            boolean hold = (i - 1) * dt < q.hold;
            float f = 0.5f;
            if (!hold && v > c) v = c;
            y += v * f;
            v += Physics.accel(v) * g * f;
            if (y <= 0) { land = i; break; }
            m[i] = y;
        }
        float best = 1e9f;
        for (float lag = 0.03f; lag < 0.26f; lag += 0.01f) {
            float s = 0;
            for (int i = 0; i < q.n; i++) {
                float at = (q.t[i] - lag) / dt;
                int k = (int) Math.floor(at);
                float p = k < 0 || k + 1 >= land ? 0 : m[k] + (m[k + 1] - m[k]) * (at - k);
                s += (p - q.y[i]) * (p - q.y[i]);
            }
            s /= q.n;
            if (s < best) {
                best = s;
                if (lagOut != null) lagOut[0] = lag;
            }
        }
        return best;
    }
}
