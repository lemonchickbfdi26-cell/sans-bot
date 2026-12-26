package com.leon.sansbot;

/**
 * Красная атака с двумя столбами костей: левый едет вверх, правый вниз, а сверху раз в 1,15 секунды бьёт большая пушка.
 * Луч занимает целую дорожку между столбами, и надо заранее проскочить на соседнюю сквозь дыру между костями.
 * Всё известно наперёд, поэтому просто перебираем все пути на полторы секунды вперёд.
 */
final class Cross {
    /** Мс: от появления рамки до первого луча, между лучами, сколько луч опасен. */
    static final int FIRST = 1380, NEXT = 1145, BURN = 330;
    /** Столбы: левый край кости, шаг и высота костей в клетках, скорость в клетках за секунду. */
    static final int LEFT = 38, RIGHT = 93, STEP = 36, TALL = 12;
    static final float SPEED = 45.2f;
    /** Середина луча может быть над любой из трёх дорожек; полуширина с запасом на сердце. */
    static final float[] LANE = {19, 68, 116};
    static final float HALF = 24.5f;

    private boolean on;
    private long at = -9999, fire, faceAt = -9999;
    /** Верх какой-нибудь кости каждого столба прямо сейчас. */
    private final float[] top = {10, 12};
    private float aimX = Float.NaN, aimY = Float.NaN;

    void reset() {
        on = false;
        at = -9999;
    }

    boolean on() { return on; }

    long left(long now) { return fire - now; }

    void see(Scene s, long now) {
        boolean box = !s.blue && s.hasSoul && Math.abs(s.w - 135) <= 3 && Math.abs(s.h - 64) <= 3;
        if (!box) {
            if (now - at > 1500) on = false;
            return;
        }
        if (now - at > 2500) {
            on = false;
            fire = now + FIRST;
            aimX = aimY = Float.NaN;
        }
        float dt = at > 0 && now - at < 3000 ? (now - at) / 1000f : 0;
        top[0] -= SPEED * dt;
        top[1] += SPEED * dt;
        at = now;
        int bones = 0;
        boolean beam = false;
        for (Comp c : s.comps) {
            if (c.type != Comp.WHITE) continue;
            if (c.w() >= 10 && c.w() < 100 && c.h() >= s.h - 2) beam = true;
            for (int i = 0; i < 2; i++) {
                if (Math.abs(c.x0 - (i == 0 ? LEFT : RIGHT)) > 3 || c.w() < 4 || c.w() > 6 || c.h() < 11 || c.h() > 13 || c.y0 <= 0 || c.y1 >= s.h - 1) continue;
                bones++;
                float d = near(c.y0 - top[i]);
                top[i] += Math.abs(d) > 5 ? d : d * .5f;
            }
        }
        if (bones >= 2) on = true;
        if (beam && Math.abs(now - fire) < 260 && now > lastFire + 700) {
            fire = lastFire = now;
        }
        if (now > fire + BURN + 40) {
            lastFire = Math.max(lastFire, fire);
            fire += NEXT;
            aimX = aimY = Float.NaN;
        }
        if (now < fire - 90 && now > lastFire + BURN + 60) face(s, now);
    }

    private long lastFire = -9999;

    private static float near(float d) { return d - STEP * Math.round(d / STEP); }

    /** Куда целится пушка: морда уже почти встала на место перед рамкой. */
    private void face(Scene s, long now) {
        int x0 = 999, x1 = -999, y0 = 999, y1 = -999;
        for (Comp c : s.blasters) {
            boolean up = c.y1 < -18 && c.y1 > -48 && c.h() > 50, down = c.y0 > s.h + 18 && c.y0 < s.h + 48 && c.h() > 50;
            boolean lef = c.x1 < -18 && c.x1 > -48 && c.w() > 50, rig = c.x0 > s.w + 18 && c.x0 < s.w + 48 && c.w() > 50;
            if (up || down) {
                x0 = Math.min(x0, c.x0);
                x1 = Math.max(x1, c.x1);
            } else if (lef || rig) {
                y0 = Math.min(y0, c.y0);
                y1 = Math.max(y1, c.y1);
            }
        }
        if (x1 - x0 > 45 && x1 - x0 < 80) {
            aimX = (x0 + x1) / 2f;
            aimY = Float.NaN;
        } else if (y1 - y0 > 45 && y1 - y0 < 80) {
            aimY = (y0 + y1) / 2f;
            aimX = Float.NaN;
        }
    }

    // ---------------------------------------------------------------- перебор

