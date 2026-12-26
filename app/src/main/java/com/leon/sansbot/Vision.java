package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;

/** Ищет на кадре рамку боя, сердце, кости, платформы и бластеры. */
final class Vision {
    static final int NONE = 0, WHITE = 1, CYAN = 2, ORANGE = 3, GREEN = 4, SRED = 5, SBLUE = 6;

    private int gw, gh;
    private byte[] g = new byte[0];
    private int[] mark = new int[0], stack = new int[0];
    private int stamp;
    private int[] lastBox;
    private int lastBoxAge;
    /** Последняя высокая узкая рамка, в которой точно было сердце. */
    private int[] good;
    private long goodAt;
    /** В рамке, которую нашёл findBox, есть сердце. */
    private boolean boxSoul;
    private int grav = -1, turned = -1;
    private long restSince = -1;

    static int classify(int c) {
        int r = c >> 16 & 255, gr = c >> 8 & 255, b = c & 255;
        // верхняя линия платформы тонкая и тёмная, на полупикселе она ещё тускнее
        if (gr > 66 && r < gr * 0.7f && b < gr * 0.7f) return GREEN;
        if (Math.max(r, Math.max(gr, b)) < 95) return NONE;
        // белое в игре - ровно серое; оттенки бывают только у посторонних окошек
        if (r > 175 && gr > 175 && b > 175 && Math.max(r, Math.max(gr, b)) - Math.min(r, Math.min(gr, b)) <= 14) return WHITE;
        if (r > 85 && gr < r * 0.33f && b < r * 0.33f) return SRED;
        if (b > 110 && r < 70 && gr < b * 0.52f) return SBLUE;
        if (b > 150 && gr > 120 && r < 150 && b - r > 70) return CYAN;
        if (r > 190 && gr > 80 && gr < 215 && b < 110) return ORANGE;
        return NONE;
    }

