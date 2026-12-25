package com.leon.sansbot;

import java.util.*;

/** Мини-бой для проверки: рисует атаки в картинку 1600x720 и считает попадания. Физика независима от планировщика. */
public class Sim {
    static final int W = 1600, H = 720;
    static class Ob { float x, y, w, h, vx, vy; int col; float from = 0, to = 99; boolean plat, harmless, over; float ex, ey; }
    static final int WH = 0xFFFFFF, CY = 0x00A2E8, OR = 0xFF9A22, GR = 0x00B000;

    byte[] px = new byte[W * H * 4];
    // рамка в игровых пикселях
    float bw, bh, bx, by;
    List<Ob> obs = new ArrayList<>();
    boolean blue; int grav = 0;
    float x, y, v; boolean ground, jumpHeld; float dashT = 0, dashCd = 0; int dashDir;
    float walk = 4, gscale = 1, jump = 6, cut = 0.5f * 1.0f; // пикс за 1/30 c
    float dur;

    void rect(float x0, float y0, float x1, float y1, int c) { // игровые координаты экрана 640x480
        int a = Math.max(0, Math.round(357 + x0 * 1.5f)), b = Math.min(W, Math.round(357 + x1 * 1.5f));
        int p = Math.max(0, Math.round(y0 * 1.5f)), q = Math.min(H, Math.round(y1 * 1.5f));
        for (int j = p; j < q; j++) for (int i = a; i < b; i++) {
            int o = (j * W + i) * 4;
            px[o] = (byte) (c >> 16); px[o + 1] = (byte) (c >> 8); px[o + 2] = (byte) c; px[o + 3] = -1;
        }
    }
    void clip(Ob o) {
        rect(bx + Math.max(0, o.x), by + Math.max(0, o.y), bx + Math.min(bw, o.x + o.w), by + Math.min(bh, o.y + o.h), o.col);
    }
    static final String[] HEART = {"0110110", "1111111", "1111111", "1111111", "0111110", "0011100", "0001000"};

    Frame render(float t) {
        Arrays.fill(px, (byte) 0);
        rect(bx - 5, by - 5, bx + bw + 5, by + bh + 5, WH);
        rect(bx, by, bx + bw, by + bh, 0);
        for (int i = 0; i < 4; i++) rect(33 + i * 155, 432, 143 + i * 155, 434, 0xF28334);
        rect(280, 105, 340, 180, 0xDB232B);
        rect(33, 60, 52, 210, 0x800000);
        for (Ob o : obs) if (t >= o.from && t < o.to) {
            if (o.plat) { Ob q = new Ob(); q.x = o.x; q.w = o.w; q.y = o.y; q.h = 3; q.col = GR; clip(q); q.y += 5; q.h = 4; q.col = WH; clip(q); }
            else if (o.harmless) { float in = Math.max(0, 1 - (t - o.from) / .45f); float X = bx + o.x + o.ex * in * in, Y = by + o.y + o.ey * in * in; if (o.w == 86) rect(X, Y, X + o.w, Y + o.h, o.col); else for (int q = 0; q < 16; q++) { float c1 = (q + .5f) / 8 - 1, hw = (float) Math.sqrt(1 - c1 * c1) * (q % 2 == 0 ? .5f : .42f); rect(X + o.w * (.5f - hw), Y + o.h * q / 16, X + o.w * (.5f + hw), Y + o.h * (q + 1) / 16, o.col); }
                rect(X + o.w * .2f, Y + o.h * .25f, X + o.w * .4f, Y + o.h * .5f, 0); rect(X + o.w * .6f, Y + o.h * .25f, X + o.w * .8f, Y + o.h * .5f, 0); }
            else if (!o.over) clip(o);
        }
        for (int q = -1; q <= 1; q++) { float m = 320 + q * 196; rect(m - 23, 399, m + 23, 406, 0xFF0000); rect(m - 23, 399, m - 23 + Math.max(0, 46 - hits * 4), 406, 0xFFFF00); }
        int c = blue ? 0x003CFF : 0xFF0000;
        for (int j = 0; j < 7; j++) for (int i = 0; i < 7; i++) {
            int a = i, b = j;
            if (grav == 1) { a = j; b = 6 - i; } // кончик влево
            if (grav == 2) { b = 6 - j; }
            if (grav == 3) { a = 6 - j; b = i; a = 6 - a; }
            char ch = grav == 1 ? HEART[6 - i].charAt(j) : grav == 2 ? HEART[6 - j].charAt(i) : grav == 3 ? HEART[i].charAt(j) : HEART[j].charAt(i);
            if (ch == '1') { float s = 16 / 7f; rect(bx + x - 8 + i * s, by + y - 8 + j * s, bx + x - 8 + (i + 1) * s, by + y - 8 + (j + 1) * s, c); }
        }
        // обводка сердца и цифра урона поверх рамки, как в игре
        for (int q = 0; q < 60; q++) { float an = q * 6.2832f / 60, ox = bx + x + 25 * (float) Math.cos(an), oy = by + y + 25 * (float) Math.sin(an); rect(ox, oy, ox + 1.4f, oy + 1.4f, blue ? 0x70C8FF : 0xF0D0D0); }
        if (t - hitT < 1.2f) { rect(bx + bw / 2, by + bh - 4, bx + bw / 2 + 18, by + bh + 30, 0xF070F0); }
        for (Ob o : obs) if (o.over && t >= o.from && t < o.to) clip(o);
        Frame f = new Frame();
        f.data = px.clone(); f.w = W; f.h = H; f.rowStride = W * 4; f.pixelStride = 4;
        return f;
    }

