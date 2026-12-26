package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;

/**
 * Прохождение атаки с платформами по карте и готовой таблице: физика тут та же, по которой таблицу считали.
 * x - клетки рамки, u - высота центра сердца над полом.
 */
final class Runner {
    static final int L = Planner.L, R = Planner.R, U = Planner.U, Z = Planner.Z;
    /** Рывок целиком: отпустить стрелки хотя бы на два кадра (иначе игра его не засчитывает), побелеть, лететь, прийти в себя. */
    static final int PRE = 3, POST = 6, DASH = PRE + Physics.DASH_WAIT + Physics.DASH_STEPS + POST;
    static final int SPAN = 40;
    private static final float EDGE = .6f;
    private static final Physics ph = new Physics();

    /** Правый край и нужно ли держаться правее: на едущих картах слева платформы кончаются. */
    float xmax = 177;
    boolean lean = true;
    /** Можно ли делать рывки. */
    boolean dashes = true;

    float[][][] zones = new float[SPAN][][], bones = new float[SPAN][][], plats = new float[SPAN][][], rings = new float[SPAN][][];
    float[] ceil = new float[SPAN];

    // текущее сердце
    float x, u, v, acc;
    boolean ground, used;

    void see(int k, List<float[]> world, float top) {
        List<float[]> z = new ArrayList<>(), b = new ArrayList<>(), p = new ArrayList<>(), r = new ArrayList<>();
        for (float[] i : world) if (i[2] > -10 && i[1] < 192) (i[0] == Stage.ZONE ? z : i[0] == Maps.RING ? r : i[0] == Comp.PLATFORM ? p : b).add(i);
        bones[k] = b.toArray(new float[0][]);
        plats[k] = p.toArray(new float[0][]);
        rings[k] = r.toArray(new float[0][]);
        zones[k] = z.toArray(new float[0][]);
        ceil[k] = top;
    }

    float contact(int t, float x, float u) {
        float c = 0;
        for (float[] b : bones[t]) {
            float dx = Math.max(b[1] - x, x - b[2]);
            if (dx >= 5) continue;
            float d = Math.max(dx, Math.max(b[4] - u, u - b[3]));
            if (d < 2.6f) return 45;
            if (d < 3.6f) c = Math.max(c, 16);
            else if (d < 5) c = Math.max(c, 3);
        }
        for (float[] b : zones[t]) if (u < b[3] && u > b[4]) c += b[5];
        if (lean && x < 14) c += (14 - x) * .08f;
        return c;
    }

    void step(int t, int dx, boolean jump, float dash, float rise, boolean fly) {
        float vx = fly ? dash : dx * ph.walk;
        if (fly) v = rise;
        else if (ground && jump) v = ph.jump;
        else {
            if (!jump && v > ph.cut) v = ph.cut;
            v += Physics.accel(v);
        }
        float ou = u, ox = x;
        u += v;
        ground = false;
        for (float[] p : plats[t]) {
            float top = p[3] + Physics.ON;
            if (x < p[1] || x > p[2]) continue;
            if (v <= 0 && ou >= top - 1.6f && u <= top + .6f) {
                u = top;
                v = 0;
                ground = true;
                vx += p.length > 5 ? p[5] : -2;
                // у самого края стоять опасно: опоздали на кадр - и уже падаем
                float edge = Math.min(x - p[1], p[2] - x);
                if (edge < 4) acc += (4 - edge) * EDGE;
            }
        }
        if (u <= 4) {
            u = 4;
            v = 0;
            ground = true;
        }
        if (u > ceil[t] - 3) {
            u = ceil[t] - 3;
            if (v > 0) v = 0;
        }
        x = Math.max(3, Math.min(xmax, x + vx));
        if (ground) used = false;
        for (float[] r : rings[t]) if (Math.abs(x - (r[1] + r[2]) / 2) < 7 && Math.abs(u - (r[3] + r[4]) / 2) < 7) used = false;
        float c = contact(t, x, u);
        // в рывке за шаг пролетаем девять клеток: проверяем и по дороге, чтобы не проскочить сквозь кость
        if (fly && c < 45) for (int i = 1; i < 3; i++) c = Math.max(c, contact(t, ox + (x - ox) * i / 3, ou + (u - ou) * i / 3));
        acc += c;
    }

