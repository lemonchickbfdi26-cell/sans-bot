package com.leon.sansbot;

import java.io.DataInputStream;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

/**
 * Готовая таблица «насколько плохо здесь оказаться» для атак с платформами. Её заранее посчитал
 * на компьютере Solve: он перебрал все пути до конца атаки, а телефону остаётся смотреть чуть вперёд.
 */
class Route {
    /** Кадров на слой, клеток на шаг по x и по высоте, скоростей (последняя - «стоит»). */
    static final int TS = 2, XS = 2, US = 2, VN = 18, NX = 91;
    static final float V0 = -4.4f, DV = 0.45f, UNIT = 1.5f;
    static final float START = 181;
    final int layers, nu, nx;
    final byte[] v;

    Route(int layers, int nu, int nx) {
        this(layers, nu, nx, new byte[layers * nu * nx * VN * 2]);
    }

    Route(int layers, int nu, int nx, byte[] v) {
        this.nx = nx;
        this.layers = layers;
        this.nu = nu;
        this.v = v;
    }

    int index(int t, int x, int u, int vi, int used) {
        return (((t * nx + x) * nu + u) * VN + vi) * 2 + used;
    }

    private static final Route[] ALL = new Route[7];

    static synchronized Route get(int i) {
        if (ALL[i] == null) ALL[i] = load("route" + i + ".gz");
        return ALL[i];
    }

    private static Route load(String name) {
        try (InputStream in = Route.class.getResourceAsStream(name)) {
            if (in == null) return null;
            DataInputStream d = new DataInputStream(new GZIPInputStream(in));
            int l = d.readInt(), n = d.readInt();
            Route r = new Route(Math.abs(l), n, l < 0 ? d.readInt() : NX / XS + 1);
            d.readFully(r.v);
            return r;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** off - где сейчас ноль карты, x - место в рамке, u - высота центра сердца над полом. */
    float cost(float off, float x, float u, float vel, boolean ground, boolean used) {
        float tf = (START - off) / 2 / TS;
        if (tf < 0 || tf >= layers - 1) return 0;
        float xf = Math.max(0, Math.min(nx - 1.001f, x / 2 / XS));
        int t = (int) tf, xi = (int) xf;
        tf -= t;
        xf -= xi;
        // мир за слой уезжает на целую ячейку, поэтому время и место сглаживаем вместе
        return (one(t, xi, u, vel, ground, used) * (1 - xf) + one(t, xi + 1, u, vel, ground, used) * xf) * (1 - tf)
                + (one(t + 1, xi, u, vel, ground, used) * (1 - xf) + one(t + 1, xi + 1, u, vel, ground, used) * xf) * tf;
    }

    private float one(int t, int xi, float u, float vel, boolean ground, boolean used) {
        float uf = Math.max(0, Math.min(nu - 1.001f, u / US));
        int u0 = (int) uf, k = used ? 1 : 0;
        uf -= u0;
        if (ground) return Math.min(at(t, xi, u0, VN - 1, k), at(t, xi, u0 + 1, VN - 1, k));
        float vf = Math.max(0, Math.min(VN - 2.001f, (vel - V0) / DV));
        int v0 = (int) vf;
        vf -= v0;
        return (at(t, xi, u0, v0, k) * (1 - uf) + at(t, xi, u0 + 1, v0, k) * uf) * (1 - vf)
                + (at(t, xi, u0, v0 + 1, k) * (1 - uf) + at(t, xi, u0 + 1, v0 + 1, k) * uf) * vf;
    }

    private float at(int t, int x, int u, int vi, int used) {
        return (v[index(t, x, u, vi, used)] & 255) * UNIT;
    }
}
