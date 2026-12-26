package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;

/** Следит за предметами от кадра к кадру и измеряет скорость. */
final class Tracker {
    private List<Comp> prev = new ArrayList<>(), prevB = new ArrayList<>();
    private long firstSeen;
    private int lastW, lastH;
    private boolean had;

    void reset() {
        prev = new ArrayList<>();
        prevB = new ArrayList<>();
        scroll = 0;
        had = false;
    }

    void update(Scene s, long now) {
        if (!had) {
            had = true;
            firstSeen = now;
        }
        if (Math.abs(s.w - lastW) > 1 || Math.abs(s.h - lastH) > 1) prev.clear();
        lastW = s.w;
        lastH = s.h;
        splitMerged(s, now);
        match(prev, s.comps, now, s.w, s.h, true);
        // новым предметам даём скорость соседей
        for (Comp c : s.comps) {
            if (c.known) continue;
            float bestD = 1e9f;
            for (Comp o : s.comps) {
                if (!o.known || (Math.abs(o.vx) < 8 && Math.abs(o.vy) < 8)) continue;
                boolean rowMate = Math.abs(o.y0 - c.y0) <= 3 || Math.abs(o.y1 - c.y1) <= 3;
                boolean colMate = Math.abs(o.x0 - c.x0) <= 3 || Math.abs(o.x1 - c.x1) <= 3;
                if (!rowMate && !colMate) continue;
                float d = Math.abs(o.x0 - c.x0) + Math.abs(o.y0 - c.y0);
                if (d < bestD) {
                    bestD = d;
                    c.vx = o.vx;
                    c.vy = o.vy;
                }
            }
            // только что появилась у края - значит, едет внутрь
            if (c.x0 <= 6 && c.x1 < s.w / 2) c.vx = Math.abs(c.vx);
            else if (c.x1 >= s.w - 7 && c.x0 > s.w / 2) c.vx = -Math.abs(c.vx);
        }
        scroll(s);
        prev = s.comps;

        match(prevB, s.blasters, now, 9999, 9999, false);
        prevB = s.blasters;
        for (Comp b : s.blasters) {
            // то, что висело на экране с самого начала хода, - надписи, а не бластеры
            if (b.born - firstSeen < 120) continue;
            if (b.h() > 80 && b.w() > 40) {
                // гиганта видно издалека, и бежать от него надо сразу
                addBeam(s, b, now);
                continue;
            }
            // пока летит и крутится, неизвестно, куда он встанет
            if (b.hn < 3) continue;
            float dt = (b.ht[b.hn - 1] - b.ht[b.hn - 3]) / 1000f;
            float go = Math.abs(b.hx[b.hn - 1] - b.hx[b.hn - 3]) + Math.abs(b.hy[b.hn - 1] - b.hy[b.hn - 3]);
            if (dt <= 0 || go / dt > 45) continue;
            addBeam(s, b, now);
        }
    }

    private float scroll;

    /** На атаках с платформами едет весь мир целиком. По одной кости частого забора скорость не понять. */
    private void scroll(Scene s) {
        if (!s.blue || s.grav != Scene.DOWN) {
            scroll = 0;
            return;
        }
        List<Float> v = new ArrayList<>();
        int low = 0;
        for (Comp c : s.comps) {
            if (c.type == Comp.PLATFORM && c.known && c.hn >= 3 && c.x0 > 0) v.add(c.vx);
            if (c.type == Comp.WHITE && c.w() <= 6 && c.h() < 28 && c.y1 >= s.h - 2) low++;
        }
        if (s.platforms && s.w > 170 && s.w < 190) {
            // в этой рамке мир всегда едет с одной скоростью: ждать замера незачем, карта нужна с первого кадра
            scroll = -60;
        } else if (v.size() > 0) {
            java.util.Collections.sort(v);
            float m = v.get(v.size() / 2);
            if (m > -85 && m < -45) scroll = -60;
            else if (scroll == 0 && m < -20) scroll = 0;
        } else if (!s.platforms && low >= 4 && s.w > 170 && s.w < 190) scroll = -60;
        else if (!s.platforms && low < 4) scroll = 0;
        s.scroll = scroll;
        if (scroll == 0) return;
        for (Comp c : s.comps) {
            c.vx = scroll;
            c.vy = 0;
            c.known = true;
        }
    }