    Scene look(Frame f, long now) {
        Scene s = new Scene();
        float cs = f.h / 240f;
        gw = (int) (f.w / cs);
        gh = 240;
        int n = gw * gh;
        if (g.length != n) {
            g = new byte[n];
            mark = new int[n];
            stack = new int[n];
        }
        // игра занимает 4:3 посередине; слева от неё - панелька самого бота, её не читаем
        int gx0 = gw / 2 - gh * 2 / 3, gx1 = gw / 2 + gh * 2 / 3 + 20;
        for (int y = 0; y < gh; y++) {
            int py = (int) ((y + 0.5f) * cs);
            for (int x = 0; x < gw; x++) g[y * gw + x] = x < gx0 || x > gx1 ? NONE : (byte) classify(f.get((int) ((x + 0.5f) * cs), py));
        }
        // рамка та же, что и была? Линию могут закрывать цифры урона, обводка сердца, лучи - это не страшно
        // lastBox остаётся такой, какой её нашли целиком: сдвиг от тряски не копится
        int[] box = lastBox == null ? null : same(lastBox, 3);
        boolean kept = box != null;
        if (!kept && good != null && now - goodAt < 2500) {
            // высокая рамка с пушками: выстрел трясёт экран, а в узоре на морде легко увидеть «рамку»
            box = same(good, 8);
            if (box != null) lastBox = good;
            kept = box != null;
        }
        if (box == null) box = findBox(0);
        if (box == null || !boxSoul) {
            // линию рамки перечеркнула цифра урона - ищем ещё раз, прощая дырки
            int[] b = findBox(14);
            if (b != null && (box == null || boxSoul)) box = b;
            else boxSoul = false;
        }
        if (!kept && !boxSoul && good != null && now - goodAt < 2500) {
            box = lastBox = good;
            kept = true;
        }
        if (box == null && lastBox != null && lastBoxAge < 12) {
            box = lastBox;
            lastBoxAge++;
        } else if (box != null) {
            if (!kept) lastBox = box;
            lastBoxAge = 0;
        }
        if (box == null) return s;
        s.hasBox = true;
        s.bx = box[0]; s.by = box[1];
        s.w = box[2] - box[0] + 1; s.h = box[3] - box[1] + 1;

        findSoul(s, now);
        if (s.hasSoul && s.blue && (s.h > 140 && s.h < 172 && s.w < 100 || s.h > 83 && s.h < 90 && s.w > 83 && s.w < 91) || s.hasSoul && !s.blue && s.w > 131 && s.w < 139 && s.h > 61 && s.h < 67) {
            if (!kept) good = box;
            else if (good == null) good = lastBox;
            goodAt = now;
        } else if (s.hasSoul) good = null;
        if (s.hasSoul) eraseRing(f, s, cs);
        readHp(f, s, cs);
        if (s.blue && (s.w > 170 && s.w < 190 || s.h > 130) && cs > 2.2f) thin(f, s, cs, gx1);
        stamp++;
        for (int y = s.by; y < s.by + s.h; y++)
            for (int x = s.bx; x < s.bx + s.w; x++) {
                int i = y * gw + x, t = g[i];
                if (t == NONE || t == SBLUE || mark[i] == stamp) continue;
                Comp c = fill(x, y, s.bx, s.by, s.bx + s.w - 1, s.by + s.h - 1, s.bx, s.by);
                if (c.n < 5) continue;
                c.born = now;
                if (t == SRED) {
                    // само сердце и его след от рывка - не угроза
                    if (c.w() <= 10 && c.h() <= 10) continue;
                    c.type = Comp.WHITE;
                } else c.type = t == GREEN ? Comp.PLATFORM : t;
                s.comps.add(c);
            }
        // платформы справа от рамки видно заранее - туда и надо лететь
        for (int y = s.by; y < s.by + s.h; y++)
            for (int x = s.bx + s.w + 4; x < Math.min(gw - 1, gx1 - 20); x++) {
                int i = y * gw + x;
                if (g[i] != GREEN || mark[i] == stamp) continue;
                Comp c = fill(x, y, s.bx + s.w + 3, s.by, Math.min(gw - 1, gx1 - 20), s.by + s.h - 1, s.bx, s.by);
                if (c.w() < 10 || c.h() > 6) continue;
                c.type = Comp.PLATFORM;
                c.born = now;
                s.comps.add(c);
            }
        joinPlatforms(s);
        for (Comp c : s.comps) s.platforms |= c.type == Comp.PLATFORM && c.w() >= 9;
        if (s.platforms && s.blue && s.grav == Scene.DOWN) sortRings(s);
        findBlasters(s, now);
        return s;
    }

    /** Зелёная линия платформы толщиной в одну точку экрана, а клетка - три: смотрим и соседние строки, иначе половины платформ не видно. */
    private void thin(Frame f, Scene s, float cs, int gx1) {
        int d = Math.max(1, Math.round(cs / 3));
        for (int y = s.by; y < s.by + s.h; y++) {
            int py = (int) ((y + 0.5f) * cs);
            if (py - d < 0 || py + d >= f.h) continue;
            for (int x = s.bx; x < Math.min(gw - 1, gx1 - 20); x++) {
                int i = y * gw + x;
                if (g[i] != NONE || x >= s.bx + s.w && x < s.bx + s.w + 4) continue;
                int px = (int) ((x + 0.5f) * cs);
                if (classify(f.get(px, py - d)) == GREEN || classify(f.get(px, py + d)) == GREEN) g[i] = GREEN;
            }
        }
    }

