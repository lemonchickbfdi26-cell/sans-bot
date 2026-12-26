package com.leon.sansbot;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/** Считает таблицы Route: идёт от конца атаки к началу и для каждого места находит лучший ход. */
public class Solve {
    static final int NX = 46, NV = Route.VN, GR = NV - 1;

    public static void main(String[] a) throws Exception {
        int w = Integer.parseInt(a[0]);
        float slip = Float.parseFloat(a[1]);
        if (w == 2) { guns(slip); return; }
        int[][] m = w == 0 ? Maps.LOW : Maps.HIGH;
        int nu = w == 0 || w == 6 ? 32 : w == 3 ? 86 : 72, T = w == 0 ? 336 : w == 1 ? 450 : w == 2 ? 504 : w == 6 ? Stage.HAIL_END : 430, N = T + 40, S = NV * 2, RING = 20;
        Runner[] run = {new Runner(), new Runner()};
        for (Runner r : run) { r.bones = new float[N][][]; r.plats = new float[N][][]; r.rings = new float[N][][]; r.ceil = new float[N]; r.zones = new float[N][][];
            if (w >= 2) { r.xmax = Stage.width(w) - 4; r.lean = false; r.dashes = w != 6; }
            for (int t = 0; t < N; t++) if (w >= 2) r.see(t, Stage.world(w, t), Stage.height(w)); else r.see(t, Maps.world(m, Route.START - 2 * t), Maps.top(m, Route.START - 2 * t, 64)); }
        // пушки качаются по кругу: хватает одного круга с хвостиком
        final int first = w == 2 ? Stage.PERIOD : 0, last = w == 2 ? first + Stage.PERIOD + 46 : T, wide = w >= 2 ? Math.min(NX, Stage.width(w) / 4 + 2) : NX;
        Route out = new Route((last - first) / Route.TS + 1, nu, NX);
        float[][] V = new float[RING][NX * nu * S];
        float[] raw = new float[NX * nu * S];
        int sx = nu * S;
        for (int t = T; t >= 0; t--) {
            final int tt = t;
            float[] cur = V[t % RING];
            Thread[] th = new Thread[2];
            for (int q = 0; q < 2; q++) { final int h = q; th[q] = new Thread(() -> layer(run[h], V, cur, tt, T, nu, h, wide)); th[q].start(); }
            for (Thread z : th) z.join();
            // запас на промах: иногда сердце оказывается на шаг в стороне или бот опаздывает
            System.arraycopy(cur, 0, raw, 0, cur.length);
            for (int xi = 0; xi < NX; xi++) for (int ui = 0; ui < nu; ui++) for (int q = 0; q < S; q++) {
                int b = xi * sx + ui * S + q; float w0 = raw[b]; boolean g = q >= GR * 2;
                for (int d = 1; d <= 2; d++) { if (xi >= d) w0 = Math.max(w0, raw[b - d * sx]); if (xi + d < NX) w0 = Math.max(w0, raw[b + d * sx]); }
                if (!g && ui > 0) w0 = Math.max(w0, raw[b - S]);
                if (!g && ui < nu - 1) w0 = Math.max(w0, raw[b + S]);
                cur[b] = raw[b] * (1 - slip) + w0 * slip;
            }
            if (t % Route.TS == 0 && t >= first && t <= last) for (int i = 0; i < cur.length; i++) out.v[(t - first) / Route.TS * cur.length + i] = (byte) Math.min(255, Math.round(cur[i] / Route.UNIT));
            if (t % 60 == 0) System.out.println("карта " + w + " t" + t + " с пола в центре " + cur[(22 * nu + 2) * S + GR * 2]);
        }
        File f = new File("app/src/main/resources/com/leon/sansbot/route" + w + ".gz"); f.getParentFile().mkdirs();
        try (DataOutputStream d = new DataOutputStream(new GZIPOutputStream(new FileOutputStream(f)))) { d.writeInt(out.layers); d.writeInt(nu); d.write(out.v); }
        System.out.println(f + " " + f.length());
    }

