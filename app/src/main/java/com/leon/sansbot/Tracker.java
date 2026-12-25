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
        }
        prev = s.comps;

        match(prevB, s.blasters, now, 9999, 9999, false);
        prevB = s.blasters;
        for (Comp b : s.blasters) {
            // то, что висело на экране с самого начала хода, - надписи, а не бластеры
            if (b.born - firstSeen < 120) continue;
            addBeam(s, b, now);
        }
    }

    /** Две кости проезжают друг сквозь друга и сливаются в одно пятно - ведём каждую по памяти. */
    private void splitMerged(Scene s, long now) {
        for (int i = s.comps.size() - 1; i >= 0; i--) {
            Comp c = s.comps.get(i);
            List<Comp> in = new ArrayList<>();
            for (Comp o : prev) {
                if (o.type != c.type || !o.known || o.hn < 3) continue;
                float dt = (now - o.ht[o.hn - 1]) / 1000f;
                float px = o.vx * dt, py = o.vy * dt;
                if (o.x0 + px <= c.x1 + 1 && o.x1 + px >= c.x0 - 1 && o.y0 + py <= c.y1 + 1 && o.y1 + py >= c.y0 - 1) in.add(o);
            }
            if (in.size() < 2) continue;
            boolean cross = false;
            for (Comp o : in) cross |= Math.abs(o.vx - in.get(0).vx) + Math.abs(o.vy - in.get(0).vy) > 25;
            if (!cross) continue;
            s.comps.remove(i);
            for (Comp o : in) s.comps.add(ghost(o, now));
        }
    }

    private static Comp ghost(Comp o, long now) {
        float dt = (now - o.ht[0]) / 1000f;
        // положение считаем от начала истории, чтобы не копить ошибку округления
        int dx = Math.round(o.hx[0] + o.vx * dt - (o.x0 + o.x1) / 2f);
        int dy = Math.round(o.hy[0] + o.vy * dt - (o.y0 + o.y1) / 2f);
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
        return g;
    }

    private static void addBeam(Scene s, Comp b, long now) {
        float cx = (b.x0 + b.x1) / 2f, cy = (b.y0 + b.y1) / 2f;
        float vx = b.vx * 0.12f, vy = b.vy * 0.12f;
        cx += vx;
        cy += vy;
        float start = Math.max(0f, 0.35f - (now - b.born) / 1000f);
        boolean inX = cx > -6 && cx < s.w + 6, inY = cy > -6 && cy < s.h + 6;
        float dx, dy, half;
        if (inY && !inX) {
            dx = cx < 0 ? 1 : -1; dy = 0;
            half = b.h() * 0.40f;
        } else if (inX && !inY) {
            dx = 0; dy = cy < 0 ? 1 : -1;
            half = b.w() * 0.40f;
        } else {
            // диагональный: целится примерно туда, где было сердце
            if (b.hn == 0 || !s.hasSoul) return;
            dx = s.sx - cx; dy = s.sy - cy;
            float l = (float) Math.hypot(dx, dy);
            if (l < 1) return;
            dx /= l; dy /= l;
            half = Math.min(b.w(), b.h()) * 0.35f;
        }
        s.beams.add(new float[]{cx, cy, dx, dy, half, start, b.type});
    }

    private static void match(List<Comp> old, List<Comp> cur, long now, int w, int h, boolean clip) {
        boolean[] used = new boolean[old.size()];
        for (Comp c : cur) {
            int bi = -1;
            float bd = 13;
            for (int i = 0; i < old.size(); i++) {
                Comp o = old.get(i);
                if (used[i] || o.type != c.type) continue;
                float dt = o.hn == 0 ? 0 : (now - o.ht[o.hn - 1]) / 1000f;
                float px = o.known ? o.vx * dt : 0, py = o.known ? o.vy * dt : 0;
                float dl = Math.abs(c.x0 - o.x0 - px), dr = Math.abs(c.x1 - o.x1 - px);
                float du = Math.abs(c.y0 - o.y0 - py), dd = Math.abs(c.y1 - o.y1 - py);
                float d = Math.min(dl, dr) + Math.min(du, dd) + 0.3f * (Math.max(dl, dr) + Math.max(du, dd));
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
                c.known = true;
            }
        }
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