    int hits; float hitT; static StringBuilder where;
    void tick(float t, int k) { // 30 раз в секунду
        while (!evs.isEmpty() && evs.get(0).t <= t) { Ev e = evs.remove(0); blue = e.blue; grav = e.grav; v = blue ? -12 : 0; ground = false; }
        float dt = 1f, ox = x, oy = y;
        for (Ob o : obs) if (t >= o.from) { o.x += o.vx / 30; o.y += o.vy / 30; }
        int lx = ((k & 2) != 0 ? 1 : 0) - ((k & 1) != 0 ? 1 : 0), ly = ((k & 8) != 0 ? 1 : 0) - ((k & 4) != 0 ? 1 : 0);
        if (!blue) { x += lx * walk * dt; y += ly * walk * dt; }
        else {
            // оси: s - вдоль пола, n - от пола
            boolean side = grav == 1 || grav == 3;
            int s = side ? ly : lx;
            boolean up = (k & new int[]{4, 2, 8, 1}[grav]) != 0;
            float[] n = {side ? 0 : 0};
            dashCd -= 1 / 30f;
            if ((k & 16) != 0 && s != 0 && dashCd <= 0 && dashT <= 0) { dashT = 5 / 30f; dashDir = s; dashCd = 0.8f; }
            float mv = s * walk * dt;
            if (dashT > 0) { dashT -= 1 / 30f; mv = dashDir * 10 * dt; v = 0; }
            else {
                if (up && !jumpHeld && ground) v = jump;
                else if (!ground || v != 0) {
                    if (!up && v > cut) v = cut;
                    v -= (v > 4 ? 0.2f : v > 1 ? 0.5f : v > -0.5f ? 0.2f : v > -8 ? 0.6f : 0) * dt * gscale;
                }
                if (ground && v == 0) v = -0.2f;
            }
            jumpHeld = up;
            float d = v * dt;
            ground = false;
            if (side) { y += mv; x += grav == 1 ? d : -d; } else { x += mv; y += grav == 2 ? d : -d; }
            if (grav == 0) for (Ob o : obs) if (o.plat && t >= o.from && x > o.x - 4 && x < o.x + o.w + 4 && v <= 0 && oy + 8 <= o.y + 3 && y + 8 >= o.y) { y = o.y - 8; v = 0; ground = true; x += o.vx / 30; }
            float lo = 8, hx = bw - 8, hy = bh - 8;
            if (grav == 0 && y >= hy || grav == 2 && y <= lo || grav == 1 && x <= lo || grav == 3 && x >= hx) { v = 0; ground = true; }
            if (v > 0 && (grav == 0 && y <= lo || grav == 2 && y >= hy || grav == 1 && x >= hx || grav == 3 && x <= lo)) v = 0;
        }
        x = Math.max(8, Math.min(bw - 8, x)); y = Math.max(8, Math.min(bh - 8, y));
        boolean moved = Math.abs(x - ox) + Math.abs(y - oy) > 0.05f;
        for (Ob o : obs) {
            if (o.plat || o.harmless || t < o.from || t >= o.to) continue;
            if (o.col == CY && !moved || o.col == OR && moved) continue;
            if (x + 5 > o.x && x - 5 < o.x + o.w && y + 5 > o.y && y - 5 < o.y + o.h) {
                if (t - hitT > 0.5f) { hits++; hitT = t; if (where != null) where.append(String.format(" %.1f", t)); }
                break;
            }
        }
    }