    /** Пушки: ряд следующего выстрела известен, а что дальше - случай, поэтому после выстрела берём среднее по трём рядам. */
    static void guns(float slip) throws Exception {
        final int w = 2, nu = 72, nx = Stage.width(w) / 4 + 2, T = Math.round(Stage.fire(Stage.SHOTS - 2)) + 30, N = T + 40, S = NV * 2, RING = 20, sx = nu * S;
        Runner[][] run = new Runner[3][2];
        for (int row = 0; row < 3; row++) for (int h = 0; h < 2; h++) {
            Runner r = run[row][h] = new Runner(); r.bones = new float[N][][]; r.plats = new float[N][][]; r.rings = new float[N][][]; r.ceil = new float[N]; r.zones = new float[N][][];
            r.xmax = Stage.width(w) - 4; r.lean = false;
        }
        Route[] out = new Route[3];
        for (int i = 0; i < 3; i++) out[i] = new Route(T / Route.TS + 1, nu, nx);
        float[][][] V = new float[4][RING][NX * sx];
        float[] raw = new float[NX * sx];
        int[] un = new int[Stage.SHOTS];
        int was = -1;
        for (int t = T; t >= 0; t--) {
            final int tt = t, sh = Stage.shot(t);
            if (sh != was) {
                // мир заново: ближайший выстрел известен, остальные нет
                was = sh;
                for (int row = 0; row < 3; row++) for (Runner r : run[row]) for (int q = 0; q < N; q++) {
                    Arrays.fill(un, -1); if (sh < un.length) un[sh] = row;
                    List<float[]> z = Stage.world(w, q); Stage.beams(z, q, un); r.see(q, z, Stage.height(w));
                }
            }
            for (int row = 0; row < 3; row++) {
                final int ro = row;
                float[][] next = new float[RING][];
                for (int n = 1; n < RING; n++) next[(t + n) % RING] = Stage.shot(t + n) == sh ? V[row][(t + n) % RING] : V[3][(t + n) % RING];
                float[] cur = V[row][t % RING];
                Thread[] th = new Thread[2];
                for (int q = 0; q < 2; q++) { final int h = q; th[q] = new Thread(() -> layer(run[ro][h], next, cur, tt, T, nu, h, nx)); th[q].start(); }
                for (Thread z : th) z.join();
                System.arraycopy(cur, 0, raw, 0, cur.length);
                for (int xi = 0; xi < nx; xi++) for (int ui = 0; ui < nu; ui++) for (int q = 0; q < S; q++) {
                    int b = xi * sx + ui * S + q; float w0 = raw[b]; boolean g = q >= GR * 2;
                    for (int d = 1; d <= 2; d++) { if (xi >= d) w0 = Math.max(w0, raw[b - d * sx]); if (xi + d < nx) w0 = Math.max(w0, raw[b + d * sx]); }
                    if (!g && ui > 0) w0 = Math.max(w0, raw[b - S]);
                    if (!g && ui < nu - 1) w0 = Math.max(w0, raw[b + S]);
                    cur[b] = raw[b] * (1 - slip) + w0 * slip;
                }
                if (t % Route.TS == 0) for (int i = 0; i < nx * sx; i++) out[row].v[t / Route.TS * nx * sx + i] = (byte) Math.min(255, Math.round(cur[i] / Route.UNIT));
            }
            for (int i = 0; i < nx * sx; i++) V[3][t % RING][i] = (V[0][t % RING][i] + V[1][t % RING][i] + V[2][t % RING][i]) / 3;
            if (t % 34 == 0) System.out.printf("t%d пол: верх %.0f середина %.0f низ %.0f%n", t, V[0][t % RING][(10 * nu + 2) * S + GR * 2], V[1][t % RING][(10 * nu + 2) * S + GR * 2], V[2][t % RING][(10 * nu + 2) * S + GR * 2]);
        }
        for (int row = 0; row < 3; row++) {
            File f = new File("app/src/main/resources/com/leon/sansbot/route" + new int[]{2, 4, 5}[row] + ".gz");
            try (DataOutputStream d = new DataOutputStream(new GZIPOutputStream(new FileOutputStream(f)))) { d.writeInt(-out[row].layers); d.writeInt(nu); d.writeInt(nx); d.write(out[row].v); }
            System.out.println(f + " " + f.length());
        }
    }

    static float look(float[] V, int nu, Runner r) {
        float xf = Math.max(0, Math.min(NX - 1.001f, r.x / 4)); int xi = (int) xf; xf -= xi;
        return one(V, nu, r, xi) * (1 - xf) + one(V, nu, r, xi + 1) * xf;
    }
    static float one(float[] V, int nu, Runner r, int xi) {
        float uf = Math.max(0, Math.min(nu - 1.001f, r.u / 2)); int u0 = (int) uf; uf -= u0; int S = NV * 2, k = r.used ? 1 : 0, b = (xi * nu + u0) * S;
        if (r.ground) return Math.min(V[b + GR * 2 + k], V[b + S + GR * 2 + k]);
        float vf = Math.max(0, Math.min(NV - 2.001f, (r.v - Route.V0) / Route.DV)); int v0 = (int) vf; vf -= v0; b += v0 * 2 + k;
        return (V[b] * (1 - uf) + V[b + S] * uf) * (1 - vf) + (V[b + 2] * (1 - uf) + V[b + S + 2] * uf) * vf;
    }

    static void layer(Runner r, float[][] V, float[] cur, int t, int T, int nu, int half, int wide) {
        for (int xi = half; xi < wide; xi += 2) for (int ui = 0; ui < nu; ui++) for (int vi = 0; vi < NV; vi++) for (int k = 0; k < 2; k++) {
            float best = 1e9f, X = xi * 4, U = Math.max(4, ui * 2), W = vi == GR ? 0 : Route.V0 + vi * Route.DV; boolean g = vi == GR;
            if (g) {
                float q = 99, top = U;
                for (float[] p : r.plats[t]) { float e = Math.abs(p[3] + Physics.ON - U); if (X >= p[1] && X <= p[2] && e < q) { q = e; top = p[3] + Physics.ON; } }
                if (q < 2.1f) U = top; else if (U > 5.5f) g = false;
            }
            if (t >= T - 18) best = 0;
            else for (int act = 0; act < Runner.ACTS; act++) {
                r.set(X, U, W, g, k == 1); r.acc = 0;
                int n = r.act(t, act, true);
                if (n == 0) continue;
                best = Math.min(best, r.acc + look(V[(t + n) % V.length], nu, r));
            }
            cur[((xi * nu + ui) * NV + vi) * 2 + k] = Math.min(best, 380);
        }
    }
}