    private static final int NX = 70, NY = 36, T = 46;
    private final float[][] cost = new float[T + 1][NX * NY];
    private static final int[] DX = {0, 1, -1, 0, 0, 1, 1, -1, -1}, DY = {0, 0, 0, 1, -1, 1, -1, 1, -1};
    private static final int[] KEY = {0, Planner.R, Planner.L, Planner.D, Planner.U, Planner.R | Planner.D, Planner.R | Planner.U, Planner.L | Planner.D, Planner.L | Planner.U};

    /** Цена кадра для сердца в точке x, y через ms миллисекунд. */
    private float pain(float x, float y, float ms, long now) {
        float c = 0;
        for (int i = 0; i < 2; i++) {
            float bx = i == 0 ? LEFT : RIGHT, dx = Math.max(bx - x, x - bx - 4);
            if (dx > 5) continue;
            c += .4f;
            float b = top[i] + (i == 0 ? -SPEED : SPEED) * ms / 1000;
            // ближайшая кость столба
            float d = Math.abs(near(y - b - (TALL - 1) / 2f)) - (TALL - 1) / 2f, e = Math.max(dx, d);
            if (e < 3) c += 60;
            else if (e < 4) c += 14;
            else if (e < 5) c += 2;
        }
        for (int k = 0; k < 2; k++) {
            float t = now + ms - fire - k * NEXT;
            if (t < -60 || t > BURN) continue;
            if (k == 0 && !Float.isNaN(aimX)) c += beam(Math.abs(x - aimX));
            else if (k == 0 && !Float.isNaN(aimY)) c += beam(Math.abs(y - aimY));
        }
        return c;
    }

    private static float beam(float d) { return d < HALF ? 60 : d < HALF + 2 ? 8 : 0; }

    /** x, y - где сердце будет, когда нажатие дойдёт; ms - через сколько это. */
    int plan(Scene s, float x, float y, float ms, int held, long now) {
        x = Math.max(4, Math.min(s.w - 5, x));
        y = Math.max(4, Math.min(s.h - 5, y));
        int cx = Math.round((x - 4) / 2), cy = Math.round((y - 4) / 2);
        float ox = x - cx * 2, oy = y - cy * 2;
        int nx = Math.min(NX, (int) ((s.w - 5 - ox) / 2) + 1), ny = Math.min(NY, (int) ((s.h - 5 - oy) / 2) + 1);
        cx = Math.min(cx, nx - 1);
        cy = Math.min(cy, ny - 1);
        float[] last = cost[T];
        for (int i = 0; i < nx; i++) for (int j = 0; j < ny; j++) {
            last[i * NY + j] = 3 * home(ox + i * 2, oy + j * 2, s.h);
        }
        for (int t = T - 1; t >= 1; t--) {
            float[] a = cost[t], b = cost[t + 1];
            for (int i = 0; i < nx; i++) for (int j = 0; j < ny; j++) {
                float best = b[i * NY + j];
                float px = ox + i * 2, py = oy + j * 2;
                for (int m = 1; m < 9; m++) {
                    int p = i + DX[m], q = j + DY[m];
                    if (p < 0 || q < 0 || p >= nx || q >= ny) continue;
                    best = Math.min(best, b[p * NY + q] + .03f);
                }
                a[i * NY + j] = best + pain(px, py, ms + t * 33.3f, now) + home(px, py, s.h);
            }
        }
        // первый ход держим хотя бы три кадра; сменить стрелку стоит кадра: телефон сначала отпускает старую
        int go = 0;
        float low = 1e9f;
        for (int m = 0; m < 9; m++) {
            boolean same = KEY[m] == (held & 15);
            int p = cx, q = cy, t = 1;
            float c = same ? 0 : .2f;
            if (!same && held != 0) c += pain(ox + p * 2, oy + q * 2, ms + t++ * 33.3f, now);
            for (int e = 0; e < 3; e++) {
                p = Math.max(0, Math.min(nx - 1, p + DX[m]));
                q = Math.max(0, Math.min(ny - 1, q + DY[m]));
                if (e < 2) c += pain(ox + p * 2, oy + q * 2, ms + t++ * 33.3f, now);
            }
            c += cost[t][p * NY + q];
            if (c < low) {
                low = c;
                go = m;
            }
        }
        danger = low;
        return KEY[go];
    }

    /** Ждём у столба, чтобы успеть перебежать на другую дорожку, и подальше от верха и низа. */
    private static float home(float x, float y, int h) {
        float side = Math.min(Math.min(Math.abs(x - 32), Math.abs(x - 49)), Math.min(Math.abs(x - 86), Math.abs(x - 104)));
        return side * .04f + Math.abs(y - h / 2f) * .008f;
    }

    float aim() { return aimX; }

    float danger;
}