    Ob add(float x, float y, float w, float h, float vx, float vy, int c) {
        Ob o = new Ob(); o.x = x; o.y = y; o.w = w; o.h = h; o.vx = vx; o.vy = vy; o.col = c; obs.add(o); return o;
    }
    void box(float w, float h) { bw = w; bh = h; bx = 320 - w / 2; by = 390 - h; x = w / 2; y = h / 2; }

    static final String[] NAMES = {"красное: ряды костей с дырками", "красное: бластеры с боков", "синее: прыжки в дырки", "синее: голубая+белая кость",
            "синее вбок: гравитация вправо", "синее вверх: гравитация вверх", "платформы над костями", "красное: голубые/оранжевые лучи", "красное: встречные стены + бластеры", "ТВОЯ АТАКА, как в записи: 180", "то же медленнее, 138", "то же вверх ногами, 180", "ВСТУПЛЕНИЕ целиком (17 с)"};
    static class Ev { float t; int grav; boolean blue; }
    List<Ev> evs = new ArrayList<>();
    void ev(float t, boolean b, int g) { Ev e = new Ev(); e.t = t; e.blue = b; e.grav = g; evs.add(e); }
    void blaster(float t, float fire, float len, float x, float y, float w, float h, float ex, float ey, float lx, float ly, float lw, float lh) {
        Ob b = add(x, y, w, h, 0, 0, WH); b.harmless = true; b.from = t; b.to = t + fire + len; b.ex = ex; b.ey = ey;
        Ob l = add(lx, ly, lw, lh, 0, 0, 0xF0F0F0); l.over = true; l.from = t + fire; l.to = t + fire + len;
    }