    /** Вокруг сердца игра рисует тонкую обводку (белую или голубую). Это не кость - стираем. */
    private void eraseRing(Frame f, Scene s, float cs) {
        int cx = Math.round(s.sx) + s.bx, cy = Math.round(s.sy) + s.by, d = Math.max(2, Math.round(cs));
        for (int y = Math.max(s.by, cy - 17); y <= Math.min(s.by + s.h - 1, cy + 17); y++)
            for (int x = Math.max(s.bx, cx - 17); x <= Math.min(s.bx + s.w - 1, cx + 17); x++) {
                int i = y * gw + x, t = g[i];
                if (t != WHITE && t != CYAN) continue;
                int r = Math.max(Math.abs(x - cx), Math.abs(y - cy));
                if (r < 5) continue;
                int px = (int) ((x + 0.5f) * cs), py = (int) ((y + 0.5f) * cs), n = 0;
                for (int k = 0; k < 8; k++) {
                    int qx = px + DX[k] * d, qy = py + DY[k] * d;
                    if (qx < 0 || qy < 0 || qx >= f.w || qy >= f.h) continue;
                    int q = classify(f.get(qx, qy));
                    if (q == WHITE || q == CYAN) n++;
                }
                if (n < 3) g[i] = NONE;
            }
    }

    /** Полоски здоровья трёх героев стоят под рамкой на одном и том же месте. */
    private void readHp(Frame f, Scene s, float cs) {
        float u = f.h / 720f, mid = (s.bx + s.w / 2f) * cs;
        int yellow = 0, red = 0;
        for (int c = -1; c <= 1; c++)
            for (int x = -34; x < 34; x += 2) {
                int px = Math.round(mid + (c * 294 + x) * u), py = Math.round(604 * u);
                if (px < 0 || px >= f.w || py >= f.h) return;
                int q = f.get(px, py), r = q >> 16 & 255, gr = q >> 8 & 255, b = q & 255;
                if (r > 190 && gr > 190 && b < 110) yellow++;
                else if (r > 190 && gr < 70 && b < 70) red++;
            }
        if (yellow + red > 80) s.hp = yellow;
    }

    /** На атаках с платформами мелкое круглое - это кольца рывка или само сердце в рывке, а голубое - его след. */
    private static void sortRings(Scene s) {
        for (int i = s.comps.size() - 1; i >= 0; i--) {
            Comp c = s.comps.get(i);
            boolean small = c.type == Comp.WHITE && c.w() <= 9 && c.h() >= 4 && c.h() <= 9 && c.y0 > 1 && c.y1 < s.h - 3;
            boolean line = c.type == Comp.WHITE && c.h() <= 2;
            // в башне колец нет: мелкое белое там - огоньки, и они ранят
            if (small && s.h > 130 && s.w < 130) continue;
            if (small || line || c.type == Comp.CYAN) s.comps.remove(i);
        }
    }

    /** Белая окантовка платформы - часть платформы, а не кость. */
    private static void joinPlatforms(Scene s) {
        for (int i = s.comps.size() - 1; i >= 0; i--) {
            Comp c = s.comps.get(i);
            if (c.type != Comp.WHITE) continue;
            for (Comp p : s.comps) {
                if (p.type != Comp.PLATFORM) continue;
                boolean flat = c.y1 >= p.y0 - 5 && c.y0 <= p.y1 + 5 && c.h() <= 8 && c.x0 >= p.x0 - 3 && c.x1 <= p.x1 + 3;
                boolean tall = c.x1 >= p.x0 - 5 && c.x0 <= p.x1 + 5 && c.w() <= 8 && c.y0 >= p.y0 - 3 && c.y1 <= p.y1 + 3;
                if ((flat && p.w() > p.h()) || (tall && p.h() > p.w())) {
                    s.comps.remove(i);
                    break;
                }
            }
        }
    }

