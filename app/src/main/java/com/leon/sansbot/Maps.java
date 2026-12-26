package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;

/**
 * Карты атак с платформами, снятые с записей боёв. Мир там едет влево и всегда одинаковый,
 * поэтому по паре видимых платформ понятно, что приедет из-за правого края.
 */
final class Maps {
    /** {вид, x0, x1, верх, низ}: x - клетки вдоль мира, верх и низ - высота над полом. */
    static final int[][] LOW = low(), HIGH = high();

    private static int[][] low() {
        List<int[]> m = new ArrayList<>();
        int p = Comp.PLATFORM;
        m.add(new int[]{p, 14, 39, 27, 0});
        m.add(new int[]{p, 72, 84, 41, 0});
        m.add(new int[]{1, 101, 105, 64, 50});
        m.add(new int[]{p, 123, 135, 34, 0});
        m.add(new int[]{p, 151, 163, 57, 0});
        m.add(new int[]{1, 155, 159, 50, 0});
        m.add(new int[]{p, 164, 189, 27, 0});
        m.add(new int[]{p, 349, 386, 27, 0});
        m.add(new int[]{p, 423, 435, 47, 0});
        m.add(new int[]{1, 438, 442, 53, 0});
        return m.toArray(new int[0][]);
    }

    private static int[][] high() {
        List<int[]> m = new ArrayList<>();
        int[] h = {24, 24, 24, 24, 24, 24, 36, 36, 36, 36, 36, 36, 36, 36, 92, 92, 92, 92, 92, 92, 65, 65, 65, 72, 82, 90, 97, 101, 101, 123, 96, 93, 86, 86, 86, 86, 97, 97, 97, 97, 97, 97, 93, 85, 21, 21, 21, 21, 21, 21, 21, 21};
        for (int i = 0; i < h.length; i++) m.add(new int[]{1, i * 12, i * 12 + 4, h[i], 0});
        // под конец кости и сверху, а потом узкий ход между рядами
        int[] top = {133, 133, 128, 128, 122, 41, 41, 41, 41, 41};
        for (int i = 0; i < top.length; i++) m.add(new int[]{1, 503 + i * 12, 507 + i * 12, 144, top[i]});
        int[][] p = {{26, 50, 33}, {87, 111, 45}, {189, 213, 102}, {236, 261, 77}, {236, 261, 41}, {395, 420, 98}, {448, 473, 105}, {525, 550, 31}};
        for (int[] q : p) m.add(new int[]{Comp.PLATFORM, q[0], q[1], q[2], 0});
        return m.toArray(new int[0][]);
    }

    static final int RING = 9;
    static final int LAST = 61;
    /** Лес кончился: платформ больше нет, осталась одна кость. */
    static final float TAIL = -545, END = -735;

    static float last(float off) { return 110 + (off + 587) * 1.5f; }

    // шары качаются вверх-вниз и чуть отстают от мира: {сдвиг мира, x, верхний край от верха рамки}
    private static final int[][] R1 = {{-50, 236, 39}, {-63, 235, 39}, {-75, 232, 35}, {-81, 231, 31}, {-87, 229, 26}, {-93, 229, 21}, {-101, 227, 14},
            {-107, 225, 10}, {-114, 223, 5}, {-121, 222, 4}, {-130, 220, 6}, {-141, 219, 11}, {-147, 217, 16}, {-155, 216, 22}, {-163, 215, 30}, {-172, 213, 36}, {-185, 210, 39}};
    private static final int[][] R2 = {{-100, 287, 26}, {-111, 285, 35}, {-125, 282, 39}, {-135, 280, 35}, {-141, 279, 31}, {-147, 277, 26}, {-153, 277, 21},
            {-161, 275, 14}, {-172, 272, 7}, {-185, 270, 4}, {-201, 267, 11}, {-221, 268, 24}, {-227, 266, 30}, {-235, 265, 35}, {-245, 263, 39}, {-259, 260, 35}};

    /** Всё, что есть в мире, когда нулевая точка карты стоит в клетке off рамки: {вид, x0, x1, верх, низ} уже в клетках рамки по x. */
    static List<float[]> world(int[][] m, float off) {
        List<float[]> r = new ArrayList<>();
        for (int[] i : m) if (off + i[2] > -60 && off + i[1] < 300) r.add(new float[]{i[0], off + i[1], off + i[2], i[3], i[4]});
        if (m == LOW) {
            // нижний забор едет медленнее платформ
            for (int i = 0; i < 48; i++) {
                float x = 6.75f + 0.75f * off + 7.6f * i;
                if (x > -10 && x < 300) r.add(new float[]{1, x, x + 4, 13, 0});
            }
            ring(r, R1, off);
            ring(r, R2, off);
            // две кости сверху едут почти вдвое быстрее мира: одна навстречу, другая вдогонку
            float a = 157 + (off + 61) * 1.81f, b = 19 - (off + 310) * 1.81f;
            if (a > -10 && a < 300) r.add(new float[]{1, a, a + 4, 64, 53});
            if (b > -10 && b < 190) r.add(new float[]{1, b, b + 4, 64, 53});
        } else {
            // последняя большая кость едет в полтора раза быстрее леса
            float a = last(off);
            if (a > -10 && a < 300) r.add(new float[]{1, a, a + 4, LAST, 0});
        }
        return r;
    }