    void setup(int a, Random r) {
        hitT = -9; hits = 0; dur = 8;
        switch (a) {
            case 0: box(165, 140);
                for (int i = 0; i < 9; i++) { float g = 10 + r.nextInt(80); int d = r.nextBoolean() ? 1 : -1; float vx = 110 * d, st = d > 0 ? -10 - (1 + i) * 0.8f * 110 : 165 + (1 + i) * 0.8f * 110;
                    add(st, 0, 10, g, vx, 0, WH); add(st, g + 44, 10, 140, vx, 0, WH); } break;
            case 1: box(165, 140); case1(r, 0.9f); break;
            case 2: box(200, 140); blue = true;
                for (int i = 0; i < 10; i++) { float lh = 14 + r.nextInt(28), st = 200 + (1 + i) * 0.75f * 130;
                    add(st, 140 - lh, 10, lh, -130, 0, WH); add(st, 0, 10, 140 - lh - 50, -130, 0, WH); } break;
            case 3: box(200, 140); blue = true;
                for (int i = 0; i < 6; i++) { float st = 200 + (0.7f + i * 1.2f) * 130; add(st, 0, 12, 140, -130, 0, CY); add(st + 65, 118, 10, 22, -130, 0, WH); } break;
            case 4: box(165, 165); blue = true; grav = 3;
                for (int i = 0; i < 9; i++) { float lh = 14 + r.nextInt(26); add(165 - lh, -20 - (1 + i) * 0.85f * 120, lh, 10, 0, 120, WH); } break;
            case 5: box(200, 140); blue = true; grav = 2;
                for (int i = 0; i < 9; i++) { float lh = 14 + r.nextInt(26); add(-20 - (1 + i) * 0.85f * 120, 0, 10, lh, 120, 0, WH); } break;
            case 6: box(300, 140); blue = true; x = 150; 
                for (int i = 0; i < 12; i++) { Ob p = add(120 + i * 110, 95, 60, 3, -70, 0, GR); p.plat = true; }
                Ob fl = add(0, 124, 300, 16, 0, 0, WH); fl.from = 1.6f; y = 80;
                for (int i = 0; i < 4; i++) add(400 + i * 190, 0, 10, 55 , -110, 0, WH); break;
            case 7: box(165, 140);
                for (int i = 0; i < 5; i++) { float t = 1 + i * 1.4f; int c = r.nextBoolean() ? CY : OR; Ob b = add(-90, 30, 60, 60, 0, 0, c); b.harmless = true; b.from = t; b.to = t + 1.1f; Ob l = add(0, 10, 165, 120, 0, 0, c); l.from = t + 0.7f; l.to = t + 1.1f; } break;
            case 8: box(165, 140); case1(r, 1.8f);
                for (int i = 0; i < 8; i++) { float st = 165 + (1 + i) * 80; add(st, 0, 8, 45, -60, 0, WH); add(-8 - (1 + i) * 80, 95, 8, 45, 60, 0, WH); } break;
            case 9: case 10: case 11: box(242, 130); blue = true; { float sp = a == 10 ? 138 : 180; boolean inv = a == 11; if (inv) grav = 2;
                for (int i = 0; i < 12; i++) for (int d = -1; d <= 1; d += 2) { float st = 121 - d * (121 + 20 + i * 117 + sp * .8f);
                    float t0 = inv ? 0 : 112, t1 = inv ? 18 : 130, b0 = inv ? 40 : 0, b1 = inv ? 130 : 90;
                    add(st - 5, t0, 10, t1 - t0, d * sp, 0, WH); add(st - 5, b0, 10, b1 - b0, d * sp, 0, WH); } } break;
            case 12: box(174, 175); dur = 17.5f;
                Ob bub = add(235, -145, 86, 108, 0, 0, WH); bub.harmless = true; bub.from = .3f; bub.to = 1.4f;
                blaster(1.2f, .75f, .5f, 65, -90, 44, 57, 0, -150, 75, 0, 25, 175); blaster(1.2f, .75f, .5f, -90, 65, 57, 44, -150, 0, 0, 75, 174, 25);
                blaster(2.4f, .75f, .5f, -5, -90, 44, 57, 0, -150, 0, 0, 38, 175); blaster(2.4f, .75f, .5f, 135, 200, 44, 57, 0, 150, 136, 0, 38, 175);
                blaster(2.4f, .75f, .5f, -90, -5, 57, 44, -150, 0, 0, 0, 174, 38); blaster(2.4f, .75f, .5f, 200, 135, 57, 44, 150, 0, 0, 137, 174, 38);
                ev(3.9f, true, 3); ev(4.4f, true, 2);
                Ob cy = add(180, 0, 10, 175, -200, 0, CY); cy.from = 4.7f;
                for (int i = 0; i < 23; i++) { Ob o = add(178 + i * 12, 0, 10, 26 + 46 * (float) Math.sin(Math.PI * i / 22), -270, 0, WH); o.from = 5.6f; }
                ev(7.6f, false, 0);
                blaster(7.7f, .75f, .5f, 246, 125, 100, 80, 200, 0, 0, 118, 174, 57);
                for (int i = 0; i < 30; i++) { float c = 95 + 42 * (float) Math.sin(i * .28f + r.nextInt(7)*0), x0 = 180 + i * 24; Ob o = add(x0, 0, 7, c - 34, -150, 0, WH); o.from = 9; o = add(x0, c + 34, 7, 175, -150, 0, WH); o.from = 9; }
                blaster(15f, .9f, .7f, -170, 20, 150, 135, -250, 0, 0, 24, 174, 127); blaster(15f, .9f, .7f, 194, 20, 150, 135, 250, 0, 0, 24, 174, 127);
                break;
        }
    }
    void case1(Random r, float every) {
        for (float t = 1; t < 7; t += every) {
            float c = 15 + r.nextInt(110);
            Ob b, l;
            if (r.nextBoolean()) { b = add(-80, c - 22, 50, 44, 0, 0, WH); l = add(0, c - 16, 165, 32, 0, 0, WH); }
            else { b = add(c, -80, 44, 50, 0, 0, WH); b.x = c - 22; l = add(c - 16, 0, 32, 140, 0, 0, WH); }
            b.harmless = true; b.from = t; b.to = t + 1.05f; l.from = t + 0.7f; l.to = t + 1.05f;
        }
    }

