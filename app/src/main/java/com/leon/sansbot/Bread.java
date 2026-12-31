package com.leon.sansbot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Бой с Хлебом: зелёная рамка, красное сердце летает свободно.
 * Все координаты - в точках экрана 1600x720 (на другом экране пересчитываются), центр по x - ноль.
 */
final class Bread {
    static final int L = 1, R = 2, U = 4, D = 8;
    /** Шаг картинки в точках и шаг плана в секундах. */
    private static final int S = 2;
    static final float DT = 1f / 30;
    static final int STEPS = 32;
    /** Половина сердца: ближе к рамке оно не подходит. */
    private static final float HALF = 10;

    /** Кусок хлеба: крошка, столбик слипшихся крошек или буханка. */
    static final class Thing {
        float x0, y0, x1, y1, vx, vy;
        int n;
        int[] cells;
        /** Насколько клетки сдвинуты от места, где их сняли: пока кусок слипся с другим, ведём его по памяти. */
        float mx, my;
        int ghost;
        /** Те же клетки вдвое крупнее - для карты опасностей. */
        float[] big;
        boolean known, loaf, used;
        /** Куда упадёт буханка: 0 - никуда, L/R/U/D. */
        int lane;
        long[] ht = new long[6];
        float[] hx = new float[6], hy = new float[6], hX = new float[6], hY = new float[6];
        int hn;

        float cx() { return (x0 + x1) / 2; }
        float cy() { return (y0 + y1) / 2; }
        float w() { return x1 - x0; }
        float h() { return y1 - y0; }
    }

    // --- что видно ---
    boolean hasBox, hasSoul;
    /** Внутренность рамки. */
    float bx0, by0, bx1, by1;
    float sx, sy;
    List<Thing> things = new ArrayList<>();
    int redCells;
    /** Скорость сердца (точек в секунду) и задержка от нажатия до кадра. Бот уточняет их сам. */
    float speed = 160, latency = 0.035f;
    float danger;
    String status = "жду атаку";
    int keys;
    long lookNs, planNs;

    private float u, mid;
    private long boxAt = -100000, soulAt = -100000;
    private int vw, vh;
    private float ox, oy;
    private byte[] g = new byte[0];
    private int[] stack = new int[0];
    private List<Thing> old = new ArrayList<>();
    private long oldAt;
    private int lastW, lastH;
    private float lastX, lastY;
    /** Обычная скорость крошек - для тех, что только появились. */
    private float usual = 320;

    private static final int NONE = 0, LIT = 1, RED = 2, SOUL = 3, SEEN = 4;

    void reset() {
        boxAt = soulAt = -100000;
        things = new ArrayList<>();
        old = new ArrayList<>();
        hasBox = hasSoul = false;
        hn = 0;
        on = 0;
        tick = 0;
        past = 0;
        hub = false;
        keys = 0;
        status = "жду атаку";
    }

    // ------------------------------------------------------------------ глаза

    private int px(Frame f, float x, float y) { return f.get(mid + x * u, y * u); }

    private static boolean green(int c) {
        int r = c >> 16 & 255, gr = c >> 8 & 255, b = c & 255;
        return gr > 130 && r < 90 && b < 90;
    }

    static int classify(int c) {
        int r = c >> 16 & 255, gr = c >> 8 & 255, b = c & 255;
        int m = Math.max(r, Math.max(gr, b));
        if (r > 150 && gr < 60 && b < 60) return SOUL;
        if (r > 48 && r < 140 && gr < r * 0.3f && b < r * 0.3f) return RED;
        if (m < 100 || green(c)) return NONE;
        // обводка вокруг сердца чисто-белая, у хлеба всегда есть желтизна
        if (m - Math.min(r, Math.min(gr, b)) < 9 && m > 110) return NONE;
        return LIT;
    }

    /** Зелёная рамка: две одинаковые горизонтальные линии. Крошки рисуются поверх, поэтому прощаем дырки. */
    private boolean findBox(Frame f) {
        List<float[]> runs = new ArrayList<>();
        for (int y = 60; y < 480; y += S) {
            float st = 1e9f, last = 0;
            int n = 0;
            for (int x = -400; x <= 440; x += S) {
                if (x < 400 && green(px(f, x, y))) {
                    if (n == 0) st = x;
                    last = x;
                    n++;
                } else if (n > 0 && (x - last > 90 || x >= 440)) {
                    if (last - st > 50 && n * S > (last - st) * 0.35f) runs.add(new float[]{st, last, y});
                    n = 0;
                }
            }
        }
        float best = 0;
        for (float[] a : runs)
            for (float[] b : runs) {
                if (b[2] - a[2] < 50 || Math.abs(a[0] - b[0]) > 4 || Math.abs(a[1] - b[1]) > 4) continue;
                float area = (b[2] - a[2]) * (a[1] - a[0]);
                if (area <= best) continue;
                best = area;
                bx0 = a[0] + 5;
                bx1 = a[1] - 3;
                by0 = a[2] + 5;
                by1 = b[2] - 3;
            }
        return best > 0;
    }

    /** Рамка на прежнем месте? Достаточно увидеть кусочки её линий. */
    private boolean sameBox(Frame f) {
        int n = 0, all = 0;
        for (float x = bx0; x < bx1; x += 6) {
            all += 2;
            if (green(px(f, x, by0 - 3.5f))) n++;
            if (green(px(f, x, by1 + 2.5f))) n++;
        }
        for (float y = by0; y < by1; y += 6) {
            all += 2;
            if (green(px(f, bx0 - 3.5f, y))) n++;
            if (green(px(f, bx1 + 2.5f, y))) n++;
        }
        return n > all * 0.45f;
    }

