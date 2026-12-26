package com.leon.sansbot;

import java.util.*;

/** Мини-бой для проверки: рисует атаки в картинку 1600x720 и считает попадания. Физика независима от планировщика. */
public class Sim {
    static final int W = 1600, H = 720;
    static class Ob { float x, y, w, h, vx, vy; int col; float from = 0, to = 99; float rise; boolean wld, plat, harmless, over, ring; float y0; float ex, ey; float[] line; }
    static final int WH = 0xFFFFFF, CY = 0x00A2E8, OR = 0xFF9A22, GR = 0x00B000;

    byte[] px = new byte[W * H * 4];
    // рамка в игровых пикселях
    float bw, bh, bx, by;
    List<Ob> obs = new ArrayList<>();
    boolean blue; int grav = 0;
    float x, y, v; boolean ground, jumpHeld; int dashN = 0, dashX, dashY; boolean dashUsed; int dashesDone;
    float walk = 4, gscale = 1, jump = 6, cut = 0.5f; // пикс за 1/30 c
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
        float bx0 = bx, by0 = by;
        if (stage == 2 || stage == 4 || stage == 5) for (float f : shots) if (t > f && t < f + .2f) { int q = (int) (t * 30); bx += q % 2 * 14 - 7; by += (q / 2 % 2) * 12 - 6; }
        for (int i = 0; i < 4; i++) rect(33 + i * 155, 432, 143 + i * 155, 434, 0xF28334);
        rect(280, 105, 340, 180, 0xDB232B);
        rect(bx - 5, by - 5, bx + bw + 5, by + bh + 5, WH);
        rect(bx, by, bx + bw, by + bh, 0);
        rect(33, 60, 52, 210, 0x800000);
        for (Ob o : obs) if (t >= o.from && t < o.to) {
            if (o.ring) { if (o.x > -14 && o.x < bw) { Ob q = new Ob(); q.x = o.x; q.y = o.y; q.w = 14; q.h = 12; q.col = WH; clip(q); q.x += 5; q.y += 5; q.w = q.h = 3; q.col = 0; clip(q); } }
            else if (o.plat && (o.vx == -120 || o.wld)) { for (int q = 0; q < 3; q++) rect(bx + o.x, by + o.y + new float[]{0, 4, 10}[q], bx + o.x + o.w, by + o.y + new float[]{1, 5, 11}[q], q == 0 ? 0x266626 : WH); }
            else if (o.plat) { Ob q = new Ob(); q.x = o.x; q.w = o.w; q.y = o.y; q.h = 3; q.col = GR; clip(q); q.y += 5; q.h = 4; q.col = WH; clip(q); }
            else if (o.line != null) rect(bx + o.x, by + o.y, bx + o.x + o.line[0], by + o.y + o.line[1], o.col);
            else if (o.harmless) { float in = Math.max(0, 1 - (t - o.from) / .45f); float X = bx + o.x + o.ex * in * in, Y = by + o.y + o.ey * in * in; if (o.w == 86) rect(X, Y, X + o.w, Y + o.h, o.col); else for (int q = 0; q < 16; q++) { float c1 = (q + .5f) / 8 - 1, hw = (float) Math.sqrt(1 - c1 * c1) * (q % 2 == 0 ? .5f : .42f); rect(X + o.w * (.5f - hw), Y + o.h * q / 16, X + o.w * (.5f + hw), Y + o.h * (q + 1) / 16, o.col); }
                rect(X + o.w * .2f, Y + o.h * .25f, X + o.w * .4f, Y + o.h * .5f, 0); rect(X + o.w * .6f, Y + o.h * .25f, X + o.w * .8f, Y + o.h * .5f, 0); }
            else if (!o.over) clip(o);
        }
        for (int q = -1; q <= 1; q++) { float m = 320 + q * 196; rect(m - 23, 399, m + 23, 406, 0xFF0000); rect(m - 23, 399, m - 23 + Math.max(0, 46 - hits * 4), 406, 0xFFFF00); }
        int c = dashN > 0 ? 0xFFFFFF : blue ? 0x003CFF : 0xFF0000;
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
        bx = bx0; by = by0;
        Frame f = new Frame();
        f.data = px.clone(); f.w = W; f.h = H; f.rowStride = W * 4; f.pixelStride = 4;
        return f;
    }

    float armT = -9; boolean dashEnd; boolean zHeld; static final float PL = 5;
    int hits; float hitT; static StringBuilder where;
    void tick(float t, int k) { // 30 раз в секунду
        while (!evs.isEmpty() && evs.get(0).t <= t) { Ev e = evs.remove(0); blue = e.blue; grav = e.grav; v = blue ? stage == 4 ? -36 : -12 : 0; ground = false; dashN = 0; }
        float dt = 1f, ox = x, oy = y;
        for (Ob o : obs) if (t >= o.from && !o.wld) { o.x += o.vx / 30; o.y += o.vy / 30; }
        if (world != null) moveWorld(t); if (stage != 0 && stage != 4) moveStage(t);
        int lx = ((k & 2) != 0 ? 1 : 0) - ((k & 1) != 0 ? 1 : 0), ly = ((k & 8) != 0 ? 1 : 0) - ((k & 4) != 0 ? 1 : 0);
        if (!blue) { x += lx * walk * dt; y += ly * walk * dt; }
        else {
            // оси: s - вдоль пола, n - от пола
            boolean side = grav == 1 || grav == 3;
            int s = side ? ly : lx;
            boolean up = (k & new int[]{4, 2, 8, 1}[grav]) != 0;
            float[] n = {side ? 0 : 0};
            boolean z = (k & 16) != 0;
            for (Ob o : obs) if (o.ring) { if (t >= o.from && Math.abs(x - o.x - 7) < 15 && Math.abs(y - o.y - 6) < 15) { dashUsed = false; } }
            if ((k & 15) != 0 && !z) armT = t;
            boolean late = t - armT < .06f, out = up && s == 0, hopUp = ground && out;
            if (z && !zHeld && (!side || out) && !dashUsed && dashN == 0 && (lx != 0 || ly != 0) && !late && !hopUp) { dashN = 8; dashX = out ? 0 : lx; dashY = out ? -1 : ly; dashUsed = true; dashesDone++; }
            zHeld = z;
            float mv = s * walk * dt;
            if (dashN > 0) { dashN--; boolean go = dashN < 6; float q = dashX != 0 && dashY != 0 ? 13.6f : 14; mv = go ? dashX * q : 0; v = go ? -dashY * (dashX != 0 ? 10.7f : 12.4f) : 0; dashEnd = dashN == 0; }
            else {
                if (up && !jumpHeld && ground) v = jump;
                else if (!ground || v != 0) {
                    if (!up && v > cut) v = cut;
                    v -= (v > 3 ? 0.2f : v > 1 ? 0.5f : v > -0.5f ? 0.2f : v > -4.8f ? 0.4f : v > -8 ? 0.2f : 0) * dt * gscale;
                }
                if (ground && v == 0) v = -0.2f;
            }
            jumpHeld = up;
            float d = v * dt;
            if (dashEnd) { v = 0.6f; dashEnd = false; }
            ground = false;
            if (side) { y += mv; x += grav == 1 ? d : -d; } else { x += mv; y += grav == 2 ? d : -d; }
            if (grav == 0) for (Ob o : obs) if (o.plat && t >= o.from && x > o.x - 1 && x < o.x + o.w + 1 && v <= 0 && oy + PL <= o.y + 1 + o.rise && y + PL >= o.y) { y = o.y - PL; v = 0; ground = true; x += o.vx / 30; }
            float lo = grav == 2 && bw < 200 ? 6 : 8, hx = bw - 8, hy = bh - 8;
            if (grav == 0 && y >= hy || grav == 2 && y <= lo || grav == 1 && x <= lo || grav == 3 && x >= hx) { v = 0; ground = true; }
            if (v > 0 && (grav == 0 && y <= lo || grav == 2 && y >= hy || grav == 1 && x >= hx || grav == 3 && x <= lo)) v = 0;
        }
        if (ground) dashUsed = false;
        x = Math.max(8, Math.min(bw - 8, x)); y = Math.max(blue && grav == 2 && bw < 200 ? 6 : 8, Math.min(bh - 8, y));
        boolean moved = Math.abs(x - ox) + Math.abs(y - oy) > 0.05f;
        for (Ob o : obs) {
            if (o.plat || o.ring || o.harmless || t < o.from || t >= o.to) continue;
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
            "синее вбок: гравитация вправо", "синее вверх: гравитация вверх", "платформы над костями", "красное: голубые/оранжевые лучи", "красное: встречные стены + бластеры", "ТВОЯ АТАКА, как в записи: 180", "то же медленнее, 138", "то же вверх ногами, 180", "ВСТУПЛЕНИЕ целиком, по записи", "ТРЕТЬЯ АТАКА, по записи", "ПЛАТФОРМЫ, по записи", "ПЛАТФОРМЫ В ЛЕСУ, по записи", "ПУШКИ ПО БОКАМ, по записи", "БАШНЯ, по записи", "БРОСКИ О СТЕНЫ, по записи", "КОСТИ НА ПОТОЛКЕ, по записи", "СТОЛБЫ И ПУШКА, по записи"};
    static class Ev { float t; int grav; boolean blue; }
    List<Ev> evs = new ArrayList<>();
    void ev(float t, boolean b, int g) { Ev e = new Ev(); e.t = t; e.blue = b; e.grav = g; evs.add(e); }
    void blaster(float t, float fire, float len, float x, float y, float w, float h, float ex, float ey, float lx, float ly, float lw, float lh) {
        Ob b = add(x, y, w, h, 0, 0, WH); b.harmless = true; b.from = t; b.to = t + fire + len; b.ex = ex; b.ey = ey;
        Ob l = add(lx, ly, lw, lh, 0, 0, 0xF0F0F0); l.over = true; l.from = t + fire; l.to = t + fire + len;
    }

    void setup(int a, Random r) {
        hitT = -9; hits = 0; dur = 8;
        if (a >= 9 && a <= 11) dur = 5.4f;
        switch (a) {
            case 14: low(r); break;
            case 15: high(r); break;
            case 16: stage(2, r); break;
            case 17: stage(3, r); break;
            case 18: walls(r); break;
            case 19: box(362, 128); blue = true; grav = 2; x = 177; y = 95; stage = 6; dur = 9.8f; break;
            case 20: box(270, 128); x = 131; y = 61; stage = 5; dur = 1.38f + 1.145f * 7 + .5f; break;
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
                for (int i = 0; i < 6; i++) for (int d = -1; d <= 1; d += 2) { float st = 121 - d * (121 + 20 + i * 117 + sp * .8f);
                    float t0 = inv ? 0 : 112, t1 = inv ? 18 : 130, b0 = inv ? 40 : 0, b1 = inv ? 130 : 90;
                    add(st - 5, t0, 10, t1 - t0, d * sp, 0, WH); add(st - 5, b0, 10, b1 - b0, d * sp, 0, WH); } } break;
            case 12: { box(175, 173); dur = 16.5f;
                Ob bub = add(235, -145, 86, 108, 0, 0, WH); bub.harmless = true; bub.from = .3f; bub.to = 1.4f;
                blaster(1.2f, .75f, .5f, 65, -90, 44, 57, 0, -150, 75, 0, 25, 175); blaster(1.2f, .75f, .5f, -90, 65, 57, 44, -150, 0, 0, 75, 174, 25);
                blaster(2.4f, .75f, .5f, -5, -90, 44, 57, 0, -150, 0, 0, 38, 175); blaster(2.4f, .75f, .5f, 135, 200, 44, 57, 0, 150, 136, 0, 38, 175);
                blaster(2.4f, .75f, .5f, -90, -5, 57, 44, -150, 0, 0, 0, 174, 38); blaster(2.4f, .75f, .5f, 200, 135, 57, 44, 150, 0, 0, 137, 174, 38);
                ev(3.9f, true, 3); ev(4.4f, true, 2);
                // волна и коридор - по записи настоящего боя
                float W0 = 5.65f; Ob cy = add(-10, 0, 10, 175, 240, 0, CY); cy.from = W0 - .45f;
                int[] hump = {15, 18, 21, 24, 27, 30, 33, 35, 36, 38, 38, 36, 35, 33, 30, 27, 24, 21, 18, 15};
                for (int i = 0; i < hump.length; i++) { Ob o = add(-10 - i * 12, 0, 10, hump[i] * 2 + 2, 240, 0, WH); o.from = W0; }
                ev(7.6f, false, 0);
                blaster(7.7f, .75f, .5f, 246, 125, 100, 80, 200, 0, 0, 118, 174, 57);
                int[][] gap = {{26, 61}, {19, 54}, {12, 47}, {6, 40}, {1, 36}, {-1, 32}, {-1, 31}, {-1, 31}, {-1, 34}, {3, 38}, {9, 43}, {15, 50}, {23, 57}, {30, 65}, {38, 72}, {44, 79}, {50, 84}, {54, 90}, {56, 90}, {57, 90}, {55, 90}, {52, 90}, {47, 82}, {41, 76}, {33, 69}};
                for (int i = 0; i < gap.length; i++) { Ob o; if (gap[i][0] >= 0) { o = add(174 + i * 24, 0, 10, gap[i][0] * 2 + 2, -240, 0, WH); o.from = 9; } if (gap[i][1] < 86) { o = add(174 + i * 24, gap[i][1] * 2, 10, 90, -240, 0, WH); o.from = 9; } }
                blaster(12.7f, .95f, .7f, -230, -12, 220, 200, -250, 0, 0, 14, 174, 146); blaster(12.7f, .95f, .7f, 184, -12, 220, 200, 250, 0, 0, 14, 174, 146);
                } break;
            case 13: { box(362, 128); dur = 12.2f; x = 280; y = 48; blue = true;
                ev(.2f, true, 3); ev(3.1f, true, 1); ev(5.7f, true, 0);
                for (int g = 0; g < 2; g++) { float t = g == 0 ? .9f : 3.75f; Ob q = add(g == 0 ? 0 : 292, 0, 70, 128, 0, 0, WH); q.from = g == 0 ? .1f : 3.4f; q.to = g == 0 ? 3.05f : 5.65f;
                    for (int i = 0; i < 2; i++) { Ob o = add(g == 0 ? 268 : 0, 120, 94, 10, 0, -240, CY); o.from = t + .8f * i; o = add(g == 0 ? 346 : 0, 120, 16, 10, 0, -240, WH); o.from = t + .8f * i + .4f; } }
                Ob q = add(0, 0, 70, 128, 0, 0, WH); q.from = 6.9f; q = add(292, 0, 70, 128, 0, 0, WH); q.from = 6.9f;
                for (int i = 0; i < 6; i++) { boolean r1 = i < 3; float t = 7.0f + (r1 ? .825f * i : 2.66f + .825f * (i - 3));
                    Ob o = add(r1 ? 292 : 60, 32, 10, 96, r1 ? -320 : 320, 0, CY); o.from = t; o.to = t + .75f; o = add(r1 ? 292 : 60, 112, 10, 16, r1 ? -320 : 320, 0, WH); o.from = t + .265f; o.to = t + 1.0f; } }
                break;
        }
    }
    // мир из записи: карта и скорость настоящие
    int[][] world;
    void low(Random r) { box(362, 128); dur = 11.5f; blue = true; x = 177; y = 119; world = Maps.LOW; }
    void high(Random r) { box(362, 128); dur = 7f; blue = true; x = 177; y = 119; world = Maps.HIGH; dur = 14.5f; }
    /** Броски о стену: направление случайное, время и размеры с записей. */
    void walls(Random r) {
        box(174, 172); blue = true; stage = 4; dur = .5f + 1.835f * 6 + .3f;
        for (int i = 0; i < 6; i++) {
            float S = .5f + 1.835f * i + (r.nextInt(3) - 1) / 30f, B = .5f + 1.835f * i + 1.33f; int g = r.nextInt(4);
            ev(S, true, g);
            float x0 = g == 3 ? 44 : g == 1 ? 8 : 0, x1 = g == 3 ? 168 : g == 1 ? 134 : 174, y0 = g == 0 ? 42 : g == 2 ? 4 : 0, y1 = g == 0 ? 166 : g == 2 ? 130 : 172;
            // красная рамка в один экранный пиксель
            if (g != 0) for (int q = 0; q < 4; q++) { Ob o = add(q == 1 ? x1 - .7f : x0, q == 3 ? y1 - .7f : y0, q < 2 ? .7f : x1 - x0, q < 2 ? y1 - y0 : .7f, 0, 0, 0xE02020); o.harmless = true; o.w = 86; o.line = q < 2 ? new float[]{.7f, y1 - y0} : new float[]{x1 - x0, .7f}; o.from = B - .97f; o.to = B; }
            Ob b = add(x0, y0, x1 - x0, y1 - y0, 0, 0, WH); b.from = B; b.to = B + .24f; shots[i] = B;
        }
    }
    /** Столбы костей и пушка сверху: целится в дорожку, где сердце стояло, когда она появилась. */
    float[] aims = new float[9];
    void pillars(float t) {
        for (int c = 0; c < 2; c++) for (int i = -2; i < 4; i++) { float yy = (c == 0 ? 10 - ((45.2f * t) % 36) : 12 + ((45.2f * t) % 36)) + i * 36; Ob o = add(c == 0 ? 76 : 186, yy * 2, 10, 24, 0, 0, WH); o.wld = true; }
        for (int i = 0; i < 8; i++) { float f = 1.38f + 1.145f * i; shots[i] = f;
            if (aims[i] == 0 && t >= f - 1.05f) { aims[i] = LANES ? x < 80 ? 19 : x > 192 ? 116 : 68 : 68; float c = aims[i] * 2;
                blaster(f - 1.05f, 1.05f, .33f, c - 61, -220, 122, 166, 0, -160, c - 42, 0, 84, 128); } }
    }
    static boolean LANES = true;
    static boolean FIRE = true;
    int stage; float[] shots = new float[10];
    void stage(int k, Random r) {
        stage = k; box(k == 2 ? 174 : 190, k == 2 ? 288 : 338); blue = true; y = k == 2 ? 280 : 268; dur = k == 2 ? 11 : 12.5f;
        if (k == 2) {
            // ряд случайный, кроме первого; время выстрелов и толщина луча - с записей
            dur = 12f;
            for (int i = 0; i < 10; i++) { float f = (Stage.fire(i) - 24) / 30; int q = i == 0 ? 0 : r.nextInt(3); float c = 2 * (143.5f - Stage.ROW[q]); boolean l = r.nextBoolean();
                blaster(Math.max(.1f, f - .93f), Math.min(f - .1f, .93f), .3f, l ? -210 : 220, c - 61, 164, 122, l ? -160 : 160, 0, 0, c - 42, 173, 84); shots[i] = f; } }
    }
    void moveStage(float t) {
        obs.removeIf(o -> o.wld);
        if (stage == 5) { pillars(t); return; }
        if (stage == 6) { for (float[] i : Stage.world(6, 4 + t * 30)) { float a = Math.max(0, 64 - i[3]), b = Math.min(64, 64 - i[4]); Ob o = add(i[1] * 2, bh - b * 2, 10, (b - a) * 2, 0, 0, WH); o.wld = true; } return; }
        for (float[] i : Stage.world(stage, 24 * (stage == 2 ? 1 : 0) + 18 * (stage == 3 ? 1 : 0) + t * 30)) {
            if (i[0] == Stage.ZONE) continue;
            Ob o = add(i[1] * 2, bh - i[3] * 2, (i[2] - i[1] + 1) * 2, Math.max(2, (i[3] - i[4]) * 2), i[5] * 60, 0, WH); o.wld = true; o.plat = i[0] == 4; o.rise = i[6] * 2; o.y0 = o.y;
        }
        // огоньки: змейка из пяти едет вбок и вверх вместе с башней (на глаз по снимкам)
        if (stage == 3 && FIRE) for (int g = 0; g < 2; g++) for (int i = 0; i < 5; i++) {
            float n = 18 + t * 30, u = n - 126 * (g + 1) - 24 - 5 + 5 * (float) Math.sin(i * 1.5f + n * .1f), x = (((57 + i * 10 - 2 * (n - 234)) % 92) + 92) % 92;
            if (u > -8 && u < 180) { Ob o = add(x * 2, bh - u * 2, 14, 14, 0, 0, WH); o.wld = true; o.y0 = o.y; }
        }
    }
    void moveWorld(float t) {
        int n = Math.round(t * 30);
        if (world == Maps.HIGH) { float nh = 2 * Math.max(64, Math.min(144, 64 + (n - 82) * 8)); y += nh - bh; bh = nh; by = 390 - bh; }
        obs.clear();
        for (float[] i : Maps.world(world, 181 - 2 * n)) {
            Ob o = add(i[1] * 2, bh - i[3] * 2, (i[2] - i[1] + 1) * 2, (i[3] - i[4]) * 2, -120, 0, WH);
            o.plat = i[0] == 4; o.ring = i[0] == Maps.RING; o.y0 = o.y;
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

    /** Как в записи настоящего боя: после нажатия короче двух кадров следующее нажатие игра не замечает. */
    static boolean LOSS = true;

    /** bot=0 - стоять, 1 - бот */
    static int[] run(int a, long seed, boolean bot, float delay, float walkK, float gK, float fps) {
        Sim s = new Sim(); s.setup(a, new Random(seed)); s.walk *= walkK; s.gscale = gK > 0 ? gK : 1; if (gK < 0) s.jump *= -gK;
        Brain b = keep != null ? keep : new Brain(); if (noScripts) b.memory.useScripts = false; b.adaptive = false; b.reset(); if (a == 18) b.launch.arm();
        TreeMap<Float, Integer> q = new TreeMap<>();
        int keys = 0, was = 0, last = 0; float downT = -9, upT = -9, lastLen = 9; boolean lost = false; int sent = 0; float free = 0, nextF = 0; long ns = 0; int nf = 0; Random jit = new Random(seed);
        for (int i = 0; i < s.dur * 60; i++) {
            float t = i / 60f;
            while (!q.isEmpty() && q.firstKey() <= t) keys = q.pollFirstEntry().getValue();
            if (keys != was) {
                if (keys != 0 && (keys & was) == keys) { } else if (keys != 0) lost = LOSS && last != 0 && t - upT < .07f && lastLen < .045f && last != keys;
                if (was != 0 && (keys == 0 || (keys & was) != keys)) { last = was; lastLen = t - downT; upT = t; }
                if (keys != 0 && (keys & was) != keys) downT = t;
                was = keys;
            }
            if (i % 2 == 0) s.tick(t, lost ? 0 : keys);
            if (bot && t >= nextF) {
                Frame f = s.render(t);
                long z = System.nanoTime();
                int k = b.step(f, (long) (t * 1000) + 1000);
                ns += System.nanoTime() - z; nf++;
                float at = t + delay + jit.nextFloat() * 0.02f - 0.01f;
                // телефон не умеет сменить кнопку одним жестом: сначала отпускает, потом жмёт
                // новая команда отменяет ещё не дошедшие старые
                if (!b.committed && at > free) q.tailMap(at, true).clear();
                if (!b.committed && sent != 0 && (sent & 31) != k) { q.put(at, 0); at += .025f; }
                if (!b.committed) sent = b.tap > 0 ? k & ~b.jumpKey : k;
                at = Math.max(at, free);
                // рывок телефон придерживает, пока все кнопки не побудут отпущены 70 мс; длинное нажатие отпускает на 20 мс позже
                if (b.tap > 0 && (k & 16) != 0) { float up = q.isEmpty() ? (keys == 0 ? upT : t) : q.lastKey(); at = Math.max(at, up + .07f); }
                if (b.tap > 0) { q.put(at, k); free = at + b.tap / 1000f + ((k & 16) == 0 && b.tap > 200 ? .02f : 0); q.put(free, k & ~b.jumpKey); free += .001f; }
                else if (!b.committed) q.put(at, k);
                nextF = t + 1 / fps;
                if (a == dbgA && seed == dbgS) System.out.printf("t=%.2f x=%.0f y=%.0f v=%.1f g=%b keys=%d hits=%d %s dang=%.0f walk=%.2f lat=%.3f miss=%.2f tap=%d %s%n", t, s.x, s.y, s.v, s.ground, k, s.hits, b.status, b.planner.danger, b.ph.walk, b.latency, b.memory.miss, b.tap, near(b) + (s.world != null ? String.format(" off%.0f/%d V%.0f", b.maps.off(), 181 - 2 * Math.round(t * 30), b.planner.vNow) : "") + " ДЭШ" + s.dashesDone + (s.dashUsed ? "-" : "+"));
            }
        }
        return new int[]{s.hits, nf == 0 ? 0 : (int) (ns / nf / 1000), Math.round(b.ph.jump * 100)};
    }
    static String near(Brain b) { String o = "clk" + Math.round(b.memory.clock()) + " hop" + b.planner.hop + " MEM"; if (b.memory.knows()) for (int[] c : b.memory.ahead(0)) o += " " + c[1] + ".." + c[2]; o += " SEE"; for (Comp c : b.scene.comps) if (!b.scene.platforms || c.type == 4 || c.h() > 16) o += " " + (c.type == 4 ? "P" : "") + c.x0 + ".." + c.x1 + "/" + c.y0 + "-" + c.y1 + "@" + Math.round(c.vx); return o; }
    static Brain keep; static boolean noScripts;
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