    private Comp fill(int x, int y, int ax, int ay, int bx, int by, int ox, int oy) {
        byte t = g[y * gw + x];
        int sp = 0, cnt = 0;
        stack[sp++] = y * gw + x;
        mark[y * gw + x] = stamp;
        // stack используется и как очередь: прочитанные клетки остаются в начале
        while (cnt < sp) {
            int i = stack[cnt++], cx = i % gw, cy = i / gw;
            for (int d = 0; d < 8; d++) {
                int nx = cx + DX[d], ny = cy + DY[d];
                if (nx < ax || ny < ay || nx > bx || ny > by) continue;
                int j = ny * gw + nx;
                if (g[j] != t || mark[j] == stamp) continue;
                mark[j] = stamp;
                stack[sp++] = j;
            }
        }
        Comp c = new Comp();
        c.type = t;
        c.n = cnt;
        c.xs = new int[cnt]; c.ys = new int[cnt];
        c.x0 = c.y0 = 9999; c.x1 = c.y1 = -9999;
        for (int k = 0; k < cnt; k++) {
            int qx = stack[k] % gw - ox, qy = stack[k] / gw - oy;
            c.xs[k] = qx; c.ys[k] = qy;
            if (qx < c.x0) c.x0 = qx;
            if (qx > c.x1) c.x1 = qx;
            if (qy < c.y0) c.y0 = qy;
            if (qy > c.y1) c.y1 = qy;
        }
        return c;
    }

    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DY = {0, 0, 1, -1, 1, -1, 1, -1};

    /** Ищет прежнюю рамку, чуть сдвинутую тряской экрана. Каждая сторона должна быть видна хотя бы наполовину. */
    private int[] same(int[] b, int m0) {
        int[] best = null;
        float top = 0;
        for (int dy = -m0; dy <= m0; dy++)
            for (int dx = -m0; dx <= m0; dx++) {
                int x0 = b[0] + dx - 2, x1 = b[2] + dx + 2, y0 = b[1] + dy - 2, y1 = b[3] + dy + 2;
                if (x0 < 0 || y0 < 0 || x1 >= gw || y1 >= gh) continue;
                float t = line(x0, x1, y0, true), d = line(x0, x1, y1, true), l = line(y0, y1, x0, false), r = line(y0, y1, x1, false);
                float m = Math.min(Math.min(t, d), Math.min(l, r));
                // снаружи сразу за рамкой белого быть не должно, иначе это край белой заливки
                float sum = t + d + l + r - (dx == 0 && dy == 0 ? 0 : 0.35f + 0.02f * (Math.abs(dx) + Math.abs(dy)));
                if (m < 0.5f || sum <= top) continue;
                top = sum;
                best = new int[]{b[0] + dx, b[1] + dy, b[2] + dx, b[3] + dy};
            }
        return top > 2.9f ? best : null;
    }

    private float line(int a, int b, int c, boolean hor) {
        int n = 0;
        for (int i = a; i <= b; i++) if (g[hor ? c * gw + i : i * gw + c] == WHITE) n++;
        return n / (float) (b - a + 1);
    }

    /** Рамка: две длинные белые линии друг под другом, соединённые по бокам. Возвращает внутренность. */
    private int[] findBox(int hole) {
        List<int[]> runs = new ArrayList<>();
        for (int y = 20; y < gh; y++) {
            int st = -1, last = -1, n = 0;
            for (int x = 0; x <= gw + hole; x++) {
                if (x < gw && g[y * gw + x] == WHITE) {
                    if (st < 0) { st = x; n = 0; }
                    last = x;
                    n++;
                } else if (st >= 0 && x - last > hole) {
                    int len = last - st + 1;
                    if (len >= 20 && n >= len * 0.8f) runs.add(new int[]{st, last, y});
                    st = -1;
                }
            }
        }
        int[] best = null;
        boxSoul = false;
        int bestScore = -1;
        for (int i = 0; i < runs.size(); i++) {
            int[] a = runs.get(i);
            for (int j = i + 1; j < runs.size(); j++) {
                int[] b = runs.get(j);
                if (b[2] - a[2] < 18 || Math.abs(a[0] - b[0]) > 1 || Math.abs(a[1] - b[1]) > 1) continue;
                int side = 0, len = b[2] - a[2] + 1, in = 0, tot = 0;
                for (int y = a[2]; y <= b[2]; y++) {
                    if (g[y * gw + Math.max(a[0], b[0])] == WHITE) side++;
                    if (g[y * gw + Math.min(a[1], b[1])] == WHITE) side++;
                    for (int x = a[0] + 5; x < a[1] - 4; x += 3) {
                        tot++;
                        if (g[y * gw + x] == WHITE) in++;
                    }
                }
                if (side < len * 2 * 0.75f || in > tot * 0.85f) continue;
                int ax = Math.max(a[0], b[0]), bx = Math.min(a[1], b[1]), ay = a[2], by = b[2];
                int soul = 0;
                for (int y = ay; y <= by; y++)
                    for (int x = ax; x <= bx; x++) {
                        int t = g[y * gw + x];
                        if (t == SRED || t == SBLUE) soul++;
                    }
                int score = (soul >= 12 ? 1000000 : 0) + (bx - ax) * (by - ay);
                if (score > bestScore) {
                    bestScore = score;
                    boxSoul = soul >= 12;
                    best = new int[]{ax + 3, ay + 3, bx - 3, by - 3};
                }
            }
        }
        return best;
    }