    /** Две кости проезжают друг сквозь друга и сливаются в одно пятно - ведём каждую по памяти. */
    private void splitMerged(Scene s, long now) {
        // каждую прежнюю кость можно вспомнить только один раз за кадр, иначе они размножаются
        java.util.Set<Comp> done = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int i = s.comps.size() - 1; i >= 0; i--) {
            Comp c = s.comps.get(i);
            List<Comp> in = new ArrayList<>();
            for (Comp o : prev) {
                if (o.type != c.type || !o.known || o.hn < 3 || o.ghost > 9 || done.contains(o)) continue;
                float dt = (now - o.ht[o.hn - 1]) / 1000f;
                float px = o.vx * dt, py = o.vy * dt;
                if (o.x0 + px <= c.x1 + 1 && o.x1 + px >= c.x0 - 1 && o.y0 + py <= c.y1 + 1 && o.y1 + py >= c.y0 - 1) in.add(o);
            }
            if (in.size() == 1 && c.type == Comp.WHITE && in.get(0).w() <= 9 && c.w() > in.get(0).w() + 1 && c.w() <= 14
                    && Math.abs(in.get(0).vx) > 15) {
                // знакомая кость уезжает, а навстречу в то же место въезжает новая - отделяем новую
                Comp g = ghost(in.get(0), now), r = rest(c, g);
                if (r != null && r.n >= 5 && inside(g, s)) {
                    done.add(in.get(0));
                    s.comps.set(i, g);
                    s.comps.add(r);
                }
                continue;
            }
            if (in.size() < 2) continue;
            boolean cross = false;
            for (Comp o : in) cross |= Math.abs(o.vx - in.get(0).vx) + Math.abs(o.vy - in.get(0).vy) > 25;
            if (!cross) continue;
            s.comps.remove(i);
            for (Comp o : in) {
                done.add(o);
                Comp g = ghost(o, now);
                if (inside(g, s)) s.comps.add(g);
            }
        }
    }

    private static Comp rest(Comp c, Comp g) {
        Comp r = new Comp();
        r.type = c.type;
        r.born = c.born;
        int[] xs = new int[c.n], ys = new int[c.n];
        r.x0 = r.y0 = 9999;
        r.x1 = r.y1 = -9999;
        for (int k = 0; k < c.n; k++) {
            int x = c.xs[k], y = c.ys[k];
            if (x >= g.x0 && x <= g.x1) continue;
            xs[r.n] = x;
            ys[r.n++] = y;
            r.x0 = Math.min(r.x0, x); r.x1 = Math.max(r.x1, x);
            r.y0 = Math.min(r.y0, y); r.y1 = Math.max(r.y1, y);
        }
        if (r.n == 0) return null;
        r.xs = java.util.Arrays.copyOf(xs, r.n);
        r.ys = java.util.Arrays.copyOf(ys, r.n);
        return r;
    }

    private static Comp ghost(Comp o, long now) {
        float dt = (now - o.ht[0]) / 1000f;
        // положение считаем от начала истории, чтобы не копить ошибку округления
        int dx = Math.round(o.hx[0] + o.vx * dt - (o.x0 + o.x1) / 2f);
        // кость, которая едет вбок, вверх-вниз не прыгает
        int dy = Math.abs(o.vx) > 25 ? 0 : Math.round(o.hy[0] + o.vy * dt - (o.y0 + o.y1) / 2f);
        Comp g = new Comp();
        g.type = o.type;
        g.n = o.n;
        g.xs = new int[o.n];
        g.ys = new int[o.n];
        for (int k = 0; k < o.n; k++) {
            g.xs[k] = o.xs[k] + dx;
            g.ys[k] = o.ys[k] + dy;
        }
        g.x0 = o.x0 + dx; g.x1 = o.x1 + dx;
        g.y0 = o.y0 + dy; g.y1 = o.y1 + dy;
        g.born = o.born;
        g.ghost = o.ghost + 1;
        return g;
    }

    private static boolean inside(Comp c, Scene s) {
        return c.x1 >= 0 && c.y1 >= 0 && c.x0 < s.w && c.y0 < s.h;
    }

    private static void addBeam(Scene s, Comp b, long now) {
        float cx = (b.x0 + b.x1) / 2f, cy = (b.y0 + b.y1) / 2f;
        float start = Math.max(0f, (b.h() > 80 ? 0.7f : 0.35f) - (now - b.born) / 1000f);
        boolean inX = cx > -6 && cx < s.w + 6, inY = cy > -6 && cy < s.h + 6;
        float dx, dy, half;
        if (b.h() > 80 || inY && !inX) {
            dx = cx < 0 ? 1 : -1; dy = 0;
            // гигантский всегда оставляет щель у самого края
            if (b.h() > 80) {
                // гигант заливает всё, кроме самой кромки сверху и снизу
                cy = (s.h - 1) / 2f;
                half = s.h / 2f - 7;
            } else half = b.h() * 0.40f;
        } else if (inX && !inY) {
            dx = 0; dy = cy < 0 ? 1 : -1;
            half = b.w() > 60 ? Math.min(b.w() * 0.47f, Math.max(cx, s.w - cx) - 9) : b.w() * 0.40f;
        } else {
            // угловой: стреляет через середину рамки
            dx = s.w / 2f - cx; dy = s.h / 2f - cy;
            float l = (float) Math.hypot(dx, dy);
            if (l < 1) return;
            dx /= l; dy /= l;
            half = Math.min(b.w(), b.h()) * 0.35f;
        }
        s.beams.add(new float[]{cx, cy, dx, dy, half, start, b.type});
    }

    private static void match(List<Comp> old, List<Comp> cur, long now, int w, int h, boolean clip) {
        boolean[] used = new boolean[old.size()];
        float group = clip ? groupShift(old, cur, w, h) : Float.NaN;
        for (Comp c : cur) {
            int bi = -1;
            float bd = 13;
            for (int i = 0; i < old.size(); i++) {
                Comp o = old.get(i);
                if (used[i] || o.type != c.type) continue;
                float dt = o.hn == 0 ? 0 : (now - o.ht[o.hn - 1]) / 1000f;
                float px = o.known ? o.vx * dt : 0, py = o.known ? o.vy * dt : 0;
                if (!Float.isNaN(group)) px = group;
                float dl = Math.abs(c.x0 - o.x0 - px), dr = Math.abs(c.x1 - o.x1 - px);
                float du = Math.abs(c.y0 - o.y0 - py), dd = Math.abs(c.y1 - o.y1 - py);
                float fy = clip ? Math.abs(freeDiff(o.y0, o.y1, c.y0, c.y1, h) - py) : 0;
                float d = Math.min(dl, dr) + Math.min(du, dd) + 0.5f * fy + 0.3f * (Math.max(dl, dr) + Math.max(du, dd));
                if (d < bd) {
                    bd = d;
                    bi = i;
                }
            }
            float mx = free(c.x0, c.x1, w, clip), my = free(c.y0, c.y1, h, clip);
            if (bi >= 0) {
                Comp o = old.get(bi);
                used[bi] = true;
                c.born = o.born;
                // если край упёрся в стенку, старую историю этой оси пересчитываем от того же края
                float fx = shift(o.x0, o.x1, c.x0, c.x1, w, clip), fy = shift(o.y0, o.y1, c.y0, c.y1, h, clip);
                int from = o.hn == c.hx.length ? 1 : 0;
                float ox = o.hx[o.hn - 1], oy = o.hy[o.hn - 1];
                // раньше принимали эту кость за соседнюю - старая история врёт
                float gone = (now - o.ht[o.hn - 1]) / 1000f;
                if (!Float.isNaN(group) && o.known && Math.abs(o.vx * gone - group) > 2.5f) from = o.hn - 1;
                for (int k = from; k < o.hn; k++) {
                    c.hx[c.hn] = o.hx[k] - ox + mx - fx;
                    c.hy[c.hn] = o.hy[k] - oy + my - fy;
                    c.ht[c.hn++] = o.ht[k];
                }
            }
            c.hx[c.hn] = mx;
            c.hy[c.hn] = my;
            c.ht[c.hn++] = now;
            if (c.hn >= 2 && now > c.ht[0]) {
                c.vx = slope(c.hx, c.ht, c.hn);
                c.vy = slope(c.hy, c.ht, c.hn);
                if (Math.abs(c.vx) < 5) c.vx = 0;
                if (Math.abs(c.vy) < 5) c.vy = 0;
                if (clip && Math.abs(c.vx) > 40 && Math.abs(c.vy) < 40) c.vy = 0;
                c.known = true;
            }
        }
    }

    /** Насколько отличается незажатый стенкой край. */
    private static float freeDiff(int oa, int ob, int a, int b, int size) {
        return shift(oa, ob, a, b, size, true);
    }

    /**
     * Частый забор одинаковых костей: за кадр он уезжает почти на свой шаг, и по одной кости не понять, куда.
     * Поэтому сдвигаем весь забор целиком и смотрим, когда совпадут и места, и высоты.
     */
    private static float groupShift(List<Comp> old, List<Comp> cur, int w, int h) {
        if (cur.size() < 3 || old.size() < 3) return Float.NaN;
        float best = 1e9f, at = 0;
        for (int dx = -12; dx <= 12; dx++) {
            float sum = 0;
            int n = 0;
            for (Comp c : cur) {
                if (c.x0 <= 0 || c.x1 >= w - 1 || c.type == Comp.PLATFORM) continue;
                // кость могла только что появиться у края - её не с чем сравнить
                if (c.x0 - dx < 2 || c.x1 - dx > w - 3) continue;
                float b = 6;
                for (Comp o : old) {
                    if (o.type != c.type) continue;
                    float e = Math.min(Math.abs(c.x0 - o.x0 - dx), Math.abs(c.x1 - o.x1 - dx))
                            + Math.abs(freeDiff(o.y0, o.y1, c.y0, c.y1, h));
                    if (e < b) b = e;
                }
                sum += b;
                n++;
            }
            if (n < 2) continue;
            sum = sum / n + Math.abs(dx) * 0.005f;
            if (sum < best) {
                best = sum;
                at = dx;
            }
        }
        return best < 0.6f ? at : Float.NaN;
    }

    private static float free(int a, int b, int size, boolean clip) {
        return (a + b) / 2f;
    }

    /** На сколько сдвинулся предмет по одной оси, не считая края, обрезанного рамкой. */
    private static float shift(int oa, int ob, int a, int b, int size, boolean clip) {
        boolean ca = clip && (a <= 0 || oa <= 0), cb = clip && (b >= size - 1 || ob >= size - 1);
        if (ca && cb) return 0;
        if (ca) return b - ob;
        if (cb) return a - oa;
        return (a - oa + b - ob) / 2f;
    }

    private static float slope(float[] v, long[] t, int n) {
        double mt = 0, mv = 0;
        for (int i = 0; i < n; i++) {
            mt += t[i] - t[0];
            mv += v[i];
        }
        mt /= n;
        mv /= n;
        double a = 0, b = 0;
        for (int i = 0; i < n; i++) {
            double q = t[i] - t[0] - mt;
            a += q * (v[i] - mv);
            b += q * q;
        }
        return b < 1e-9 ? 0 : (float) (a / b * 1000);
    }
}