    private static void ring(List<float[]> r, int[][] t, float off) {
        for (int i = 0; i + 1 < t.length; i++)
            if (off <= t[i][0] && off > t[i + 1][0]) {
                float f = (t[i][0] - off) / (t[i][0] - t[i + 1][0]);
                float x = off + t[i][1] + (t[i + 1][1] - t[i][1]) * f, y = t[i][2] + (t[i + 1][2] - t[i][2]) * f;
                // это не помощь, а ловушка: во всех записях касание стоило 20 HP. Бьёт только серединка
                r.add(new float[]{1, x + 2, x + 4, 62 - y, 60 - y});
            }
    }

    /** Высота рамки: в «лесу» она на ходу вырастает. */
    static float top(int[][] m, float off, int now) {
        if (m == LOW) return 64;
        return Math.max(now, Math.max(64, Math.min(144, 64 + ((Route.START - off) / 2 - 82) * 8)));
    }

    int which() { return map == LOW ? 0 : 1; }

    float off() { return off; }

    private int[][] map;
    private float off;
    private long at;
    private int sure;

    void reset() {
        map = null;
        sure = 0;
    }

    /** Платформы двух карт стоят на разной высоте, спутать их нельзя, поэтому верим сразу. */
    boolean known() { return map != null && sure >= 1; }

    boolean tail() { return known() && map == HIGH && off < TAIL && off > END; }

    /** Дорисовывает к кадру то, чего ещё не видно. */
    List<Comp> beyond(Scene s, long now) {
        List<Comp> r = new ArrayList<>();
        find(s, now);
        if (!known()) return r;
        for (float[] i : world(map, off)) {
            int x0 = Math.round(i[1]), x1 = Math.round(i[2]);
            if (i[0] != RING && x0 < s.w - 5 || x0 > s.w + 105) continue;
            Comp c = new Comp();
            c.type = (int) i[0];
            c.x0 = x0;
            c.x1 = x1;
            c.y0 = Math.max(0, s.h - (int) i[3]);
            c.y1 = c.type == Comp.PLATFORM ? c.y0 : s.h - 1 - (int) i[4];
            c.vx = s.scroll;
            c.known = true;
            r.add(c);
        }
        return r;
    }

    private void find(Scene s, long now) {
        List<Comp> p = new ArrayList<>();
        for (Comp c : s.comps) if (c.type == Comp.PLATFORM && c.x0 > 1 && (c.x1 < s.w - 2 || c.x0 > s.w + 5) && c.w() > 8) p.add(c);
        if (map != null) off += s.scroll * Math.min(1200, now - at) / 1000f;
        at = now;
        float top = 0, to = 0;
        int[][] tm = null;
        for (int[][] m : s.h < 80 ? new int[][][]{LOW, HIGH} : new int[][][]{HIGH}) {
            float best = 0, bo = 0;
            for (Comp c : p)
                for (int[] i : m) {
                    if (i[0] != Comp.PLATFORM || !same(c, i, s.h)) continue;
                    float o = c.x0 - i[1], n = map == m && Math.abs(o - off) < 6 ? 1.5f : 0;
                    for (Comp d : p) for (int[] j : m) if (j[0] == Comp.PLATFORM && same(d, j, s.h) && Math.abs(d.x0 - j[1] - o) < 3) n++;
                    if (n > best) {
                        best = n;
                        bo = o;
                    }
                }
            if (best > top) {
                top = best;
                to = bo;
                tm = m;
            }
        }
        if (tm == null && map == HIGH && off < TAIL) {
            // платформ уже нет - время узнаём по самой кости
            for (Comp c : s.comps) {
                if (c.type != Comp.WHITE || c.x0 < 3 || c.x1 > s.w - 3 || Math.abs(s.h - LAST - c.y0) > 1 || c.y1 < s.h - 3 || c.w() > 6) continue;
                float o = (c.x0 - 110) / 1.5f - 587;
                if (Math.abs(o - off) < 45) off = o;
            }
        }
        if (tm == null) {
            if (p.size() > 0) sure = Math.max(0, sure - 1);
        } else if (map == tm && Math.abs(to - off) < 6) {
            off = to;
            sure = Math.min(30, sure + 1);
        } else if (--sure < 0) {
            map = tm;
            off = to;
            sure = top >= 2 ? 3 : 1;
        }
    }

    private static boolean same(Comp c, int[] i, int h) {
        if (Math.abs(h - i[3] - c.y0) > 2) return false;
        int w = c.x1 - c.x0, m = i[2] - i[1];
        // только выезжает из-за правого края картинки: ширину ещё не видно, хватит высоты
        return Math.abs(w - m) <= 2 || c.x1 >= 236 && w < m;
    }
}