    /** Прыжок - одно нажатие заданной длины: сменить стрелку, не сорвав его, телефон не умеет. */
    static final int[] HOLD = {4, 8, 12, 16};
    static final int D0 = 3 + 3 * 4, ACTS = D0 + 15;

    /** 0..2: стоять, вправо, влево; 3..14: прыжок с земли; дальше рывок в пять сторон и куда идти после него. */
    int act(int t, int a, boolean side) {
        if (a < 3) {
            int dx = a == 2 ? -1 : a;
            if (dx != 0) acc += .1f;
            for (int e = 0; e < 2; e++) step(t + e, dx, false, 0, 0, false);
            return 2;
        }
        if (a < D0) {
            if (!ground) return 0;
            int dx = (a - 3) % 3 == 2 ? -1 : (a - 3) % 3, n = HOLD[(a - 3) / 3], s = 0;
            acc += .3f;
            // сначала отпускаем стрелки - это лишний кадр
            if (side) {
                step(t, 0, false, 0, 0, false);
                s = 1;
                if (!ground) return 0;
            }
            for (int e = 0; e < n; e++) step(t + s + e, dx, true, 0, 0, false);
            return s + n;
        }
        if (used || !dashes) return 0;
        int d = (a - D0) % 5, pre = side ? PRE : 1, post = post(a), dx = d == 0 || d == 2 ? 1 : d == 1 || d == 3 ? -1 : 0;
        // с пола «вверх + Z» игра понимает как обычный прыжок
        if (d == 4 && ground) return 0;
        boolean up = d >= 2;
        acc += 5;
        for (int e = 0; e < pre; e++) step(t + e, 0, false, 0, 0, false);
        used = true;
        t += pre;
        int air = Physics.DASH_WAIT + Physics.DASH_STEPS;
        for (int e = 0; e < air + POST; e++) {
            if (e >= air) {
                if (e == air && !ground) v = .3f;
                step(t + e, post, false, 0, 0, false);
            } else {
                boolean go = e >= Physics.DASH_WAIT;
                float sp = !go ? 0 : up && dx != 0 ? Physics.DASH_X : Physics.DASH;
                step(t + e, 0, false, dx * sp, !up || !go ? .001f : dx != 0 ? Physics.DASH_Y : Physics.DASH_UP, true);
            }
        }
        return DASH - PRE + pre;
    }

    static int post(int a) {
        int p = (a - D0) / 5;
        return p == 2 ? -1 : p;
    }

    /** Кнопки для действия; для рывка ещё и стрелка на выход. */
    static int keys(int a) {
        if (a < D0) return (a % 3 == 1 ? R : a % 3 == 2 ? L : 0) | (a >= 3 ? U : 0);
        int d = (a - D0) % 5, p = post(a);
        return Z | (d == 0 || d == 2 ? R : d == 1 || d == 3 ? L : 0) | (d >= 2 ? U : 0) | (p > 0 ? Planner.AR : p < 0 ? Planner.AL : 0);
    }

    /** Цена лучшего найденного пути. */
    float best;

    /** Лучшее действие из этого места: два хода перебором, дальше таблица. off - сдвиг карты на нулевом шаге. */
    int choose(Route r, float off, float per, boolean side, int held) {
        float x0 = x, u0 = u, v0 = v;
        boolean g0 = ground, s0 = used;
        best = 1e9f;
        int take = 0;
        for (int a = 0; a < ACTS; a++) {
            set(x0, u0, v0, g0, s0);
            acc = 0;
            int n = act(0, a, side);
            if (n == 0) continue;
            float x1 = x, u1 = u, v1 = v, c1 = acc;
            boolean g1 = ground, s1 = used;
            float m = 1e9f;
            for (int b = 0; b < ACTS; b++) {
                set(x1, u1, v1, g1, s1);
                acc = c1;
                int k = act(n, b, a % 3 != 0 && a < D0 || a >= 3 && a < D0 && b >= D0);
                if (k == 0) continue;
                m = Math.min(m, acc + r.cost(off - per * (n + k), x, u, v, ground, used));
            }
            if ((keys(a) & 7) != (held & 7)) m += .02f;
            if (m < best) {
                best = m;
                take = a;
            }
        }
        set(x0, u0, v0, g0, s0);
        return take;
    }

    void set(float x, float u, float v, boolean g, boolean s) {
        this.x = x;
        this.u = u;
        this.v = v;
        ground = g;
        used = s;
    }
}