    /** bot=0 - стоять, 1 - бот */
    static int[] run(int a, long seed, boolean bot, float delay, float walkK, float gK, float fps) {
        Sim s = new Sim(); s.setup(a, new Random(seed)); s.walk *= walkK; s.gscale = gK > 0 ? gK : 1; if (gK < 0) s.jump *= -gK;
        Brain b = keep != null ? keep : new Brain(); b.reset();
        TreeMap<Float, Integer> q = new TreeMap<>();
        int keys = 0; float nextF = 0; long ns = 0; int nf = 0; Random jit = new Random(seed);
        for (int i = 0; i < s.dur * 60; i++) {
            float t = i / 60f;
            while (!q.isEmpty() && q.firstKey() <= t) keys = q.pollFirstEntry().getValue();
            if (i % 2 == 0) s.tick(t, keys);
            if (bot && t >= nextF) {
                Frame f = s.render(t);
                long z = System.nanoTime();
                int k = b.step(f, (long) (t * 1000) + 1000);
                ns += System.nanoTime() - z; nf++;
                float at = t + delay + jit.nextFloat() * 0.02f - 0.01f;
                if (b.tap > 0) { q.put(at, k); q.put(at + b.tap / 1000f, k & ~b.jumpKey); }
                else if (!b.committed) q.put(at, k);
                nextF = t + 1 / fps;
                if (a == dbgA && seed == dbgS) System.out.printf("t=%.2f x=%.0f y=%.0f v=%.1f g=%b keys=%d hits=%d %s dang=%.0f walk=%.2f lat=%.3f J=%.2f tap=%d %s%n", t, s.x, s.y, s.v, s.ground, k, s.hits, b.status, b.planner.danger, b.ph.walk, b.latency, b.ph.jump, b.tap, near(b));
            }
        }
        return new int[]{s.hits, nf == 0 ? 0 : (int) (ns / nf / 1000), Math.round(b.ph.jump * 100)};
    }
    static String near(Brain b) { String o = ""; for (Comp c : b.scene.comps) o += " " + c.x0 + ".." + c.x1 + "/" + c.y0 + "-" + c.y1 + "@" + Math.round(c.vx); return o; }
    static Brain keep;
    static int dbgA = -1; static long dbgS = -1;

    public static void main(String[] x) {
        System.setOut(new java.io.PrintStream(System.out, true, java.nio.charset.StandardCharsets.UTF_8));
        int from = x.length == 3 ? Integer.parseInt(x[1]) : 0;
        if (x.length == 2) { dbgA = Integer.parseInt(x[0]); dbgS = Long.parseLong(x[1]); run(dbgA, dbgS, true, .126f, 1, 1, 30); return; }
        int N = x.length > 0 ? Integer.parseInt(x[0]) : 12;
        System.out.println("попаданий в среднем за 8 секунд: без бота | бот | бот, задержка 126мс | бот, сердце быстрее на 15% | прыжок сильнее на 15% | мс на кадр");
        for (int a = from; a < NAMES.length; a++) {
            float[] m = new float[5]; int us = 0;
            for (int i = 0; i < N; i++) {
                m[0] += run(a, i, false, 0, 1, 1, 30)[0];
                int[] z = run(a, i, true, .085f, 1, 1, 30); m[1] += z[0]; us += z[1];
                m[2] += run(a, i, true, .126f, 1, 1, 30)[0];
                m[3] += run(a, i, true, .085f, 1.15f, 1, 30)[0];
                m[4] += run(a, i, true, .085f, 1, -1.15f, 30)[0];
            }
            System.out.printf("%-38s %.1f | %.1f | %.1f | %.1f | %.1f | %.1f%n", NAMES[a], m[0] / N, m[1] / N, m[2] / N, m[3] / N, m[4] / N, us / 1000f / N);
        }
    }
}