    private int slow, slowLook = -1;

    private void findSoul(Scene s, long now) {
        stamp++;
        Comp best = null;
        int m = 1;
        for (int y = s.by - m; y < s.by + s.h + m; y++)
            for (int x = s.bx - m; x < s.bx + s.w + m; x++) {
                int i = y * gw + x, t = g[i];
                if ((t != SRED && t != SBLUE) || mark[i] == stamp) continue;
                Comp c = fill(x, y, s.bx - m, s.by - m, s.bx + s.w - 1 + m, s.by + s.h - 1 + m, s.bx, s.by);
                if (c.w() < 5 || c.h() < 5 || c.w() > 11 || c.h() > 11 || c.n < 18) continue;
                if (best == null || c.n > best.n) best = c;
            }
        if (best == null) return;
        if (best.type != SBLUE) grav = -1;
        s.hasSoul = true;
        s.blue = best.type == SBLUE;
        s.sx = (best.x0 + best.x1) / 2f;
        s.sy = (best.y0 + best.y1) / 2f;
        if (s.blue) {
            // острый кончик сердца смотрит туда, куда тянет гравитация
            int top = 0, bot = 0, lef = 0, rig = 0;
            for (int k = 0; k < best.n; k++) {
                float dx = best.xs[k] - s.sx, dy = best.ys[k] - s.sy;
                if (dy < -1.4f) top++;
                if (dy > 1.4f) bot++;
                if (dx < -1.4f) lef++;
                if (dx > 1.4f) rig++;
            }
            int v = top - bot, h = lef - rig;
            int look = Math.abs(v) >= Math.abs(h) ? (v >= 0 ? Scene.DOWN : Scene.UP) : h > 0 ? Scene.RIGHT : Scene.LEFT;
            // сердце, наполовину закрытое костью, выглядит перевёрнутым - верим только целому
            // целое сердце - всегда 8x8, 38-50 клеток. Раньше эталоном был «самый большой, что видели»:
            // одно слипшееся пятно - и до конца боя бот не замечал ни одного переворота
            boolean whole = best.n >= 38 && best.n <= 54 && best.w() >= 7 && best.w() <= 9 && best.h() >= 7 && best.h() <= 9 && Math.abs(Math.abs(v) - Math.abs(h)) >= 5;
            // переворот засчитываем, когда его видно два кадра подряд: кость может закрыть полсердца
            // сердце чуть смазано, но почти целое и упрямо смотрит в другую сторону - тоже верим, только дольше
            if (look != grav && look == slowLook && best.n >= 34 && best.w() >= 7 && best.h() >= 7) slow++;
            else slow = 0;
            slowLook = look;
            if (look == grav) turned = -1;
            else if (slow >= 4) { grav = look; turned = -1; slow = 0; }
            else if (grav < 0 && !whole && s.sx > 6 && s.sx < s.w - 7) grav = s.sy < 5 ? Scene.UP : s.sy > s.h - 6 ? Scene.DOWN : look;
            else if (grav < 0 || whole && look == turned) { grav = look; turned = -1; }
            else if (whole) turned = look;
            // проверка на здравый смысл: лежать на потолке можно, только если туда и тянет
            boolean odd = grav == Scene.DOWN && s.sy < 4.6f || grav == Scene.UP && s.sy > s.h - 5.6f;
            if (!odd) restSince = -1;
            else if (restSince < 0) restSince = now;
            else if (now - restSince > 330) {
                grav = grav == Scene.DOWN ? Scene.UP : Scene.DOWN;
                restSince = turned = -1;
            }
            s.grav = grav;
        }
    }

