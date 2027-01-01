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
    /** На сколько кадров вперёд считаем: обычно и в спирали - её узор известен заранее. */
    static final int STEPS = 44, FAR = 84;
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
    float speed = 160, latency = 0.045f;
    float danger;
    String status = "жду атаку";
    int keys;
    long lookNs, planNs;
    /** Сколько микросекунд ушло на последний кадр. */
    int spent;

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
        tick = 0;
        past = 0;
        hub = false;
        form = false;
        zoneAt = -100000;
        strip = 0;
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

        zones(now);
        things = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (g[i] != LIT) continue;
            Thing t = fill(i);
            if (t.n >= 14) things.add(t);
        }
        swirl();
        track(tick);
    }

    // ------------------------------------------------------------------ красные зоны и столбы

    /** По клеткам ширины и высоты рамки: когда зона загорелась, когда её видели, когда вырос столб. Ноль - нет. */
    private long[] cB = new long[0], cS = cB, cP = cB, rB = cB, rS = cB, rP = cB;
    private int zx, zy, zw, zh;
    /** Сколько зона горит до удара: одиночный столб быстрее остальных атак. Бот подправляет по ходу боя. */
    private final float[] warn = {631, 431};
    private static final int PILLAR = 250;
    private long zoneAt;

    private void zones(long now) {
        zx = (int) Math.ceil((bx0 - ox) / S);
        zy = (int) Math.ceil((by0 - oy) / S);
        int w = (int) ((bx1 - ox) / S) - zx, h = (int) ((by1 - oy) / S) - zy;
        if (w != zw || h != zh || cB.length != w || now - zoneAt > 3000) {
            zw = w;
            zh = h;
            cB = new long[w];
            cS = new long[w];
            cP = new long[w];
            rB = new long[h];
            rS = new long[h];
            rP = new long[h];
        }
        zoneAt = now;
        int[] cr = new int[w], cl = new int[w], ct = new int[w], rr = new int[h], rl = new int[h], rt = new int[h];
        for (int j = 0; j < h; j++)
            for (int i = 0; i < w; i++) {
                if (Math.abs(bx0 + i * S - sx) < 15 && Math.abs(by0 + j * S - sy) < 15) continue;
                int c = g[(zy + j) * vw + zx + i];
                ct[i]++;
                rt[j]++;
                if (c == RED) {
                    cr[i]++;
                    rr[j]++;
                } else if (c == LIT) {
                    cl[i]++;
                    rl[j]++;
                }
            }
        int wide = 0;
        boolean rows = false;
        for (int i = 0; i < w; i++) if (cB[i] > 0) wide++;
        for (int j = 0; j < h; j++) rows |= rB[j] > 0;
        int kind = wide > 0 && wide < 28 && !rows ? 1 : 0;
        age(now, w, cr, cl, ct, cB, cS, cP, kind);
        age(now, h, rr, rl, rt, rB, rS, rP, kind);
    }

    private void age(long now, int n, int[] red, int[] lit, int[] all, long[] B, long[] seen, long[] P, int kind) {
        boolean[] fresh = new boolean[n];
        for (int i = 0; i < n; i++) {
            int free = all[i] - lit[i];
            boolean on = red[i] > free * 0.88f && red[i] > all[i] * 0.3f;
            if (P[i] > 0 && (now - P[i] > PILLAR + 30 || on && lit[i] < all[i] * 0.15f)) {
                P[i] = 0;
                // пока тут стоял столб, под ним могла загореться новая зона
                if (on && B[i] == 0) fresh[i] = true;
            }
            if (on) {
                seen[i] = now;
                if (B[i] == 0 && P[i] == 0) {
                    B[i] = now;
                }
            } else if (B[i] > 0) {
                long a = seen[i] - B[i];
                if (a > 230 && now - seen[i] < 120) {
                    if (now - B[i] > 300 && now - B[i] < 900) warn[kind] += Math.max(-40, Math.min(40, now - B[i] - warn[kind])) * 0.002f;
                    P[i] = now;
                    B[i] = 0;
                } else if (now - seen[i] > 90) B[i] = 0;
            }
        }
        for (int i = 0; i < n; i++) {
            if (!fresh[i]) continue;
            long b = 0;
            for (int e = 1; e < 26 && b == 0; e++) {
                if (i - e >= 0 && B[i - e] > 0 && !fresh[i - e]) b = B[i - e];
                else if (i + e < n && B[i + e] > 0 && !fresh[i + e]) b = B[i + e];
            }
            B[i] = b > 0 ? b : now - 110;
        }
    }

    private boolean zoned() {
        for (long v : cB) if (v > 0) return true;
        for (long v : cP) if (v > 0) return true;
        for (long v : rB) if (v > 0) return true;
        for (long v : rP) if (v > 0) return true;
        return false;
    }

    /** Цена стоять в точке p (от края рамки) через ms миллисекунд. */
    private float zone(long now, float ms, float p, int n, long[] B, long[] P, int kind) {
        float c = 0;
        for (int i = Math.max(0, (int) ((p - 17) / S)); i < n && i * S < p + 17; i++) {
            float d = Math.abs(i * S + 1 - p) - 1;
            if (P[i] > 0 && now + ms < P[i] + PILLAR + 25) c = Math.max(c, d < 10.5f ? 100 : d < 12.5f ? 8 : 0.3f);
            if (B[i] > 0) {
                float t = now + ms - B[i] - warn[kind];
                if (t > -55 && t < PILLAR + 25) c = Math.max(c, d < 10.5f ? 100 : d < 12.5f ? 8 : 0.3f);
                else if (t <= -55 && d < 12) c = Math.max(c, t > -130 ? 12 : 0.9f);
            }
        }
        return c;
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
        if (redCells >= 60 || zoned()) {
            form = false;
            return;
        }
        if (formula()) {
            hub = true;
            return;
        }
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

    /** Спираль из записи боя: шесть лучей, каждые четыре кадра новая порция, повёрнутая на 7.5 градуса. Всё остальное - крошки со стороны. */
    boolean form;
    private static final float V = 200f / 30, GAP = V * 4, HUB = 93;
    /** Угол (в радианах) луча у самого клубка, сдвиг колец, знак закрутки. */
    float fa, fr;
    /** Насколько верить одному кадру: формула точнее картинки. */
    private static final float G = 0.12f;
    private int fs = -1;
    private long formAt;
    /** Докуда долетела первая порция и где последняя. */
    private float front, rear;
    /** Посторонние крошки: x, y, vx, vy за кадр, сколько кадров видели, сколько не видели. */
    private final List<float[]> free = new ArrayList<>();
    private float[] bl = new float[0], b2 = bl;

    private static float wrap(float v, float m) {
        v %= m;
        return v < 0 ? v + m : v;
    }

    private static final float ARM = (float) (Math.PI / 3), TWIST = (float) Math.toRadians(7.5) / GAP;

    private boolean formula() {
        // середины крошек: размываем и ищем вершины
        int n = vw * vh;
        if (bl.length != n) {
            bl = new float[n];
            b2 = new float[n];
        }
        for (int i = 0; i < n; i++) bl[i] = g[i] == SEEN ? 1 : 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < vh; y++) {
                float a = 0;
                for (int x = -3; x < vw; x++) {
                    if (x + 3 < vw) a += bl[y * vw + x + 3];
                    if (x - 4 >= 0) a -= bl[y * vw + x - 4];
                    if (x >= 0) b2[y * vw + x] = a / 7;
                }
            }
            for (int x = 0; x < vw; x++) {
                float a = 0;
                for (int y = -3; y < vh; y++) {
                    if (y + 3 < vh) a += b2[(y + 3) * vw + x];
                    if (y - 4 >= 0) a -= b2[(y - 4) * vw + x];
                    if (y >= 0) bl[y * vw + x] = a / 7;
                }
            }
        }
        float mid = (bx0 + bx1) / 2, hy = by0 - HUB;
        hubY = hy;
        List<float[]> top = new ArrayList<>();
        for (int y = 1; y < vh - 1; y++)
            for (int x = 1; x < vw - 1; x++) {
                float v = bl[y * vw + x];
                if (v < 0.3f) continue;
                boolean max = true;
                for (int b = -4; b <= 4 && max; b++) for (int a = -4; a <= 4; a++) {
                    int i = x + a, j = y + b;
                    if (i < 0 || j < 0 || i >= vw || j >= vh || a == 0 && b == 0) continue;
                    float o = bl[j * vw + i];
                    if (o > v || o == v && (b < 0 || b == 0 && a < 0)) {
                        max = false;
                        break;
                    }
                }
                if (!max) continue;
                float qx = ox + (x + .5f) * S - mid, qy = oy + (y + .5f) * S - hy;
                top.add(new float[]{qx, qy, (float) Math.hypot(qx, qy), (float) Math.atan2(qy, qx)});
            }
        int ticks = form ? Math.max(1, Math.round((tick - formAt) / 33f)) : 0;
        formAt = tick;
        float best = 0, ba = 0, br = 0, reach = 0, near = 999;
        int bs = fs, use = 0;
        for (float[] q : top) if (q[2] > 44) use++;
        if (use >= 7)
            for (int t = -1; t <= 1; t += 2) {
                if (form && t != fs) continue;
                float ax = 0, ay = 0, cx = 0, cy = 0;
                for (float[] q : top) {
                    if (q[2] < 44) continue;
                    // пока спираль известна, чужие крошки в расчёт не берём
                    if (form && off(q, ticks) > 15) continue;
                    double a = (q[3] - t * TWIST * q[2]) * 6, c = q[2] / GAP * 2 * Math.PI;
                    ax += Math.cos(a);
                    ay += Math.sin(a);
                    cx += Math.cos(c);
                    cy += Math.sin(c);
                }
                float sc = ((float) Math.hypot(ax, ay) + 0.5f * (float) Math.hypot(cx, cy)) / (1.5f * use);
                if (sc > best) {
                    best = sc;
                    bs = t;
                    ba = (float) Math.atan2(ay, ax) / 6;
                    br = (float) (Math.atan2(cy, cx) / 2 / Math.PI) * GAP;
                }
            }
        hubFit = best;
        if (!form) {
            if (best < 0.72f) return false;
            form = true;
            fs = bs;
            fa = ba;
            fr = br;
            front = 0;
            rear = 0;
            free.clear();
        } else {
            // формула идёт сама, картинка только подправляет
            fa += -fs * TWIST * V * ticks;
            fr += V * ticks;
            front += V * ticks;
            if (best > 0.45f) {
                float e = wrap(ba - fa + ARM / 2, ARM) - ARM / 2, o = wrap(br - fr + GAP / 2, GAP) - GAP / 2;
                fa += e * G;
                fr += o * G;
            }
        }
        fa = wrap(fa, ARM);
        fr = wrap(fr, GAP);
        List<float[]> odd = new ArrayList<>();
        int ok = 0;
        for (float[] q : top) {
            if (q[2] < 38) continue;
            if (off(q, 0) < 12) {
                ok++;
                reach = Math.max(reach, q[2]);
                near = Math.min(near, q[2]);
            } else odd.add(q);
        }
        front = Math.max(front, reach + 8);
        rear = near > 66 && near < 900 ? near - 10 : 0;
        if (ok < 5) {
            form = false;
            return false;
        }
        strangers(odd, ticks);
        hubSpeed = 200;
        hubTurn = 0;
        return true;
    }

    /** Насколько крошка не на своём месте в узоре. */
    private float off(float[] q, int ticks) {
        float a0 = fa - fs * TWIST * V * ticks, r0 = fr + V * ticks;
        float o = wrap(q[2] - r0 + GAP / 2, GAP) - GAP / 2;
        float e = wrap(q[3] - fs * TWIST * (q[2] - o) - a0 + ARM / 2, ARM) - ARM / 2;
        return (float) Math.hypot(o, e * q[2]);
    }

    /** Для симулятора: насколько узор мимо настоящей крошки - по радиусу и вбок. */
    float[] miss(float x, float y) {
        float qx = x - (bx0 + bx1) / 2, qy = y - (by0 - HUB), r = (float) Math.hypot(qx, qy), a = (float) Math.atan2(qy, qx);
        float o = wrap(r - fr + GAP / 2, GAP) - GAP / 2, e = wrap(a - fs * TWIST * (r - o) - fa + ARM / 2, ARM) - ARM / 2;
        return new float[]{o, e * r};
    }

    private void strangers(List<float[]> odd, int ticks) {
        List<float[]> next = new ArrayList<>();
        for (float[] o : free) {
            float x = o[0] + o[2] * ticks, y = o[1] + o[3] * ticks, lim = o[4] > 1 ? 9 : 22;
            float[] hit = null;
            for (float[] q : odd) {
                float d = (float) Math.hypot(q[0] - x, q[1] - y);
                if (d < lim) {
                    lim = d;
                    hit = q;
                }
            }
            if (hit != null) {
                odd.remove(hit);
                float vx = (hit[0] - o[0]) / Math.max(1, ticks), vy = (hit[1] - o[1]) / Math.max(1, ticks);
                float k = o[4] > 1 ? 0.3f : 1;
                next.add(new float[]{hit[0], hit[1], o[2] + (vx - o[2]) * k, o[3] + (vy - o[3]) * k, o[4] + 1, 0});
            } else if (o[4] > 2 && o[5] < 14) next.add(new float[]{x, y, o[2], o[3], o[4], o[5] + 1});
        }
        for (float[] q : odd) next.add(new float[]{q[0], q[1], 0, 0, 1, 0});
        free.clear();
        free.addAll(next);
    }

    /** Штраф за крошки спирали на шаге k: считаем от середины крошки, как сама игра. */
    private void spiral(int k, float[] c, int lx, int ly) {
        float mid = (bx0 + bx1) / 2, hy = by0 - HUB;
        float a0 = fa - fs * TWIST * V * k, r0 = wrap(fr + V * k, GAP);
        for (float q = r0 + GAP; q < 330; q += GAP) {
            if (q > front + V * k || rear > 0 && q < rear + V * k) continue;
            for (int i = 0; i < 6; i++) {
                float a = a0 + fs * TWIST * q + i * ARM;
                blot(c, lx, ly, mid + q * (float) Math.cos(a), hy + q * (float) Math.sin(a));
            }
        }
        for (float[] o : free) if (o[4] > 1 || k < 4) blot(c, lx, ly, mid + o[0] + o[2] * k, hy + o[1] + o[3] * k);
    }

    private void blot(float[] c, int lx, int ly, float x, float y) {
        if (x < bx0 - 24 || x > bx1 + 24 || y < by0 - 24 || y > by1 + 24) return;
        int i0 = Math.max(0, (int) ((x - 33 - px0) / stride) + lx - 1), i1 = Math.min(nx - 1, (int) ((x + 33 - px0) / stride) + lx + 1);
        int j0 = Math.max(0, (int) ((y - 33 - py0) / stride) + ly - 1), j1 = Math.min(ny - 1, (int) ((y + 33 - py0) / stride) + ly + 1);
        for (int j = j0; j <= j1; j++)
            for (int i = i0; i <= i1; i++) {
                float ex = clampX(px0 + (i - lx) * stride) - x, ey = clampY(py0 + (j - ly) * stride) - y, e = ex * ex + ey * ey;
                if (e < 33 * 33) c[j * nx + i] += e < 20 * 20 ? 100 : e < 22 * 22 ? 40 : e < 27 * 27 ? 4 : 0.5f;
            }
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
                float dt = k * DT, cs = (float) Math.cos(hubTurn * dt), sn = (float) Math.sin(hubTurn * dt);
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
            boolean fly = Math.abs(Math.abs(o.vx) - 320) < 70 && Math.abs(o.vy) < 40 && (o.hn > 2 || o.ghost > 0);
            if (gone[i] || !o.known || o.ghost > (fly ? 50 : 12)) continue;
            float mx = o.mx + o.vx * dt, my = o.my + o.vy * dt;
            int in = 0, lit = 0, all = 0;
            for (int q = 0; q < o.cells.length; q += 3) {
                int c = o.cells[q], x = c % vw + Math.round(mx / S), y = c / vw + Math.round(my / S);
                all++;
                if (x < 0 || y < 0 || x >= vw || y >= vh) continue;
                in++;
                if (g[y * vw + x] == SEEN) lit++;
            }
            if (in < all * 0.4f || lit < in * (fly ? 0.35f : 0.72f)) continue;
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
                if (n > t.n * 0.55f) things.remove(i);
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
            float a = 0, b = 0, w = 0, close = 1e9f;
            if (!t.known) for (Thing o : things) if (o.known) close = Math.min(close, Math.abs(o.cx() - t.cx()));
            for (Thing o : things) {
                if (!o.known || Math.abs(o.cx() - t.cx()) > 26 && Math.abs(o.cy() - t.cy()) > 26) continue;
                // новичок летит вместе с ближайшим столбиком, а не «в среднем» со встречными
                if (!t.known && Math.abs(o.cx() - t.cx()) > close + 1) continue;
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
            if (Math.abs(Math.abs(t.vx) - 320) < 45 && Math.abs(t.vy) < 45) {
                t.vx = Math.signum(t.vx) * 320;
                t.vy = 0;
            }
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

    // ------------------------------------------------------------------ план

    private static final int[] MOVES = {0, L, R, U, D, L | U, R | U, L | D, R | D};
    /** Клетка карты опасностей, точек. */
    private static final int Q = 2, PAD = 12;
    private int[][] hot = new int[STEPS + 1][0];
    private int mw, mh;
    private float px0, py0, stride;
    private int nx, ny;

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
            if (!hasBox) old = new ArrayList<>();
            return keys = 0;
        }
        // где сердце окажется на следующем кадре: он уже не в нашей власти, игра доедет его по старым стрелкам
        float st = speed * DT;
        if (!hasSoul) {
            sx = clampX(sx + dx(was) * st);
            sy = clampY(sy + dy(was) * st);
        }
        was = down & 15;
        seenAt = now;
        float x = clampX(sx + dx(was) * st), y = clampY(sy + dy(was) * st);
        long n0 = System.nanoTime();
        keys = plan(x, y, down & 15);
        long ns = System.nanoTime() - n0;
        planNs += ns;
        spent = (int) ((System.nanoTime() - l0) / 1000);
        if (hub && form) far = ns > 17_000_000 ? Math.max(40, far - 6) : Math.min(FAR, far + 1);
        status = danger < 1 ? "спокойно" : danger < 60 ? "уворот!" : "ой-ой";
        return keys;
    }

    private int was;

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
        boolean zoned = zoned();

        if (hub && !form) stampSwirl();
        for (Thing t : things) {
            if (hub || zoned) break;
            // кусок держим на карте чуть дольше и рисуем чуть раньше: нажатия на телефоне дрожат на кадр
            for (int k = 0; k <= STEPS; k++)
                for (int e = -1; e <= 1; e++) {
                    float dt = (k + e * 0.8f) * DT, sx = t.vx * dt, sy = t.vy * dt;
                    // целиком мимо рамки - не рисуем
                    if (t.x1 + sx < bx0 - 20 || t.x0 + sx > bx1 + 20 || t.y1 + sy < by0 - 20 || t.y0 + sy > by1 + 20) continue;
                    int[] m = hot[k];
                    float qx = t.mx + sx - bx0 + PAD * Q, qy = t.my + sy - by0 + PAD * Q;
                    for (int q = 0; q < t.big.length; q += 2) {
                        int i = (int) (t.big[q] + qx) >> 1, j = (int) (t.big[q + 1] + qy) >> 1;
                        if (i >= 0 && j >= 0 && i < mw && j < mh) m[(j + 1) * (mw + 1) + i + 1] = 1;
                    }
                }
        }
        for (int k = 0; k <= STEPS; k++) sum(hot[k]);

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
        float cx = (bx0 + bx1) / 2, cy = (by0 + by1) / 2;
        xa = edges(xa, nx, lx, true, false);
        xb = edges(xb, nx, lx, true, true);
        ya = edges(ya, ny, ly, false, false);
        yb = edges(yb, ny, ly, false, true);
        float[] still = new float[n];
        // В столбиках и полосах следующая дырка всегда соседняя с прежней: держимся где стоим, а не бежим в середину.
        int many = 0, tall = 0;
        for (long b : cB) if (b > 0) many++;
        for (long b : rB) if (b > 0) tall++;
        if (many > 55) strip = 1;
        else if (tall > 55) strip = 2;
        else if (many + tall > 0) strip = 0;
        boolean rain = false;
        for (Thing t : things) rain |= Math.abs(t.vx) == 320 && t.h() < 210;
        if (rain || hub) strip = 0;
        if (strip == 1) cx = sx;
        if (strip == 2 || rain && !hub) cy = sy;
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                // без дела держимся ближе к середине: оттуда до любой дырки близко
                float c = (Math.abs(clampX(x + (i - lx) * stride) - cx) + Math.abs(clampY(y + (j - ly) * stride) - cy)) * CENTER;
                // по этому месту скоро что-то пролетит: лучше уйти сейчас, а не в последний кадр
                for (int k = 2; k <= STEPS; k += 2)
                    if (box(hot[k], i, j, 2)) {
                        c += 0.35f;
                        break;
                    }
                still[j * nx + i] = c;
            }
        int steps = hub && form ? far : STEPS;
        int kind = 0, wide = 0;
        boolean rows = false;
        for (long b : cB) if (b > 0) wide++;
        for (long b : rB) rows |= b > 0;
        if (wide > 0 && wide < 28 && !rows) kind = 1;
        for (int k = 0; k <= steps; k++) {
            if (dangerAt[k].length < n) dangerAt[k] = new float[n];
            float[] c = dangerAt[k];
            Arrays.fill(c, 0, n, 0);
            if (hub && form) spiral(k, c, lx, ly);
            float[] col = new float[nx];
            if (zoned) for (int i = 0; i < nx; i++) col[i] = zone(seenAt, k * 33.3f, clampX(x + (i - lx) * stride) - bx0, zw, cB, cP, kind);
            for (int j = 0; j < ny; j++) {
                float row = zoned ? zone(seenAt, k * 33.3f, clampY(y + (j - ly) * stride) - by0, zh, rB, rP, kind) : 0;
                for (int i = 0, q = j * nx; i < nx; i++, q++) c[q] += still[q] + col[i] + row + (hub && form || zoned ? 0 : hit(hot[k], i, j));
            }
        }
        // Состояние - место сердца И нажатая сейчас стрелка. Каждый кадр сердце едет по старой стрелке, а новая
        // включится к следующему кадру, но в трети случаев опоздает ещё на один (так в записях). Считаем это прямо в плане,
        // чтобы бот не рассчитывал развернуться впритык.
        if (to.length < n * 9) {
            to = new int[n * 9];
            va = new float[n * 9];
            vb = new float[n * 9];
            least = new float[n];
        }
        for (int a = 0; a < 9; a++) {
            int mx = dx(MOVES[a]), my = dy(MOVES[a]);
            for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++)
                to[a * n + j * nx + i] = Math.max(0, Math.min(ny - 1, j + my)) * nx + Math.max(0, Math.min(nx - 1, i + mx));
        }
        float[] v = va, w = vb;
        for (int a = 0; a < 9; a++) System.arraycopy(dangerAt[steps], 0, v, a * n, n);
        for (int k = steps - 1; k >= 1; k--) {
            float[] o = v;
            v = w;
            w = o;
            System.arraycopy(w, 0, least, 0, n);
            for (int a = 1; a < 9; a++) for (int q = 0, b = a * n; q < n; q++, b++) if (w[b] < least[q]) least[q] = w[b];
            float[] c = dangerAt[k];
            for (int a = 0; a < 9; a++) {
                float late = a == 0 ? LATE0 : LATE;
                for (int q = 0, b = a * n; q < n; q++, b++) {
                    int e = to[b];
                    float same = w[a * n + e], other = least[e] * (1 - late) + same * late + 0.12f;
                    float h = c[q], rest = Math.min(same, other);
                    v[b] = h + rest;
                }
            }
        }
        int home = ly * nx + lx, old = 0;
        for (int a = 0; a < 9; a++) if (MOVES[a] == down) old = a;
        float same = v[old * n + home], best = same, late = old == 0 ? LATE0 : LATE;
        int take = down;
        for (int a = 0; a < 9; a++) {
            if (a == old) continue;
            float c = v[a * n + home] * (1 - late) + same * late + 0.4f;
            if (c < best) {
                best = c;
                take = MOVES[a];
            }
        }
        danger = best;
        return take;
    }

    private static final float LATE0 = 0.25f, LATE = 0.38f;
    private int[] to = new int[0];
    private float[] va = new float[0], vb = va, least = va;

    private static final float CENTER = 0.012f;
    /** Радиусы: попадание, почти попадание, впритык, рядом. */
    private static final float[] WIDE = {7.5f, 9.5f, 12.5f, 17}, TIGHT = {3, 5, 7.5f, 11};
    private float[] NEAR = WIDE;
    private int[] xa = new int[0], xb = xa, ya = xa, yb = xa;
    private final float[][] dangerAt = new float[FAR + 1][0];
    private long seenAt;
    private int strip;
    /** Если телефон не успевает, заглядываем не так далеко. */
    int far = FAR;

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
        b.append(" W").append(spent).append(" V").append(Math.round(speed)).append(" L").append(Math.round(latency * 1000)).append(" r").append(redCells).append(" T").append(tick);
        if (hub) b.append(" HUB").append(Math.round(hubY)).append(',').append(Math.round(hubSpeed)).append(',').append(Math.round(hubTurn * 100)).append(',').append(Math.round(hubFit * 100));
        if (form) b.append(" F").append(Math.round(Math.toDegrees(fa))).append(',').append(Math.round(fr)).append(',').append(Math.round(front)).append(',').append(fs).append(',').append(free.size());
        if (zoned()) b.append(" Z").append(Math.round(warn[0])).append(',').append(Math.round(warn[1]));
        if (things.size() > 6 && !same) mask(b);
        for (Thing t : things)
            b.append('|').append(Math.round(t.x0)).append(',').append(Math.round(t.x1)).append(',').append(Math.round(t.y0)).append(',').append(Math.round(t.y1))
                    .append('@').append(Math.round(t.vx)).append(',').append(Math.round(t.vy)).append(t.known ? "" : "?").append(t.lane > 0 ? "L" + t.lane : "");
        return b.toString();
    }
}