    void look(Frame f, long now) {
        u = f.h / 720f;
        mid = f.w / 2f;
        hasSoul = false;
        if (now - boxAt < 600 && sameBox(f) || findBox(f)) boxAt = now;
        hasBox = now - boxAt < 500;
        if (!hasBox) return;

        ox = bx0 - 118;
        oy = Math.max(44, by0 - 132);
        vw = (int) ((bx1 + 64 - ox) / S);
        vh = (int) ((by1 + 88 - oy) / S);
        int n = vw * vh;
        if (g.length != n) {
            g = new byte[n];
            stack = new int[n];
        }
        if (vw != lastW || vh != lastH || ox != lastX || oy != lastY) old = new ArrayList<>();
        lastW = vw;
        lastH = vh;
        lastX = ox;
        lastY = oy;
        redCells = 0;
        int cnt = 0, sax = 9999, sbx = -1, say = 9999, sby = -1;
        for (int j = 0; j < vh; j++)
            for (int i = 0; i < vw; i++) {
                float x = ox + (i + .5f) * S, y = oy + (j + .5f) * S;
                int c = classify(px(f, x, y));
                boolean in = x > bx0 - 2 && x < bx1 + 2 && y > by0 - 2 && y < by1 + 2;
                if (!in && c != LIT) c = NONE;
                if (c == RED) redCells++;
                if (c == SOUL) {
                    cnt++;
                    sax = Math.min(sax, i);
                    sbx = Math.max(sbx, i);
                    say = Math.min(say, j);
                    sby = Math.max(sby, j);
                }
                g[j * vw + i] = (byte) c;
            }
        // сердце видно целиком - верим; частично закрыто крошкой - ведём по нажатиям
        if (cnt > 55 && (sbx - sax) * S <= 28 && (sby - say) * S <= 28 && (sbx - sax) * S >= 14 && (sby - say) * S >= 13) {
            hasSoul = true;
            sx = ox + (sax + sbx + 1) * S / 2f;
            sy = oy + (say + sby + 1) * S / 2f;
            soulAt = now;
        }
        // Экран снимается чаще, чем рисует игра: тот же самый кадр второй раз ничего нового не скажет, а скорости собьёт.
        long sig = 1;
        for (int i = 0; i < n; i++) sig = sig * 31 + g[i];
        same = sig == lastSig && now - lastAt < 28;
        if (same) return;
        lastSig = sig;
        // Часы игры: один новый кадр - один шаг в 1/30 секунды, даже если телефон снял его раньше или позже.
        long gap = now - lastAt;
        tick += gap < 75 || gap > 3000 ? 33 : Math.round(gap / 33.3f) * 33L;
        lastAt = now;
        if (now - soulAt < 300) eraseRing();
        // тёмный край сердца похож на красную зону
        for (int j = 0; j < vh && redCells > 0 && redCells < 60; j++)
            for (int i = 0; i < vw; i++) if (g[j * vw + i] == RED) g[j * vw + i] = NONE;

        things = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (g[i] != LIT) continue;
            Thing t = fill(i);
            if (t.n >= 14) things.add(t);
        }
        swirl();
        track(tick);
    }

    private boolean same;
    private long lastSig, lastAt, tick;

    /** Обводка вокруг сердца тонкая, а крошки толстые: стираем рядом с сердцем всё, что тоньше трёх клеток. */
    private void eraseRing() {
        int cx = (int) ((sx - ox) / S), cy = (int) ((sy - oy) / S), r = 21;
        int x0 = Math.max(1, cx - r), x1 = Math.min(vw - 2, cx + r), y0 = Math.max(1, cy - r), y1 = Math.min(vh - 2, cy + r);
        List<Integer> kill = new ArrayList<>();
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++) {
                if (g[y * vw + x] != LIT) continue;
                int m = 0;
                for (int e = -1; e <= 1; e++) for (int q = -1; q <= 1; q++) if (g[(y + e) * vw + x + q] == LIT) m++;
                if (m < 5) kill.add(y * vw + x);
            }
        for (int i : kill) g[i] = NONE;
    }

    // ------------------------------------------------------------------ спираль

    /** Сверху над рамкой вертится клубок и пускает крошки лучами во все стороны. */
    boolean hub;
    float hubY, hubSpeed, hubTurn, hubFit;
    private static final int PAST = 5;
    private final byte[][] pm = new byte[PAST][0];
    private final long[] pt = new long[PAST];
    private int past;
    /** Крошки спирали: x, y, и клетки каждой. */
    private final List<float[]> grains = new ArrayList<>();

    private boolean lit(byte[] m, float x, float y) {
        int i = (int) Math.floor((x - ox) / S), j = (int) Math.floor((y - oy) / S);
        return i >= 0 && j >= 0 && i < vw && j < vh && m[j * vw + i] == SEEN;
    }

    private void swirl() {
        byte[] m = pm[past % PAST];
        if (m.length != g.length) m = pm[past % PAST] = new byte[g.length];
        System.arraycopy(g, 0, m, 0, g.length);
        pt[past % PAST] = tick;
        past++;
        boolean was = hub;
        hub = false;
        grains.clear();
        if (redCells >= 60) return;
        float cx = (bx0 + bx1) / 2;
        // клубок: сплошное пятно по центру высоко над рамкой
        float best = 0, found = hubY;
        // нашли однажды - дальше ищем только рядом: лучи тоже бывают толстыми
        for (float y = was ? hubY - 4 : oy + 14; y < (was ? hubY + 5 : by0 - 40); y += was ? 2 : 4) {
            int c = 0, all = 0;
            for (float b = -13; b <= 13; b += 3) for (float a = -13; a <= 13; a += 3) {
                all++;
                if (lit(g, cx + a, y + b)) c++;
            }
            if (c > best * all) {
                best = c / (float) all;
                found = y;
            }
        }
        if (best < (was ? 0.4f : 0.6f)) return;
        if (!was) hubY = found;
        List<float[]> pts = new ArrayList<>();
        int up = 0;
        for (int i = 0; i < g.length; i++) {
            if (g[i] != SEEN) continue;
            float x = ox + (i % vw + .5f) * S - cx, y = oy + (i / vw + .5f) * S - hubY;
            float r = (float) Math.hypot(x, y);
            if (r < 45) continue;
            if ((i % vw + i / vw) % 2 == 0) pts.add(new float[]{x, y, r});
            if (Math.abs(y) > 30 && y + hubY < by0 - 6) up++;
        }
        // буханка перед падением тоже висит по центру, но вокруг неё пусто
        if (pts.size() < 60 || up < 25) return;
        if (past >= 3) {
            float top = 0, sp = hubSpeed, tu = 0;
            for (int q = 0; q < 2; q++)
                for (int a = q == 0 ? 6 : -30; a <= (q == 0 ? 45 : 30); a++) {
                    // скорость уже известна - проверяем только соседние
                    if (was && hubFit > 0.85f && (q == (hubTurn == 0 ? 1 : 0) || Math.abs(a - (q == 0 ? hubSpeed / 10 : hubTurn / 0.12f)) > 2.5f)) continue;
                    float v = q == 0 ? a * 10 : 0, w = q == 0 ? 0 : a * 0.12f;
                    if (q == 1 && Math.abs(a) < 3) continue;
                    float hit = fit(pts, cx, hubY, v, w);
                    if (hit > top) {
                        top = hit;
                        sp = v;
                        tu = w;
                    }
                }
            // клубок стоит на месте: подправляем его высоту туда, где лучи сходятся точнее
            for (int e = -1; e <= 1; e += 2) {
                float hit = fit(pts, cx, hubY + e * 5, sp, tu);
                if (hit > top + 0.004f) {
                    hubY += e * (hit - top > 0.03f ? 4 : 1.5f);
                    break;
                }
            }
            hubFit = top;
            hubSpeed = sp;
            hubTurn = tu;
        } else {
            hubSpeed = 200;
            hubTurn = 0;
        }
        hub = true;
        split(cx);
    }

    /** Какая доля крошек была бы на своих местах несколько кадров назад, если они летят от точки (cx, cy) со скоростью v или кружатся со скоростью w. */
    private float fit(List<float[]> pts, float cx, float cy, float v, float w) {
        float hit = 0, all = 0, up = hubY - cy;
        for (int b = 1; b < Math.min(PAST, past); b++) {
            int o = (past - 1 - b) % PAST;
            if (pm[o].length != g.length) continue;
            float dt = (tick - pt[o]) / 1000f;
            float cs = (float) Math.cos(-w * dt), sn = (float) Math.sin(-w * dt);
            for (int e = 0; e < pts.size(); e += 5) {
                float[] p = pts.get(e);
                float py = p[1] + up, r = (float) Math.sqrt(p[0] * p[0] + py * py), k = 1 - v * dt / r;
                if (r - v * dt < 40) continue;
                float x = cx + (p[0] * cs - py * sn) * k, y = cy + (p[0] * sn + py * cs) * k;
                if (x < ox || x > ox + vw * S || y < oy) continue;
                all++;
                if (lit(pm[o], x, y)) hit++;
            }
        }
        return all > 30 ? hit / all : 0;
    }

    /** Режет слипшиеся лучи на отдельные крошки. */
    private void split(float cx) {
        List<float[]> c = new ArrayList<>();
        for (int i = 0; i < g.length; i++) {
            if (g[i] != SEEN || (i % vw + i / vw & 1) != 0) continue;
            float x = ox + (i % vw + .5f) * S, y = oy + (i / vw + .5f) * S;
            if (Math.hypot(x - cx, y - hubY) > 26) c.add(new float[]{x, y, 0});
        }
        // центры - самые «толстые» места, не ближе 19 точек друг к другу
        List<float[]> fat = new ArrayList<>();
        for (float[] p : c) {
            int m = 0;
            for (float b = -10; b <= 10; b += 4) for (float a = -10; a <= 10; a += 4) if (a * a + b * b < 120 && lit(g, p[0] + a, p[1] + b)) m++;
            fat.add(new float[]{p[0], p[1], m});
        }
        fat.sort((a, b) -> Float.compare(b[2], a[2]));
        List<float[]> mid = new ArrayList<>();
        for (float[] p : fat) {
            boolean far = true;
            for (float[] q : mid) if (Math.hypot(p[0] - q[0], p[1] - q[1]) < 19) { far = false; break; }
            if (far && mid.size() < 90) mid.add(p);
        }
        for (float[] p : c) {
            float top = 1e9f;
            float[] own = null;
            for (float[] q : mid) {
                float e = (p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]);
                if (e < top) {
                    top = e;
                    own = q;
                }
            }
            grains.add(new float[]{p[0], p[1], own[0], own[1]});
        }
    }

    private void stampSwirl() {
        float cx = (bx0 + bx1) / 2;
        for (int k = 0; k <= STEPS; k++)
            {
                float dt = latency + k * DT, cs = (float) Math.cos(hubTurn * dt), sn = (float) Math.sin(hubTurn * dt);
                int[] m = hot[k];
                for (float[] p : grains) {
                    float gx = p[2] - cx, gy = p[3] - hubY, r = (float) Math.hypot(gx, gy) + 1;
                    float x, y;
                    if (hubTurn != 0) {
                        x = cx + (p[0] - cx) * cs - (p[1] - hubY) * sn;
                        y = hubY + (p[0] - cx) * sn + (p[1] - hubY) * cs;
                    } else {
                        x = p[0] + gx / r * hubSpeed * dt;
                        y = p[1] + gy / r * hubSpeed * dt;
                    }
                    int i = (int) (x - bx0 + PAD * Q) >> 1, j = (int) (y - by0 + PAD * Q) >> 1;
                    if (i >= 0 && j >= 0 && i < mw && j < mh) m[(j + 1) * (mw + 1) + i + 1] = 1;
                }
            }
    }

    private Thing fill(int from) {
        int sp = 0, k = 0;
        stack[sp++] = from;
        g[from] = SEEN;
        int ax = 9999, bx = -1, ay = 9999, by = -1;
        while (k < sp) {
            int c = stack[k++], x = c % vw, y = c / vw;
            ax = Math.min(ax, x);
            bx = Math.max(bx, x);
            ay = Math.min(ay, y);
            by = Math.max(by, y);
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= vw || ny >= vh) continue;
                    int q = ny * vw + nx;
                    if (g[q] != LIT) continue;
                    g[q] = SEEN;
                    stack[sp++] = q;
                }
        }
        Thing t = new Thing();
        t.n = sp;
        t.cells = Arrays.copyOf(stack, sp);
        int bw = (bx - ax) / 2 + 1, bh = (by - ay) / 2 + 1, m = 0;
        boolean[] seen = new boolean[bw * bh];
        float[] big = new float[bw * bh * 2];
        for (int q = 0; q < sp; q++) {
            int x = (stack[q] % vw - ax) / 2, y = (stack[q] / vw - ay) / 2;
            if (seen[y * bw + x]) continue;
            seen[y * bw + x] = true;
            big[m++] = ox + (ax + 2 * x + 1) * S;
            big[m++] = oy + (ay + 2 * y + 1) * S;
        }
        t.big = Arrays.copyOf(big, m);
        t.x0 = ox + ax * S;
        t.x1 = ox + (bx + 1) * S;
        t.y0 = oy + ay * S;
        t.y1 = oy + (by + 1) * S;
        return t;
    }

    // ------------------------------------------------------------------ скорости

    private void track(long now) {
        float dt = (now - oldAt) / 1000f;
        if (dt > 0.3f) old = new ArrayList<>();
        float vr = ox + vw * S, vb = oy + vh * S;
        // 1. те же куски на новом месте
        boolean[] gone = new boolean[old.size()];
        for (Thing t : things) {
            int at = -1;
            float top = 14;
            for (int i = 0; i < old.size(); i++) {
                Thing o = old.get(i);
                if (gone[i] || !o.known) continue;
                boolean edge = t.x0 <= ox + 3 || t.x1 >= vr - 3 || t.y0 <= oy + 3 || t.y1 >= vb - 3;
                if (!edge && (Math.abs(t.w() - o.w()) > 7 || Math.abs(t.h() - o.h()) > 7)) continue;
                float d = Math.min(Math.abs(t.x0 - o.x0 - o.vx * dt), Math.abs(t.x1 - o.x1 - o.vx * dt))
                        + Math.min(Math.abs(t.y0 - o.y0 - o.vy * dt), Math.abs(t.y1 - o.y1 - o.vy * dt));
                if (d < top) {
                    top = d;
                    at = i;
                }
            }
            if (at < 0) continue;
            gone[at] = true;
            t.used = true;
            follow(t, old.get(at), now, vr, vb);
        }
        // 2. встречные столбики слиплись в одно пятно: дальше ведём каждый по памяти, пока картинка не противоречит
        List<Thing> ghosts = new ArrayList<>();
        for (int i = 0; i < old.size(); i++) {
            Thing o = old.get(i);
            if (gone[i] || !o.known || o.ghost > 12) continue;
            float mx = o.mx + o.vx * dt, my = o.my + o.vy * dt;
            int in = 0, lit = 0, all = 0;
            for (int q = 0; q < o.cells.length; q += 3) {
                int c = o.cells[q], x = c % vw + Math.round(mx / S), y = c / vw + Math.round(my / S);
                all++;
                if (x < 0 || y < 0 || x >= vw || y >= vh) continue;
                in++;
                if (g[y * vw + x] == SEEN) lit++;
            }
            if (in < all * 0.4f || lit < in * 0.72f) continue;
            Thing t = new Thing();
            t.cells = o.cells;
            t.big = o.big;
            t.n = o.n;
            t.mx = mx;
            t.my = my;
            t.vx = o.vx;
            t.vy = o.vy;
            t.known = t.used = true;
            t.lane = o.lane;
            t.ghost = o.ghost + 1;
            t.x0 = o.x0 + o.vx * dt;
            t.x1 = o.x1 + o.vx * dt;
            t.y0 = o.y0 + o.vy * dt;
            t.y1 = o.y1 + o.vy * dt;
            ghosts.add(t);
            gone[i] = true;
        }
        if (!ghosts.isEmpty()) {
            boolean[] own = new boolean[vw * vh];
            for (Thing t : ghosts)
                for (int c : t.cells) {
                    int x = c % vw + Math.round(t.mx / S), y = c / vw + Math.round(t.my / S);
                    for (int e = -2; e <= 2; e++) if (x + e >= 0 && y >= 0 && x + e < vw && y < vh) own[y * vw + x + e] = true;
                }
            for (int i = things.size() - 1; i >= 0; i--) {
                Thing t = things.get(i);
                if (t.used) continue;
                int n = 0;
                for (int c : t.cells) if (own[c]) n++;
                if (n > t.n * 0.75f) things.remove(i);
            }
        }
        // 3. новые и только что появившиеся
        for (Thing t : things) {
            if (t.used) continue;
            Thing best = null;
            float top = 0;
            for (int i = 0; i < old.size(); i++) {
                Thing o = old.get(i);
                if (gone[i]) continue;
                float mx = o.vx * dt, my = o.vy * dt, slack = o.known ? 3 : 14;
                float w = Math.min(t.x1, o.x1 + mx + slack) - Math.max(t.x0, o.x0 + mx - slack);
                float h = Math.min(t.y1, o.y1 + my + slack) - Math.max(t.y0, o.y0 + my - slack);
                if (w <= 0 || h <= 0) continue;
                float same = w * h / (Math.max(t.w() * t.h(), o.w() * o.h()) + 1);
                if (same > top) {
                    top = same;
                    best = o;
                }
            }
            follow(t, best, now, vr, vb);
        }
        things.addAll(ghosts);
        // крошки одного столбика летят вместе: берём среднюю по столбику
        float[] vx = new float[things.size()], vy = new float[things.size()];
        for (int i = 0; i < things.size(); i++) {
            Thing t = things.get(i);
            float a = 0, b = 0, w = 0;
            for (Thing o : things) {
                if (!o.known || Math.abs(o.cx() - t.cx()) > 26 && Math.abs(o.cy() - t.cy()) > 26) continue;
                if (t.known && Math.hypot(o.vx - t.vx, o.vy - t.vy) > 60) continue;
                a += o.vx;
                b += o.vy;
                w++;
            }
            if (w > 0) {
                vx[i] = a / w;
                vy[i] = b / w;
            } else {
                // только что появилась: летит к рамке
                vx[i] = t.cx() < bx0 ? usual : t.cx() > bx1 ? -usual : 0;
                vy[i] = t.cx() >= bx0 && t.cx() <= bx1 ? t.cy() < by0 ? usual : t.cy() > by1 ? -usual : 0 : 0;
            }
        }
        for (int i = 0; i < things.size(); i++) {
            Thing t = things.get(i);
            t.vx = vx[i];
            t.vy = vy[i];
            float sp = (float) Math.hypot(t.vx, t.vy);
            if (t.known && sp > 90 && sp < 900) usual += (sp - usual) * 0.05f;
            lane(t);
        }
        old = things;
        oldAt = now;
    }

    /** t - это o, но на новом кадре: продолжаем историю и меряем скорость. */
    private void follow(Thing t, Thing o, long now, float vr, float vb) {
        if (o != null) {
            t.vx = o.vx;
            t.vy = o.vy;
            t.known = o.known;
            t.lane = o.lane;
            boolean like = (Math.abs(t.w() - o.w()) < 7 || t.x0 <= ox + 3 || t.x1 >= vr - 3) && (Math.abs(t.h() - o.h()) < 7 || t.y0 <= oy + 3 || t.y1 >= vb - 3);
            if (like) for (int i = Math.max(0, o.hn - 4); i < o.hn; i++) {
                t.ht[t.hn] = o.ht[i];
                t.hx[t.hn] = o.hx[i];
                t.hX[t.hn] = o.hX[i];
                t.hy[t.hn] = o.hy[i];
                t.hY[t.hn++] = o.hY[i];
            }
        }
        t.ht[t.hn] = now;
        t.hx[t.hn] = t.x0;
        t.hX[t.hn] = t.x1;
        t.hy[t.hn] = t.y0;
        t.hY[t.hn++] = t.y1;
        int from = Math.max(0, t.hn - 4), e = t.hn - 1;
        float span = (now - t.ht[from]) / 1000f;
        if (span < 0.025f) return;
        // пока кусок не показался целиком, двигается по-настоящему только его передний край
        t.vx = speed(t.hx[from], t.hx[e], t.hX[from], t.hX[e], ox + 3, vr - 3) / span;
        t.vy = speed(t.hy[from], t.hy[e], t.hY[from], t.hY[e], oy + 3, vb - 3) / span;
        t.known = true;
    }

    private static float speed(float a0, float a1, float b0, float b1, float lo, float hi) {
        if (a0 <= lo || a1 <= lo) return b1 - b0;
        if (b0 >= hi || b1 >= hi) return a1 - a0;
        return (a1 - a0 + b1 - b0) / 2;
    }

    /** Буханка снаружи рамки: вся полоса перед ней опасна, даже когда красный цвет уже погас. */
    private void lane(Thing t) {
        float fill = t.n * S * S / (t.w() * t.h() + 1);
        t.loaf = t.w() > 36 && t.w() < 58 && t.h() > 32 && t.h() < 52 && fill > 0.55f;
        if (t.lane != 0) return;
        boolean inX = t.cx() > bx0 && t.cx() < bx1, inY = t.cy() > by0 && t.cy() < by1;
        // несколько буханок рядом слипаются в одну полоску
        boolean strip = inX && t.h() > 32 && t.h() < 52 && fill > 0.55f;
        if (inX && (t.loaf || strip)) t.lane = t.y1 < by0 + 14 ? D : t.y0 > by1 - 14 ? U : 0;
        else if (inY && t.loaf) {
            boolean alone = true;
            for (Thing o : things) alone &= o == t || Math.abs(o.cx() - t.cx()) > 26;
            if (alone) t.lane = t.x1 < bx0 + 14 ? R : t.x0 > bx1 - 14 ? L : 0;
        }
    }

    // ------------------------------------------------------------------ обучение: своя скорость и задержка

    private static final int HIST = 512;
    private final long[] ht = new long[HIST];
    private final int[] hk = new int[HIST];
    private int hn;
    private final long[] ot = new long[128], oN = new long[128];
    private final float[] oX = new float[128], oY = new float[128];
    private int on;
    private long fitAt;

    /** Что на самом деле нажато сейчас. Зовётся на каждом кадре и при каждой смене. */
    synchronized void pressed(long now, int k) {
        k &= 15;
        if (hn > 0 && hk[(hn - 1) % HIST] == k) return;
        ht[hn % HIST] = now;
        hk[hn++ % HIST] = k;
    }

    private synchronized int at(long t) {
        for (int i = hn - 1; i >= Math.max(0, hn - HIST + 1); i--) if (ht[i % HIST] <= t) return hk[i % HIST];
        return 0;
    }

    static int dx(int k) { return ((k & R) != 0 ? 1 : 0) - ((k & L) != 0 ? 1 : 0); }

    static int dy(int k) { return ((k & D) != 0 ? 1 : 0) - ((k & U) != 0 ? 1 : 0); }

    private void fit(long now) {
        if (on < 20 || now - fitAt < 700) return;
        fitAt = now;
        int from = Math.max(1, on - 110);
        float best = 1e9f, bs = speed, bl = latency, moved = 0, plain = 1e9f, pl = latency;
        for (int l = 10; l <= 150; l += 10)
            for (int s = 80; s <= 340; s += 10) {
                float e = 0, m = 0;
                for (int i = from; i < on; i++) {
                    int a = (i - 1) % 128, b = i % 128;
                    float d = (ot[b] - ot[a]) / 1000f;
                    if (d > 0.09f || wall(oX[b], oY[b]) || wall(oX[a], oY[a])) continue;
                    float px = 0, py = 0;
                    for (int q = 0; q < 3; q++) {
                        int k = at(oN[a] - l + (oN[b] - oN[a]) * (2 * q + 1) / 6);
                        px += dx(k) * s * d / 3;
                        py += dy(k) * s * d / 3;
                    }
                    float rx = oX[b] - oX[a], ry = oY[b] - oY[a];
                    e += Math.abs(rx - px) + Math.abs(ry - py);
                    m += Math.abs(rx) + Math.abs(ry);
                }
                if (s == 160 && e < plain) {
                    plain = e;
                    pl = l / 1000f;
                }
                if (e < best) {
                    best = e;
                    bs = s;
                    bl = l / 1000f;
                    moved = m;
                }
            }
        // 160 - обычная скорость сердца в Deltarune: отходим от неё, только если записи явно против
        if (plain < best * 1.25f + 12) {
            best = plain;
            bs = 160;
            bl = pl;
        }
        // верим, только если сердце правда двигалось и наша модель это объясняет
        if (moved < 120 || best > moved * 0.4f) return;
        speed += (bs - speed) * 0.35f;
        latency += (bl - latency) * 0.35f;
    }

    private boolean wall(float x, float y) {
        return x < bx0 + HALF + 4 || x > bx1 - HALF - 4 || y < by0 + HALF + 4 || y > by1 - HALF - 4;
    }

    // ------------------------------------------------------------------ план

    private static final int[] MOVES = {0, L, R, U, D, L | U, R | U, L | D, R | D};
    /** Клетка карты опасностей, точек. */
    private static final int Q = 2, PAD = 12;
    private int[][] hot = new int[STEPS + 1][0];
    private int[] red = new int[0];
    private int mw, mh;
    private float px0, py0, stride;
    private int nx, ny;
    private float[][] val = new float[STEPS + 1][0];
    private float[] cell = new float[0];

    /** Один кадр: посмотреть и решить, какие стрелки держать. down - что нажато на самом деле. */
    int step(Frame f, long now, int down) {
        long l0 = System.nanoTime();
        look(f, now);
        lookNs += System.nanoTime() - l0;
        if (hasBox && same) return keys;
        // жёлтый луч закрывает всё: дёргаться бесполезно. А если сердца давно нет, это уже меню - там стрелки вредят
        boolean wall = false;
        for (Thing t : things) wall |= t.x0 < bx0 && t.x1 > bx1 && t.y0 < by0 && t.y1 > by1 - 14;
        if (!hasBox || wall && !hub || now - soulAt > 260) {
            status = "жду атаку";
            on = 0;
            if (!hasBox) old = new ArrayList<>();
            return keys = 0;
        }
        if (hasSoul) {
            ot[on % 128] = tick;
            oN[on % 128] = now;
            oX[on % 128] = sx;
            oY[on++ % 128] = sy;
            if (on > 100000) on = 128 + on % 128;
            fit(now);
        }
        // где сердце будет, когда дойдёт следующее нажатие
        float x = sx, y = sy;
        long end = now + 1, t0 = soulAt - (long) (latency * 1000);
        for (long t = t0; t < end; t += 5) {
            int k = at(t);
            x = clampX(x + dx(k) * speed * 0.005f);
            y = clampY(y + dy(k) * speed * 0.005f);
        }
        long n0 = System.nanoTime();
        keys = plan(x, y, down & 15);
        planNs += System.nanoTime() - n0;
        status = danger < 1 ? "спокойно" : danger < 60 ? "уворот!" : "ой-ой";
        return keys;
    }

    private float clampX(float x) { return Math.max(bx0 + HALF, Math.min(bx1 - HALF, x)); }

    private float clampY(float y) { return Math.max(by0 + HALF, Math.min(by1 - HALF, y)); }

    private int plan(float x, float y, int down) {
        mw = (int) ((bx1 - bx0) / Q) + 2 * PAD + 1;
        mh = (int) ((by1 - by0) / Q) + 2 * PAD + 1;
        int size = (mw + 1) * (mh + 1);
        for (int k = 0; k <= STEPS; k++) {
            if (hot[k].length != size) hot[k] = new int[size];
            else Arrays.fill(hot[k], 0);
        }
        if (red.length != size) red = new int[size];
        else Arrays.fill(red, 0);

        if (hub) stampSwirl();
        for (Thing t : things) {
            if (hub) break;
            // кусок держим на карте чуть дольше и рисуем чуть раньше: нажатия на телефоне дрожат на кадр
            for (int k = 0; k <= STEPS; k++)
                for (int e = -1; e <= 1; e++) {
                    float dt = latency + (k + e * 0.8f) * DT, sx = t.vx * dt, sy = t.vy * dt;
                    // целиком мимо рамки - не рисуем
                    if (t.x1 + sx < bx0 - 20 || t.x0 + sx > bx1 + 20 || t.y1 + sy < by0 - 20 || t.y0 + sy > by1 + 20) continue;
                    int[] m = hot[k];
                    float qx = t.mx + sx - bx0 + PAD * Q, qy = t.my + sy - by0 + PAD * Q;
                    for (int q = 0; q < t.big.length; q += 2) {
                        int i = (int) (t.big[q] + qx) >> 1, j = (int) (t.big[q + 1] + qy) >> 1;
                        if (i >= 0 && j >= 0 && i < mw && j < mh) m[(j + 1) * (mw + 1) + i + 1] = 1;
                    }
                }
            if (t.lane != 0) {
                float ax = t.x0 + 5, bx = t.x1 - 4, ay = t.y0 + 2, by = t.y1 - 2;
                if (t.lane == D) by = by1 + 20;
                if (t.lane == U) ay = by0 - 20;
                if (t.lane == R) bx = bx1 + 20;
                if (t.lane == L) ax = bx0 - 20;
                for (float yy = ay; yy < by; yy += Q) for (float xx = ax; xx < bx; xx += Q) mark(xx, yy);
            }
        }
        if (redCells >= 60)
            for (int i = 0; i < g.length; i++) if (g[i] == RED) mark(ox + (i % vw + .5f) * S, oy + (i / vw + .5f) * S);
        for (int k = 0; k <= STEPS; k++) sum(hot[k]);
        sum(red);

        // спираль густая: с обычным запасом бот не видит в ней ни одной дырки
        NEAR = hub ? TIGHT : WIDE;
        stride = speed * DT;
        px0 = x;
        py0 = y;
        // узлы: на каждом шаге сердце сдвигается ровно на одну клетку
        int lx = (int) Math.ceil((x - bx0 - HALF) / stride), rx = (int) Math.ceil((bx1 - HALF - x) / stride);
        int ly = (int) Math.ceil((y - by0 - HALF) / stride), ry = (int) Math.ceil((by1 - HALF - y) / stride);
        lx = Math.max(0, lx);
        ly = Math.max(0, ly);
        nx = lx + Math.max(0, rx) + 1;
        ny = ly + Math.max(0, ry) + 1;
        int n = nx * ny;
        for (int k = 0; k <= STEPS; k++) if (val[k].length < n) val[k] = new float[n];
        if (cell.length < n) cell = new float[n];
        float cx = (bx0 + bx1) / 2, cy = (by0 + by1) / 2;
        xa = edges(xa, nx, lx, true, false);
        xb = edges(xb, nx, lx, true, true);
        ya = edges(ya, ny, ly, false, false);
        yb = edges(yb, ny, ly, false, true);
        float[] still = new float[n];
        int ways = 0;
        for (Thing t : things) ways |= t.lane;
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                // без дела держимся ближе к середине: оттуда до любой дырки близко
                float c = (Math.abs(clampX(x + (i - lx) * stride) - cx) + Math.abs(clampY(y + (j - ly) * stride) - cy)) * CENTER;
                if (box(red, i, j, 2)) c += box(red, i, j, 0) ? 10 : box(red, i, j, 1) ? 3 : 0.4f;
                // пока буханки падают, лучше быть дальше от них: там они позже
                if ((ways & D) != 0) c += (ny - 1 - j) * 0.0015f;
                if ((ways & U) != 0) c += j * 0.0015f;
                if ((ways & R) != 0) c += (nx - 1 - i) * 0.0015f;
                if ((ways & L) != 0) c += i * 0.0015f;
                // по этому месту скоро что-то пролетит: лучше уйти сейчас, а не в последний кадр
                for (int k = 2; k <= STEPS; k += 2)
                    if (box(hot[k], i, j, 2)) {
                        c += 0.35f;
                        break;
                    }
                still[j * nx + i] = c;
            }
        for (int k = STEPS; k >= 0; k--) {
            float[] v = val[k], w = k < STEPS ? val[k + 1] : null;
            // лучший из девяти соседей: сначала по строкам, потом по столбцам
            if (w != null) for (int j = 0; j < ny; j++)
                for (int i = 0, q = j * nx; i < nx; i++, q++) {
                    float m = w[q];
                    if (i > 0 && w[q - 1] < m) m = w[q - 1];
                    if (i < nx - 1 && w[q + 1] < m) m = w[q + 1];
                    cell[q] = m;
                }
            for (int j = 0; j < ny; j++)
                for (int i = 0, q = j * nx; i < nx; i++, q++) {
                    float c = still[q] + hit(hot[k], i, j);
                    if (w != null) {
                        float m = cell[q];
                        if (j > 0 && cell[q - nx] < m) m = cell[q - nx];
                        if (j < ny - 1 && cell[q + nx] < m) m = cell[q + nx];
                        c += m;
                    }
                    v[q] = c;
                }
        }
        this.still = still;
        // Первое действие - как на телефоне: смена стрелок стоит кадр простоя, и короче двух кадров нажимать нельзя.
        float best = 1e9f;
        int take = 0;
        for (int m : MOVES) {
            int i = lx, j = ly, k = 0;
            float c = 0;
            if (m != down) {
                c += 0.3f;
                // отпустить и нажать другое - иногда теряется кадр
                if (down != 0) c += 0.15f + 0.5f * val0(0, i, j);
            }
            for (int e = 0; e < 2; e++) {
                c += val0(k++, i, j);
                i = Math.max(0, Math.min(nx - 1, i + dx(m)));
                j = Math.max(0, Math.min(ny - 1, j + dy(m)));
            }
            c += val[k][j * nx + i];
            if (c < best) {
                best = c;
                take = m;
            }
        }
        danger = best;
        return take;
    }

    private float val0(int k, int i, int j) { return still[j * nx + i] + hit(hot[k], i, j); }

    private static final float CENTER = 0.012f;
    /** Радиусы: попадание, почти попадание, впритык, рядом. */
    private static final float[] WIDE = {7.5f, 9.5f, 12.5f, 17}, TIGHT = {3, 5, 7.5f, 11};
    private float[] NEAR = WIDE;
    private int[] xa = new int[0], xb = xa, ya = xa, yb = xa;
    private float[] still;

    private int[] edges(int[] r, int n, int l, boolean hor, boolean far) {
        if (r.length < n * 4) r = new int[n * 4];
        for (int i = 0; i < n; i++) {
            float p = hor ? clampX(px0 + (i - l) * stride) - bx0 : clampY(py0 + (i - l) * stride) - by0;
            for (int q = 0; q < 4; q++) {
                int c = (int) Math.floor((far ? p + NEAR[q] : p - NEAR[q]) / Q) + PAD + (far ? 1 : 0);
                r[i * 4 + q] = Math.max(0, Math.min(hor ? mw : mh, c)) * (hor ? 1 : mw + 1);
            }
        }
        return r;
    }

    private boolean box(int[] m, int i, int j, int q) {
        int a = xa[i * 4 + q], b = xb[i * 4 + q], c = ya[j * 4 + q], d = yb[j * 4 + q];
        return m[d + b] - m[c + b] - m[d + a] + m[c + a] > 0;
    }

    private float hit(int[] m, int i, int j) {
        return !box(m, i, j, 3) ? 0 : !box(m, i, j, 2) ? 0.8f : !box(m, i, j, 1) ? 6 : box(m, i, j, 0) ? 100 : 40;
    }

    private void mark(float x, float y) {
        int i = (int) Math.floor((x - bx0) / Q) + PAD, j = (int) Math.floor((y - by0) / Q) + PAD;
        if (i >= 0 && j >= 0 && i < mw && j < mh) red[(j + 1) * (mw + 1) + i + 1] = 1;
    }

    private void sum(int[] m) {
        int w = mw + 1;
        for (int j = 1; j <= mh; j++) for (int i = 1; i <= mw; i++) m[j * w + i] += m[j * w + i - 1] + m[(j - 1) * w + i] - m[(j - 1) * w + i - 1];
    }

    /** Мелкая картинка атаки: по ней можно разобрать незнакомую атаку. */
    private void mask(StringBuilder b) {
        b.append(" #").append(vw / 3).append(':');
        for (int j = 0; j + 2 < vh; j += 3)
            for (int i = 0, q = 0; i + 2 < vw; i += 3) {
                q = q * 2 + (g[(j + 1) * vw + i + 1] == SEEN ? 1 : 0);
                if (i / 3 % 6 == 5 || i + 5 >= vw) {
                    b.append((char) (48 + q));
                    q = 0;
                }
            }
    }

    /** Строка для записи боя. */
    String record() {
        StringBuilder b = new StringBuilder();
        b.append(" b").append(Math.round(bx0)).append(',').append(Math.round(by0)).append(',').append(Math.round(bx1)).append(',').append(Math.round(by1));
        b.append(hasSoul ? " s" : " ?").append(sx).append(',').append(sy).append(" k").append(keys).append(" d").append(Math.round(danger));
        b.append(" V").append(Math.round(speed)).append(" L").append(Math.round(latency * 1000)).append(" r").append(redCells).append(" T").append(tick);
        if (hub) b.append(" HUB").append(Math.round(hubY)).append(',').append(Math.round(hubSpeed)).append(',').append(Math.round(hubTurn * 100)).append(',').append(Math.round(hubFit * 100));
        if (things.size() > 6 && !same) mask(b);
        for (Thing t : things)
            b.append('|').append(Math.round(t.x0)).append(',').append(Math.round(t.x1)).append(',').append(Math.round(t.y0)).append(',').append(Math.round(t.y1))
                    .append('@').append(Math.round(t.vx)).append(',').append(Math.round(t.vy)).append(t.known ? "" : "?").append(t.lane > 0 ? "L" + t.lane : "");
        return b.toString();
    }
}
