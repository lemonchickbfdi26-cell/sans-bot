package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;

/**
 * Две атаки после леса, снятые с записи: пушки по бокам с двумя качающимися платформами и башня, где всё едет вверх.
 * Время тут - кадры игры. Предмет: {вид, x0, x1, верх, низ, скорость вбок, скорость вверх}, высота - над полом.
 */
final class Stage {
    static final int NONE = 0, GUNS = 2, TOWER = 3, HAIL = 6;
    /** Кости на потолке: пар всего девять, едут навстречу по две клетки за кадр, пара каждые 25 кадров. */
    static final int PAIRS = 9, HAIL_END = 300;
    /** Место, где просто не стоит задерживаться: сюда бьют пушки. Последнее число - цена кадра. */
    static final int ZONE = 10;
    /** На телефоне игра в этих атаках идёт чуть медленнее тридцати кадров. */
    float fps() { return kind == HAIL ? 30.4f : kind == GUNS ? 29.2f : 28.5f; }
    static final int PERIOD = 126, TOWER_END = 425;

    /** Кадр первого выстрела и сколько кадров между выстрелами. Время у всех боёв одинаковое, а ряд каждый раз случайный. */
    static final float FIRE0 = 48, FIRE = 34.25f;
    /** Высота середины луча над полом: верхний ряд, средний, нижний. */
    static final float[] ROW = {138.5f, 86.5f, 22.5f};
    /** Столько кадров после начала выстрела луч ещё опасен (с запасом). */
    static final int BURN = 12;
    static final int SHOTS = 12;

    /** Номер ближайшего выстрела, который ещё не закончился. */
    static int shot(float n) { return Math.max(0, (int) Math.floor((n - BURN - FIRE0) / FIRE) + 1); }

    static float fire(int k) { return FIRE0 + FIRE * k; }

    /** В какой ряд ударит каждый выстрел: -1 - ещё не видно. Первый всегда верхний. */
    final int[] rows = new int[SHOTS];

    /** Лучи пушек. Ряд неизвестен - опасны все три, но каждый на треть. */
    static void beams(List<float[]> r, float n, int[] rows) {
        int k = shot(n);
        if (k >= SHOTS) return;
        float d = n - fire(k);
        if (d < -5 || d > BURN) return;
        float hot = d < -2 || d > 10 ? 3 : 8;
        for (int i = 0; i < 3; i++) {
            if (rows[k] >= 0 && rows[k] != i) continue;
            float c = rows[k] >= 0 ? 1 : 1 / 3f;
            r.add(new float[]{ZONE, -9, 99, ROW[i] + 25, ROW[i] - 25, hot * c, 0});
            r.add(new float[]{ZONE, -9, 99, ROW[i] + 28, ROW[i] - 28, 1.5f * c, 0});
        }
    }

    /** Таблица для пушек: ряд виден - берём посчитанную под него, нет - среднее из трёх. */
    static final class Mix extends Route {
        private final Route[] t;
        int[] rows;

        private Mix(Route[] t) {
            super(t[0].layers, t[0].nu, t[0].nx, t[0].v);
            this.t = t;
        }

        static Mix load() {
            Route[] t = {Route.get(2), Route.get(4), Route.get(5)};
            return t[0] == null || t[1] == null || t[2] == null ? null : new Mix(t);
        }

        @Override
        float cost(float off, float x, float u, float vel, boolean ground, boolean used) {
            int k = shot((START - off) / 2), r = k < SHOTS ? rows[k] : -1;
            if (r >= 0) return t[r].cost(off, x, u, vel, ground, used);
            return (t[0].cost(off, x, u, vel, ground, used) + t[1].cost(off, x, u, vel, ground, used) + t[2].cost(off, x, u, vel, ground, used)) / 3;
        }
    }

    private Mix mix;

    Route route() {
        if (kind != GUNS) return Route.get(kind);
        if (mix == null) mix = Mix.load();
        if (mix != null) mix.rows = rows;
        return mix;
    }

    /** Морда пушки показывается почти за секунду до выстрела и стоит напротив своего ряда. */
    private void aim(Scene s) {
        int k = shot(n);
        if (k == 0 || k >= SHOTS) return;
        // прошлая морда ещё улетает, а новая уже едет на место
        if (n < fire(k - 1) + 6 || n > fire(k) - 1) return;
        for (Comp c : s.blasters) {
            if (c.w() < 60 || c.h() < 45) continue;
            boolean left = c.x1 < -10 && c.x1 > -45, right = c.x0 > s.w + 8 && c.x0 < s.w + 42;
            if (!left && !right) continue;
            float y = s.h - 1 - (c.y0 + c.y1) / 2f;
            for (int i = 0; i < 3; i++) if (Math.abs(ROW[i] - y) < 8) {
                if (i == want) {
                    if (++sure >= 2) rows[k] = i;
                } else {
                    want = i;
                    sure = 1;
                }
            }
        }
    }

    private int want = -1, sure;

    int kind;
    float n;
    private long at = -99999;
    private int off;

    void reset() {
        kind = NONE;
        at = -99999;
    }

    static int height(int kind) { return kind == GUNS ? 144 : kind == HAIL ? 64 : 169; }