    /** Ровный прямой край сверху и снизу бывает у рамок и кнопок, у бластера - никогда. */
    private static boolean framed(Comp c) {
        int top = 0, bot = 0;
        for (int k = 0; k < c.n; k++) {
            if (c.ys[k] <= c.y0 + 1) top++;
            if (c.ys[k] >= c.y1 - 1) bot++;
        }
        return top > c.w() * 1.2f && bot > c.w() * 1.2f || Math.max(top, bot) > c.w() * 1.6f;
    }

    static final float MAX_DENS = 0.75f;

    private void findBlasters(Scene s, long now) {
        // рамка стоит посередине картинки игры, её ширина 320 клеток; дальше - чужое
        int mid = s.bx + s.w / 2, ax = Math.max(0, mid - 160), bx = Math.min(gw - 1, mid + 160);
        List<Comp> parts = new ArrayList<>();
        // рамку и её содержимое не трогаем
        for (int y = s.by - 4; y <= s.by + s.h + 3; y++)
            for (int x = s.bx - 4; x <= s.bx + s.w + 3; x++)
                if (x >= 0 && y >= 0 && x < gw && y < gh) mark[y * gw + x] = stamp;
        for (int y = 0; y < gh; y++)
            for (int x = ax; x <= bx; x++) {
                int i = y * gw + x, t = g[i];
                if ((t != WHITE && t != CYAN && t != ORANGE) || mark[i] == stamp) continue;
                Comp c = fill(x, y, ax, 0, bx, gh - 1, s.bx, s.by);
                if (c.w() < 13 || c.h() < 9 || c.w() > 120 || c.h() > 120 || framed(c)) continue;
                parts.add(c);
            }
        // рамка с именем героя рисуется поверх бластера и режет его надвое - склеиваем
        for (int i = 0; i < parts.size(); i++)
            for (int j = parts.size() - 1; j > i; j--) {
                Comp a = parts.get(i), b = parts.get(j);
                int gap = Math.max(a.y0, b.y0) - Math.min(a.y1, b.y1), over = Math.min(a.x1, b.x1) - Math.max(a.x0, b.x0);
                if (a.type != b.type || gap > 6 || over < 0.6f * Math.min(a.w(), b.w())) continue;
                Comp m = new Comp();
                m.type = a.type;
                m.n = a.n + b.n;
                m.xs = new int[0]; m.ys = m.xs;
                m.x0 = Math.min(a.x0, b.x0); m.x1 = Math.max(a.x1, b.x1);
                m.y0 = Math.min(a.y0, b.y0); m.y1 = Math.max(a.y1, b.y1);
                parts.set(i, m);
                parts.remove(j);
                j = parts.size();
            }
        for (Comp c : parts) {
            if (c.h() < 13) continue;
            // облачко с репликой почти сплошное, у бластера есть глаза, пасть и рваные края
            float dens = c.n / (float) (c.w() * c.h());
            if (dens < 0.2f || dens > MAX_DENS) continue;
            c.born = now;
            s.blasters.add(c);
        }
    }
}
