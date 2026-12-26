package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;

/**
 * Две атаки после леса, снятые с записи: пушки по бокам с двумя качающимися платформами и башня, где всё едет вверх.
 * Время тут - кадры игры. Предмет: {вид, x0, x1, верх, низ, скорость вбок, скорость вверх}, высота - над полом.
 */
final class Stage {
    static final int NONE = 0, GUNS = 2, TOWER = 3;
    /** Место, где просто не стоит задерживаться: сюда бьют пушки. Последнее число - цена кадра. */
    static final int ZONE = 10;
    /** На телефоне игра в этих атаках идёт чуть медленнее тридцати кадров. */
    static final float FPS = 28.5f;
    static final int PERIOD = 126, TOWER_END = 425;

    int kind;
    float n;
    private long at = -99999;
    private int off;

    void reset() {
        kind = NONE;
        at = -99999;
    }

    static int height(int kind) { return kind == GUNS ? 144 : 169; }

    static int width(int kind) { return kind == GUNS ? 87 : 95; }

    private static float swing(float n) {
        float p = ((n % PERIOD) + PERIOD) % PERIOD;
        return p < 63 ? 62 - p : p - 64;
    }

    private static float swingV(float n) { return ((n % PERIOD) + PERIOD) % PERIOD < 63 ? -1 : 1; }

    /** Платформы башни: x и на сколько кадров позже первой они приезжают на ту же высоту. */
    private static final int[][] UP = {{35, 59, 0}, {9, 34, 42}, {59, 84, 87}, {65, 78, 126}, {24, 37, 180}, {17, 30, 232}, {65, 78, 232}, {35, 60, 295}};

    static List<float[]> world(int kind, float n) {
        List<float[]> r = new ArrayList<>();
        if (kind == GUNS) {
            float x = swing(n), v = swingV(n);
            r.add(new float[]{Comp.PLATFORM, x, x + 24, 144 - 25, 0, v, 0});
            r.add(new float[]{Comp.PLATFORM, 62 - x, 86 - x, 144 - 80, 0, -v, 0});
            // пушки бьют по верху, середине и низу, и только нижняя платформа всегда между лучами
            r.add(new float[]{ZONE, -9, 99, 42, -9, .35f, 0});
            r.add(new float[]{ZONE, -9, 99, 150, 72, .35f, 0});
        } else if (kind == TOWER) {
            r.add(new float[]{1, -9, 109, 9, 0, 0, 0});
            // под самым потолком платформа уходит из рамки - без нужды туда не ездим
            r.add(new float[]{ZONE, -9, 109, 190, 145, .4f, 0});
            for (int[] p : UP) {
                float u = n + 1 - p[2];
                if (u > -40 && u < 190) r.add(new float[]{Comp.PLATFORM, p[0], p[1], u, 0, 0, 1});
            }
            row(r, n - 64, 4 + 2.78f * (n - 95), 2.78f);
            row(r, n - 200, 43 - 2.78f * (n - 221), -2.78f);
        }
        return r;
    }

    /** Ряд лежачих костей: едет вверх вместе с миром и вбок по кругу. */
    private static void row(List<float[]> r, float u, float x, float v) {
        if (u < -40 || u > 190) return;
        float a = x % 55.5f;
        if (a > 0) a -= 55.5f;
        for (int i = 0; i < 4; i++) r.add(new float[]{1, a + i * 55.5f, a + i * 55.5f + 32, u, u - 5, v, 1});
    }

    /** Узнать атаку по рамке и подвести часы по платформам. */
    void see(Scene s, long now) {
        int k = !s.blue || s.grav != Scene.DOWN ? NONE : Math.abs(s.w - 87) < 3 && Math.abs(s.h - 144) < 3 ? GUNS : Math.abs(s.w - 95) < 3 && Math.abs(s.h - 169) < 3 ? TOWER : NONE;
        if (k == NONE) {
            if (now - at > 1500) kind = NONE;
            return;
        }
        if (k != kind || now - at > 1500) {
            kind = k;
            n = k == GUNS ? 24 : 18;
            off = 0;
        } else n += (now - at) * FPS / 1000f;
        at = now;
        float best = 1e9f;
        for (Comp c : s.comps) {
            boolean line = c.type == Comp.PLATFORM || c.type == Comp.WHITE && c.h() <= 2;
            if (!line || c.w() < 10 || c.w() > 28) continue;
            if (k == GUNS) {
                if (c.w() < 20) continue;
                float x = Math.abs(c.y0 - 25) < 4 ? c.x0 : Math.abs(c.y0 - 80) < 5 ? 62 - c.x0 : -99;
                if (x == -99) continue;
                float p = ((n % PERIOD) + PERIOD) % PERIOD;
                for (float q : new float[]{62 - x, 64 + x}) {
                    float d = q - p;
                    if (d > 63) d -= PERIOD;
                    if (d < -63) d += PERIOD;
                    if (Math.abs(d) < Math.abs(best)) best = d;
                }
            } else for (int[] p : UP) {
                if (Math.abs(p[0] - c.x0) > 2 || Math.abs(p[1] - c.x1) > 3) continue;
                float d = 168 + p[2] - c.y0 - n;
                if (Math.abs(d) < Math.abs(best)) best = d;
            }
        }
        if (Math.abs(best) < 6) {
            n += best * .5f;
            off = 0;
        } else if (best < 1e8f && ++off >= 3) {
            // часы стояли неверно с самого начала
            if (Math.abs(best) < 60) n += best;
            off = 0;
        }
        for (Comp c : s.comps) if (c.type == Comp.PLATFORM) {
            c.vx = k == GUNS ? (c.y0 < 50 ? 1 : -1) * swingV(n) * FPS : 0;
            c.vy = k == GUNS ? 0 : -FPS;
            c.known = true;
        }
    }

    boolean on() { return kind != NONE && (kind != TOWER || n < TOWER_END); }

    /** То, чего нет на карте: огоньки и всё, что приедет после записанного куска. */
    List<float[]> extra(Scene s) {
        List<float[]> r = new ArrayList<>(), w = world(kind, n);
        for (Comp c : s.comps) {
            if (kind == TOWER && c.type != Comp.PLATFORM && c.y0 > s.h - 16) continue; // шипы на полу уже есть на карте
            float u1 = s.h - c.y0, u0 = s.h - 1 - c.y1;
            boolean seen = false;
            for (float[] i : w) seen |= i[0] != ZONE && c.x0 > i[1] - 6 && c.x1 < i[2] + 6 && Math.abs(i[3] - u1) < 7;
            if (seen) continue;
            boolean plat = c.type == Comp.PLATFORM || c.h() <= 2 && c.w() > 9;
            float vx = c.known ? Math.max(-4, Math.min(4, c.vx / FPS)) : 0, vy = kind == TOWER ? c.known && !plat && c.w() < 20 ? Math.max(-2, Math.min(3, -c.vy / FPS)) : 1 : 0;
            r.add(new float[]{plat ? Comp.PLATFORM : 1, c.x0, c.x1, u1, u0, plat ? 0 : vx, vy});
        }
        return r;
    }
}