    static int width(int kind) { return kind == GUNS ? 87 : kind == HAIL ? 181 : 95; }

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
        } else if (kind == HAIL) {
            // короткие стоят на «полу» (он сверху) и едут влево, длинные свисают с другой стороны и едут вправо
            for (int i = 0; i < PAIRS; i++) {
                float x = 180 - 2 * n + 50 * i;
                if (x < -9 || x > 200) continue;
                r.add(new float[]{1, x, x + 4, 9, -9, -2, 0});
                r.add(new float[]{1, 176 - x, 180 - x, 90, 11, 2, 0});
            }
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
        if (hail(s, now)) return;
        int k = !s.blue || s.grav != Scene.DOWN ? NONE : Math.abs(s.w - 87) < 3 && Math.abs(s.h - 144) < 3 ? GUNS : Math.abs(s.w - 95) < 3 && Math.abs(s.h - 169) < 3 ? TOWER : NONE;
        if (k == NONE) {
            if (now - at > (kind == GUNS ? 4000 : 1500)) kind = NONE;
            return;
        }
        // вспышка от выстрела иногда прячет рамку надолго - часы при этом идут дальше
        if (k != kind || now - at > (k == GUNS ? 4000 : 1500)) {
            java.util.Arrays.fill(rows, -1);
            rows[0] = 0;
            kind = k;
            n = k == GUNS ? 24 : 18;
            off = 0;
        } else n += (now - at) * fps() / 1000f;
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
        if (k == GUNS) aim(s);
        for (Comp c : s.comps) if (c.type == Comp.PLATFORM) {
            c.vx = k == GUNS ? (c.y0 < 50 ? 1 : -1) * swingV(n) * fps() : 0;
            c.vy = k == GUNS ? 0 : -fps();
            c.known = true;
        }
    }

    /** На потолке бывают только короткие и длинные кости, и никаких платформ. */
    private static boolean pairs(Scene s) {
        int good = 0, bad = 0;
        for (Comp c : s.comps) {
            if (c.type == Comp.PLATFORM) return false;
            if (c.type != Comp.WHITE || c.x0 < 2 || c.x1 > s.w - 3) continue;
            if (c.w() >= 4 && c.w() <= 6 && (c.y0 <= 1 && c.y1 >= 6 && c.y1 <= 10 || c.y0 >= 8 && c.y0 <= 12 && c.y1 >= s.h - 3)) good++;
            else bad++;
        }
        return good >= bad;
    }

    /** Кости на потолке: часы подводим по коротким. */
    private boolean hail(Scene s, long now) {
        if (!s.blue || s.grav != Scene.UP || Math.abs(s.w - 181) > 3 || Math.abs(s.h - 64) > 2 || !pairs(s)) {
            // это другая атака: сердце просто мелькнуло вверх ногами
            if (kind == HAIL && now - at > 250) kind = NONE;
            return false;
        }
        float lead = 999, best = 99;
        boolean fresh = kind != HAIL || now - at > 1500;
        if (!fresh) n += (now - at) * fps() / 1000f;
        for (Comp c : s.comps) {
            if (c.type != Comp.WHITE || c.w() < 4 || c.w() > 6) continue;
            boolean small = c.y0 <= 1 && c.y1 >= 6 && c.y1 <= 10, big = c.y0 >= 8 && c.y0 <= 12 && c.y1 >= s.h - 3;
            if (!small && !big || c.x0 < 2 || c.x1 > s.w - 3) continue;
            float x = small ? c.x0 : 176 - c.x0;
            lead = Math.min(lead, x);
            float d = (180 - x) / 2 - n;
            d -= 25 * Math.round(d / 25);
            if (Math.abs(d) < Math.abs(best)) best = d;
        }
        if (fresh) {
            if (lead > 180) return false;
            kind = HAIL;
            n = (180 - lead) / 2;
        } else if (best < 99) n += best * (Math.abs(best) > 3 ? 1 : .4f);
        at = now;
        return true;
    }

    boolean on() { return kind != NONE && (kind != HAIL || n < HAIL_END - 12) && (kind != TOWER || n < TOWER_END) && (kind != GUNS || n < fire(SHOTS - 2)); }

    /** То, чего нет на карте: огоньки и всё, что приедет после записанного куска. */
    List<float[]> extra(Scene s) {
        List<float[]> r = new ArrayList<>();
        // у пушек на карте есть всё: платформы и лучи
        if (kind == GUNS || kind == HAIL) return r;
        List<float[]> w = world(kind, n);
        for (Comp c : s.comps) {
            if (kind == TOWER && c.type != Comp.PLATFORM && c.y0 > s.h - 16) continue; // шипы на полу уже есть на карте
            float u1 = s.h - c.y0, u0 = s.h - 1 - c.y1;
            boolean seen = false;
            for (float[] i : w) seen |= i[0] != ZONE && c.x0 > i[1] - 6 && c.x1 < i[2] + 6 && Math.abs(i[3] - u1) < 7;
            if (seen) continue;
            boolean plat = c.type == Comp.PLATFORM || c.h() <= 2 && c.w() > 9;
            float vx = c.known ? Math.max(-4, Math.min(4, c.vx / fps())) : 0, vy = kind == TOWER ? c.known && !plat && c.w() < 20 ? Math.max(-2, Math.min(3, -c.vy / fps())) : 1 : 0;
            r.add(new float[]{plat ? Comp.PLATFORM : 1, c.x0, c.x1, u1, u0, plat ? 0 : vx, vy});
        }
        return r;
    }
}
