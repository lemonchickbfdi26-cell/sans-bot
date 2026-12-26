package com.leon.sansbot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Просчитывает примерно секунду вперёд и выбирает, какие кнопки держать. */
final class Planner {
    static final int L = 1, R = 2, U = 4, D = 8, Z = 16;
    static final int T = 28;

    final Physics ph;
    private int w, h;
    // суммы по прямоугольникам: [вид][шаг][клетка]
    private int[][][] sum = new int[4][T][0];
    private final boolean[][] any = new boolean[4][T];
    private List<Comp> plats = new ArrayList<>();
    private float lat;
    /** Насколько плох лучший найденный путь (>= 60 - скорее всего заденет). */
    float danger;
    /** Если план - короткий прыжок с земли: сколько шагов держать кнопку, иначе 0. */
    int hop;
    /** Столько первых шагов прыжок начинать нельзя: предыдущий ещё не виден на экране. */
    int noJump;
    /** Рывок уже потрачен, а земли или кольца ещё не было. */
    boolean dashSpent;
    /** Куда сдвинуть место ожидания - этому бот учится. */
    float homeX;
    /** Для какой гравитации кнопка прыжка оказалась обратной. */
    /** Сколько вариантов держать в уме; на слабом телефоне меньше. */
    int width = 400;

    Planner(Physics p) { ph = p; }

    /** pending - какие кнопки реально действуют в игре на каждом шаге задержки; prevKeys - прямо перед этим. */
    private static int layerAt(int step, int fine) {
        return step <= fine ? step : fine + (step - fine + 1) / 2;
    }

    /** Высота прыжка (клетки), если держать кнопку столько шагов. */
    float hopHeight(int steps) {
        float v = ph.jump, y = v;
        for (int i = 1; i < 60 && v > 0; i++) {
            v = ph.gravity(v, i < steps);
            if (v > 0) y += v;
        }
        return y;
    }

    int plan(Scene s0, float vUp, int held, float latSec, boolean dashOk, int[] pending, int prevKeys) {
        Scene s = s0.blue ? s0.canonical() : s0;
        w = s.w; h = s.h;
        lat = latSec;
        raw = s0;
        hop = 0;
        if (s.blue && s0.grav == Scene.DOWN && route != null && (s0.platforms || stage != null)) return run(s0, vUp, held, dashOk, pending, prevKeys);
        if (s.blue && stage != null && stage.kind == Stage.HAIL && route != null) {
            // пол сверху: играем в перевёрнутой картинке и переворачиваем кнопки обратно
            int[] pc = new int[pending.length];
            for (int i = 0; i < pc.length; i++) pc[i] = toCanon(pending[i], s0.grav);
            return fromCanon(run(s, vUp, toCanon(held, s0.grav), false, pc, toCanon(prevKeys, s0.grav)), s0.grav);
        }
        paint(s);
        if (!s.blue) return red(s, held, pending);
        int[] pc = new int[pending.length];
        for (int i = 0; i < pc.length; i++) pc[i] = toCanon(pending[i], s0.grav) | (pending[i] & Z);
        int keys = blue(s, vUp, toCanon(held, s0.grav), dashOk, pc, toCanon(prevKeys, s0.grav));
        return fromCanon(keys, s0.grav);
    }

    final Runner runner = new Runner();

    /** Карта известна целиком: идём по таблице, картинка нужна только чтобы знать, где сердце. */
    private int run(Scene s, float vUp, int held, boolean dashOk, int[] pending, int prevKeys) {
        rings = new ArrayList<>();
        plats = new ArrayList<>();
        flat = stage == null;
        for (float[] i : stage == null ? Maps.world(world, off) : Stage.world(stage.kind, stage.n)) {
            Comp c = new Comp();
            c.type = (int) i[0];
            c.x0 = Math.round(i[1]);
            c.x1 = Math.round(i[2]);
            c.y0 = s.h - (int) i[3];
            c.y1 = s.h - 1 - (int) i[4];
            c.vx = stage == null ? -60 : i[5] * stage.fps();
            c.vy = stage == null ? 0 : -i[6] * stage.fps();
            if (c.type == Comp.PLATFORM) plats.add(c);
            if (c.type == Maps.RING) rings.add(c);
        }
        St a = start(s, vUp, pending, prevKeys);
        a.dashUsed |= dashSpent || !dashOk;
        if (stage != null) {
            List<float[]> more = stage.extra(s);
            for (int k = 0; k < Runner.SPAN; k++) {
                float dt = lat * stage.fps() + k;
                List<float[]> z = Stage.world(stage.kind, stage.n + dt);
                for (float[] i : more) z.add(new float[]{i[0], i[1] + i[5] * dt, i[2] + i[5] * dt, i[3] + i[6] * dt, i[4] + i[6] * dt, i[5], i[6]});
                if (stage.kind == Stage.GUNS) Stage.beams(z, stage.n + dt, stage.rows);
                runner.see(k, z, s.h);
            }
        } else for (int k = 0; k < Runner.SPAN; k++) {
            float o = off - 60 * (lat + k * Physics.DT);
            runner.see(k, Maps.world(world, o), Maps.top(world, o, s.h));
        }
        runner.set(a.x, h - a.y, a.v, a.ground, a.dashUsed);
        runner.xmax = stage == null ? 177 : s.w - 4;
        runner.lean = stage == null;
        runner.dashes = stage == null || stage.kind != Stage.HAIL;
        float from = stage == null ? off - 60 * lat : Route.START - 2 * (stage.n + lat * stage.fps());
        int act = runner.choose(route, from, 2, (held & 3) != 0 || recent, held);
        danger = runner.best;
        int k = Runner.keys(act);
        if (act >= 3 && act < Runner.D0) {
            // нажать на долю кадра раньше приземления - значит не прыгнуть вовсе
            if (landed < 1.2f || noJump > 0) return k & ~U;
            hop = Runner.HOLD[(act - 3) / 3];
        }
        return k;
    }

    /** Сколько кадров сердце уже будет стоять к моменту, когда нажатие дойдёт. */
    private float landed;
    /** Стрелки отпущены только что: рывок раньше чем через два кадра не засчитают. */
    boolean recent;

    private St start(Scene s, float vUp, int[] pending, int prevKeys) {
        St a = new St();
        a.x = clampX(s.sx);
        a.y = clampY(s.sy);
        a.v = vUp;
        a.held = (prevKeys & U) != 0;
        settle(a);
        landed = a.ground ? 9 : 0;
        float f = lat / Physics.DT / Math.max(1, pending.length);
        for (int i = 0; i < pending.length; i++) {
            int p = pending[i];
            step(a, -(pending.length - i - 1) * f, dir(p, L, R), (p & U) != 0 && (p & Z) == 0, 0, 0, f);
            landed = a.ground ? landed + f : 0;
        }
        return a;
    }

    /** Продвигает модель сердца на dt секунд, чтобы сравнить с тем, что видно. */
    St advance(Scene canon, St from, int keys, int prevKeys, float dt) {
        w = canon.w; h = canon.h;
        lat = 0;
        plats = new ArrayList<>();
        for (Comp c : canon.comps) if (c.type == Comp.PLATFORM) plats.add(c);
        St a = new St();
        a.x = from.x; a.y = from.y; a.v = from.v;
        settle(a);
        a.held = (prevKeys & U) != 0;
        float n = dt / Physics.DT;
        int m = Math.max(1, Math.round(n));
        for (int i = 0; i < m; i++) step(a, 0, dir(keys, L, R), (keys & U) != 0, 0, 0, n / m);
        return a;
    }

    static int fromCanon(int k, int g) {
        return turn(k, g);
    }

    private static int turn(int k, int g) {
        int o = k & (Z | AL | AR);
        boolean l = (k & L) != 0, r = (k & R) != 0, u = (k & U) != 0, d = (k & D) != 0;
        switch (g) {
            case Scene.UP: return o | (l ? L : 0) | (r ? R : 0) | (u ? D : 0) | (d ? U : 0);
            case Scene.LEFT: return o | (l ? U : 0) | (r ? D : 0) | (u ? R : 0) | (d ? L : 0);
            case Scene.RIGHT: return o | (l ? U : 0) | (r ? D : 0) | (u ? L : 0) | (d ? R : 0);
            default: return k;
        }
    }

    static int toCanon(int k, int g) {
        int o = 0;
        for (int b = 1; b <= 8; b <<= 1) if ((fromCanon(b, g) & k) != 0) o |= b;
        return o;
    }

    /** Откуда брать будущее: null - считаем по скоростям, иначе из памяти атак. */
    Memory memory;
    /** Какую долю вариантов телефон успевает перебрать. */
    float quality = 1;
    private Scene raw;
    /** Атака известна наперёд: щели можно проходить впритирку. */
    private boolean sure;
    static float MARGIN = 14;
    /** После вступительных крестов ждать лучше в середине, а не сбоку. */
    boolean calm;

    private void recallAhead(Scene s) {
        boolean turn = raw.blue && raw.grav != Scene.DOWN;
        for (int k = 0; k < T; k++)
            for (int[] b : memory.ahead(lat + k * Physics.DT)) {
                if (b[0] == Comp.PLATFORM) continue;
                float x0 = b[1], x1 = b[2], y0 = b[3], y1 = b[4];
                if (turn) {
                    float ax = raw.rx(x0, y0), bx = raw.rx(x1, y1), ay = raw.ry(x0, y0), by = raw.ry(x1, y1);
                    x0 = Math.min(ax, bx); x1 = Math.max(ax, bx);
                    y0 = Math.min(ay, by); y1 = Math.max(ay, by);
                }
                int[] a = sum[b[0] - 1][k];
                for (int y = (int) y0; y <= y1; y++) for (int x = (int) x0; x <= x1; x++) put(a, x, y);
                any[b[0] - 1][k] = true;
            }
    }

    // мир едет целиком: рисуем его один раз, а время превращаем в сдвиг
    private boolean flat;
    private float scroll;
    private int[] map = new int[0];
    private int fw;
    /** Что приедет из-за края, если эта карта знакома. */
    List<Comp> ahead = new ArrayList<>();
    boolean mapped;
    /** Во сколько таблица оценивает то, что есть сейчас. */
    float vNow;
    /** Посчитанная заранее цена остатка атаки и сдвиг карты на этом кадре. */
    Route route;
    float off;
    int[][] world;
    /** Атака с пушками или башня: у них своя карта. */
    Stage stage;
    private List<Comp> rings = new ArrayList<>();
    /** На сколько шагов смотреть вперёд. */
    private int hz = T;

    private void paintFlat(Scene s) {
        plats = new ArrayList<>();
        rings = new ArrayList<>();
        // обводка сердца тоже круглая - верим либо карте, либо тому, что подальше от сердца
        for (Comp c : mapped ? ahead : s.rings)
            if (mapped ? c.type == Maps.RING : Math.abs(s.sx - (c.x0 + c.x1) / 2f) > 11 || Math.abs(s.sy - (c.y0 + c.y1) / 2f) > 11) rings.add(c);
        scroll = s.scroll;
        sure = false;
        hz = route != null ? 20 : 42;
        fw = w + 110;
        int n = (fw + 1) * (h + 1), st = fw + 1;
        if (map.length != n) map = new int[n];
        else Arrays.fill(map, 0);
        int last = -1, top = h;
        for (Comp c : s.comps) {
            if (c.type == Comp.PLATFORM) {
                plats.add(c);
                continue;
            }
            for (int i = 0; i < c.n; i++) {
                int x = c.xs[i], y = c.ys[i];
                if (x >= 0 && y >= 0 && x < fw && y < h) map[(y + 1) * st + x + 1] = 1;
            }
            if (c.y1 >= h - 2 && c.x1 >= last) {
                last = c.x1;
                top = c.y0;
            }
        }
        for (Comp c : ahead) {
            if (c.type == Maps.RING) continue;
            if (c.type == Comp.PLATFORM) {
                boolean seen = false;
                for (Comp p : plats) seen |= Math.abs(p.x0 - c.x0) < 5 && Math.abs(p.y0 - c.y0) < 3;
                if (!seen) plats.add(c);
            } else for (int y = c.y0; y <= c.y1; y++) for (int x = c.x0; x <= Math.min(fw - 1, c.x1); x++) map[(y + 1) * st + x + 1] = 1;
        }
        // карты нет - считаем, что забор костей снизу за краем рамки продолжается
        if (!mapped && last > w - 16)
            for (int y = Math.max(top, h - 40); y < h; y++) for (int x = last + 1; x < fw; x++) map[(y + 1) * st + x + 1] = 1;
        for (int y = 1; y <= h; y++) {
            int row = 0;
            for (int x = 1; x <= fw; x++) {
                row += map[y * st + x];
                map[y * st + x] = row + map[(y - 1) * st + x];
            }
        }
    }

    private boolean touchFlat(float x, float y, int r) { return touchFlat(x, y, r, 0); }

    /** more - на сколько клеток захватить ещё и справа: то, что вот-вот доедет. */
    private boolean touchFlat(float x, float y, int r, int more) {
        int x0 = Math.max(0, Math.round(x) - r), x1 = Math.min(fw, Math.round(x) + r + 1 + more);
        int y0 = Math.max(0, Math.round(y) - r), y1 = Math.min(h, Math.round(y) + r + 1);
        if (x0 >= x1 || y0 >= y1) return false;
        int st = fw + 1;
        return map[y1 * st + x1] - map[y0 * st + x1] - map[y1 * st + x0] + map[y0 * st + x0] > 0;
    }

    private float costFlat(int k, float x, float y) {
        float q = x - scroll * (lat + k * Physics.DT), c = 0;
        if (touchFlat(q, y, 5)) c = !touchFlat(q, y, 3) ? 3 : touchFlat(q, y, 2) ? 60 : 20;
        // до последнего мига не тянем: если кость доедет сюда через несколько кадров, уходить пора уже сейчас
        if (c == 0 && touchFlat(q, y, 3, SOON)) c = 1.5f;
        if (x < 16) c += (16 - x) * 0.12f; // слева платформы кончаются
        return c * (1 - 0.008f * k);
    }

    private void paint(Scene s) {
        flat = s.blue && s.platforms && s.scroll != 0;
        rings = new ArrayList<>();
        hz = T;
        if (flat) {
            paintFlat(s);
            return;
        }
        plats = new ArrayList<>();
        int n = (w + 1) * (h + 1);
        for (int kind = 0; kind < 4; kind++)
            for (int k = 0; k < T; k++) {
                if (sum[kind][k].length != n) sum[kind][k] = new int[n];
                else if (any[kind][k]) Arrays.fill(sum[kind][k], 0);
                any[kind][k] = false;
            }
        boolean known = memory != null && memory.knows();
        sure = known;
        if (known) recallAhead(s);
        for (Comp c : s.comps) {
            if (c.type == Comp.PLATFORM) {
                plats.add(c);
                continue;
            }
            if (known) continue;
            int kind = c.type - 1;
            // кость, которая только въезжает из-за стенки, дорисовываем за краем
            int ext = 0, extAt = 0;
            if (c.vx < -8 && c.x1 >= w - 1 && c.w() < 6) { ext = 6 - c.w(); extAt = c.x1; }
            if (c.vx > 8 && c.x0 <= 0 && c.w() < 6) { ext = -(6 - c.w()); extAt = c.x0; }
            for (int k = 0; k < T; k++) {
                float t = lat + k * Physics.DT;
                int ox = Math.round(c.vx * t), oy = Math.round(c.vy * t);
                int[] a = sum[kind][k];
                for (int i = 0; i < c.n; i++) {
                    put(a, c.xs[i] + ox, c.ys[i] + oy);
                    if (ext != 0 && c.xs[i] == extAt)
                        for (int e = 1; e <= Math.abs(ext); e++) put(a, c.xs[i] + ox + (ext > 0 ? e : -e), c.ys[i] + oy);
                }
                any[kind][k] = true;
            }
        }
        if (!known) {
            fence(s, true);
            fence(s, false);
        }
        for (float[] b : s.beams) {
            int kind = b[6] == Comp.WHITE ? 3 : (int) b[6] - 1;
            for (int k = 0; k < T; k++) {
                if (lat + k * Physics.DT < b[5]) continue;
                int[] a = sum[kind][k];
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) {
                        float qx = x - b[0], qy = y - b[1];
                        if (qx * b[2] + qy * b[3] > 0 && Math.abs(qx * b[3] - qy * b[2]) <= b[4]) put(a, x, y);
                    }
                any[kind][k] = true;
            }
        }
        int st = w + 1;
        for (int kind = 0; kind < 4; kind++)
            for (int k = 0; k < T; k++) {
                if (!any[kind][k]) continue;
                int[] a = sum[kind][k];
                for (int y = 1; y <= h; y++) {
                    int row = 0;
                    for (int x = 1; x <= w; x++) {
                        row += a[y * st + x];
                        a[y * st + x] = row + a[(y - 1) * st + x];
                    }
                }
            }
    }

    /** Если кости въезжают ровным забором, он почти наверняка продолжается и за краем рамки. */
    private void fence(Scene s, boolean floor) {
        List<Comp> f = new ArrayList<>();
        for (Comp c : s.comps)
            if (c.type == Comp.WHITE && c.known && Math.abs(c.vx) > 20 && Math.abs(c.vy) < 15 && c.w() <= 9
                    && (floor ? c.y1 >= h - 2 && c.y0 > 2 : c.y0 <= 1 && c.y1 < h - 3)) f.add(c);
        if (f.size() < 3) return;
        float v = f.get(0).vx;
        for (Comp c : f) if (c.vx * v < 0) return;
        boolean left = v < 0;
        // сначала самая свежая, у края
        f.sort((a, b) -> left ? b.x0 - a.x0 : a.x1 - b.x1);
        int i = 0;
        Comp z = f.get(0);
        if (z.x0 <= 0 || z.x1 >= w - 1) i = 1; // ещё не въехала целиком
        if (f.size() < i + 2) return;
        Comp a = f.get(i), b = f.get(i + 1);
        float gap = Math.abs(a.x0 - b.x0);
        if (gap < 4 || gap > 40) return;
        if (f.size() > i + 2 && Math.abs(Math.abs(b.x0 - f.get(i + 2).x0) - gap) > 2) return;
        // край уже должен был показать следующую кость, а её нет - забор кончился
        float toEdge = left ? w - a.x1 : a.x0;
        if (toEdge > gap + 3) return;
        int far = Math.min(f.size() - 1, i + 3);
        float ha = floor ? a.y0 : a.y1, hf = floor ? f.get(far).y0 : f.get(far).y1;
        float slope = far > i ? (ha - hf) / (far - i) : 0;
        int count = (int) (Math.abs(v) * (lat + T * Physics.DT) / gap) + 1;
        for (int n = 1; n <= count; n++) {
            // наклон со временем выдыхается: дальше четырёх костей не продолжаем
            float edge = ha + slope * Math.min(n, 4);
            edge = floor ? Math.max(h * 0.4f, edge) : Math.min(h * 0.6f, edge);
            for (int k = 0; k < T; k++) {
                float x = (left ? a.x0 + gap * n : a.x0 - gap * n) + v * (lat + k * Physics.DT);
                if (x > w || x + 5 < 0) continue;
                // видимые кости и так нарисованы, а эта ещё за краем
                int from = Math.round(x), y0 = floor ? Math.round(edge) : 0, y1 = floor ? h - 1 : Math.round(edge);
                for (int y = y0; y <= y1; y++)
                    for (int e = 0; e < 5; e++) put(sum[3][k], from + e, y);
                any[3][k] = true;
            }
        }
    }

    private void put(int[] a, int x, int y) {
        if (x >= 0 && y >= 0 && x < w && y < h) a[(y + 1) * (w + 1) + x + 1] = 1;
    }

    private boolean touch(int kind, int k, float x, float y, int r) {
        if (!any[kind][k]) return false;
        int x0 = Math.max(0, Math.round(x) - r), x1 = Math.min(w, Math.round(x) + r + 1);
        int y0 = Math.max(0, Math.round(y) - r), y1 = Math.min(h, Math.round(y) + r + 1);
        if (x0 >= x1 || y0 >= y1) return false;
        int[] a = sum[kind][k];
        int st = w + 1;
        return a[y1 * st + x1] - a[y0 * st + x1] - a[y1 * st + x0] + a[y0 * st + x0] > 0;
    }

    private float cost(int k, float x, float y, boolean moving) {
        if (flat) return costFlat(k, x, y);
        if (k >= T) k = T - 1;
        float c = 0;
        if (touch(0, k, x, y, 6)) {
            c += sure ? 0.15f : 0.6f;
            if (touch(0, k, x, y, 4)) c += !touch(0, k, x, y, 3) ? (sure ? 1.2f : 4) : touch(0, k, x, y, 2) ? 100 : sure ? 12 : 28;
        }
        // запас в кадр: телефон может нажать чуть раньше или чуть позже
        if (sure && k > 0 && k < T - 1 && (touch(0, k - 1, x, y, 2) || touch(0, k + 1, x, y, 2))) c += MARGIN;
        if (touch(3, k, x, y, 5)) c += touch(3, k, x, y, 3) ? 45 : 5;
        if (moving) {
            if (touch(1, k, x, y, 8)) c += touch(1, k, x, y, 5) ? 100 : 15;
        } else if (touch(2, k, x, y, 4)) c += 100;
        // у самой стенки опасно: оттуда может вылететь новая кость
        float e = Math.min(x, w - x);
        if (e < 14) c += (14 - e) * 0.03f;
        return c * (1 - 0.012f * k);
    }

    private float clampX(float x) { return Math.max(Physics.R - 1, Math.min(w - Physics.R, x)); }
    private float clampY(float y) { return Math.max(Physics.R - 1, Math.min(h - Physics.R, y)); }

    // ---------------------------------------------------------------- красное сердце

    /** Цена смены кнопок. При большой (было 0.4) дешевле проехать лишнее, чем повернуть, и бот мотается туда-сюда. */
    static float TURN = 0.12f;
    private static final float TURN_CALM = 0.06f;

    private int red(Scene s, int held, int[] pending) {
        float sp = ph.walk;
        float x = s.sx, y = s.sy, f = lat / Physics.DT / Math.max(1, pending.length);
        for (int p : pending) {
            x = clampX(x + sp * f * dir(p, L, R));
            y = clampY(y + sp * f * dir(p, U, D));
        }
        int nx = (int) (w / sp) + 3, ny = (int) (h / sp) + 3;
        int ix = (int) (x / sp), iy = (int) (y / sp);
        float ox = x - ix * sp, oy = y - iy * sp;
        float wait = !calm && s.comps.isEmpty() && w < 110 && h > 60 ? 15 : 0;
        float[] next = new float[nx * ny], cur = new float[nx * ny];
        float turn = s.comps.isEmpty() && s.beams.isEmpty() ? TURN_CALM : TURN;
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                // пусто - ждём чуть выше и левее середины: через саму середину первым делом бьёт крест
                float dx = ox + i * sp - w / 2f + wait, dy = oy + j * sp - h * 0.5f + wait;
                next[j * nx + i] = 0.03f * (Math.abs(dx) + Math.abs(dy));
            }
        float bestC = 1e9f;
        int best = 0;
        for (int k = T - 1; k >= 0; k--) {
            for (int j = 0; j < ny; j++)
                for (int i = 0; i < nx; i++) {
                    if (k == 0 && (i != ix || j != iy)) continue;
                    float px = ox + i * sp, py = oy + j * sp;
                    if (px < Physics.R - 2 || py < Physics.R - 2 || px > w - Physics.R + 1 || py > h - Physics.R + 1) {
                        cur[j * nx + i] = 1e6f;
                        if (k > 0) continue;
                    }
                    // каждый лишний миг не на своём месте чуть-чуть стоит, иначе бот вечно откладывает
                    float away = 0.004f * (Math.abs(px - w / 2f + wait) + Math.abs(py - h * 0.5f + wait));
                    float still = cost(k, px, py, false) + away, move = cost(k, px, py, true) + away, m = 1e9f;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int a = i + dx, b = j + dy;
                            if (a < 0 || b < 0 || a >= nx || b >= ny) continue;
                            boolean mv = dx != 0 || dy != 0;
                            float c = next[b * nx + a] + (mv ? move + 0.04f : still);
                            if (k == 0) {
                                int keys = (dx < 0 ? L : dx > 0 ? R : 0) | (dy < 0 ? U : dy > 0 ? D : 0);
                                if (keys != (held & 15)) c += turn;
                                if (c < bestC) {
                                    bestC = c;
                                    best = keys;
                                }
                            }
                            if (c < m) m = c;
                        }
                    cur[j * nx + i] = m;
                }
            float[] q = next;
            next = cur;
            cur = q;
        }
        danger = bestC;
        return best;
    }

    private static int dir(int k, int neg, int pos) {
        return ((k & pos) != 0 ? 1 : 0) - ((k & neg) != 0 ? 1 : 0);
    }

    // ---------------------------------------------------------------- синее сердце

    static final class St {
        float x, y, v, c;
        boolean ground, held, dashUsed;
        int first;
        /** Сколько шагов подряд с самого начала держим прыжок. */
        int up, end;
        boolean upEnd;
        /** Какая стрелка зажата: пока её не отпустишь, прыжок дойдёт до игры с опозданием. */
        int side;
    }

    /** Один шаг физики. k - номер шага (может быть отрицательным во время задержки). */
    void step(St s, float k, int dx, boolean jump, float dash, float rise, float f) {
        float t = lat + k * Physics.DT;
        boolean fly = dash != 0 || rise != 0;
        float vx = fly ? dash : dx * ph.walk;
        boolean start = jump && !s.held && s.ground;
        if (start) {
            s.v = ph.jump;
            s.ground = false;
        } else if (fly) s.v = rise;
        else {
            if (!jump && s.v > ph.cut) s.v = ph.cut;
            s.v += Physics.accel(s.v) * ph.grav * f;
        }
        s.held = jump;
        float oy = s.y;
        float y = s.y - s.v * f;
        vx *= f;
        boolean gr = false;
        for (Comp p : plats) {
            float top = p.y0 + p.vy * t - Physics.ON, prevTop = top - p.vy * Physics.DT * f;
            float edge = flat ? 0 : 2, a = p.x0 + p.vx * t - edge, b = p.x1 + p.vx * t + edge;
            if (s.x < a || s.x > b) continue;
            if (s.v <= 0 && oy <= prevTop + 1.6f && y >= top - 0.6f) {
                y = top;
                s.v = 0;
                gr = true;
                vx += p.vx * Physics.DT * f;
            }
        }
        if (y >= h - Physics.R) {
            y = h - Physics.R;
            s.v = 0;
            gr = true;
        }
        if (y < Physics.R - 1) {
            y = Physics.R - 1;
            if (s.v > 0) s.v = 0;
        }
        s.y = y;
        s.ground = gr;
        if (gr) s.dashUsed = false;
        for (Comp c : rings)
            if (Math.abs(s.x - (c.x0 + c.x1) / 2f - c.vx * t) < 8 && Math.abs(s.y - (c.y0 + c.y1) / 2f) < 8) s.dashUsed = false;
        s.x = clampX(s.x + vx);
    }

    static int LATE = 3, SOON = 9;
    /** Куда идти сразу после рывка: эту стрелку бот нажмёт заранее. */
    static final int AL = 32, AR = 64;
    /** Шагов после рывка, пока бот снова не увидел сердце и не нажал кнопку. */
    private static final int BLIND = 6;
    private static final int[] ACT = {0, L, R, U, U | L, U | R, Z | L, Z | R, Z | U | R, Z | U | L, Z | U,
            Z | L | AL, Z | R | AL, Z | U | R | AL, Z | U | L | AL, Z | U | AL, Z | L | AR, Z | R | AR, Z | U | R | AR, Z | U | L | AR, Z | U | AR};

    private int blue(Scene s, float vUp, int held, boolean dashOk, int[] pending, int prevKeys) {
        St a = new St();
        a.x = clampX(s.sx);
        a.y = clampY(s.sy);
        a.v = vUp;
        a.held = (prevKeys & U) != 0;
        settle(a);
        float f = lat / Physics.DT / Math.max(1, pending.length);
        for (int i = 0; i < pending.length; i++) {
            int p = pending[i], dx = dir(p, L, R);
            step(a, -(pending.length - i - 1) * f, dx, (p & U) != 0 && (p & Z) == 0, 0, 0, f);
        }

        // отпускание могло уйти только что - продолжать этот прыжок уже нельзя
        a.held = (held & U) != 0;
        a.side = held & 3;

        // первые шаги просчитываем точнее: от одного кадра зависит высота низкого прыжка
        a.dashUsed |= dashSpent;
        vNow = flat && route != null ? route.cost(off + scroll * lat, a.x, h - a.y, a.v, a.ground, a.dashUsed) : 0;
        // платформы без карты телефон считал по трети секунды на кадр - лучше грубее, но вовремя
        // не успеваем за игрой - перебираем меньше, успеваем - снова больше
        final int width = Math.max(14, Math.round((flat && route == null ? Math.min(60, this.width) : this.width) * quality));
        final int fine = 6, layers = fine + (hz - fine) / 2;
        List<java.util.HashMap<Long, St>> maps = new ArrayList<>();
        for (int i = 0; i <= layers; i++) maps.add(new java.util.HashMap<>());
        maps.get(0).put(0L, a);
        List<St> cur = new ArrayList<>();
        for (int m = 0; m <= layers; m++) {
            cur = new ArrayList<>(maps.get(m).values());
            if (cur.size() > width) {
                cur.sort((p, q) -> Float.compare(p.c, q.c));
                cur = new ArrayList<>(cur.subList(0, width));
            }
            if (m == layers) break;
            int mac = m < fine ? 1 : 2, k = m < fine ? m : fine + (m - fine) * 2;
            for (St p : cur)
                for (int act : ACT) {
                    boolean dash = (act & Z) != 0;
                    if (dash && (!dashOk || p.dashUsed)) continue;
                    boolean j = (act & U) != 0 && !dash;
                    // «прыгну на следующем кадре» легко превращается в «поздно»: либо сейчас, либо не раньше чем через три
                    if (flat && k > 0 && k <= LATE && (dash || j && !p.held)) continue;
                    if (j && !p.held && k < noJump) continue;
                    if (j && !p.held && p.side != 0) continue;
                    if (j && !p.held && !p.ground) continue; // в воздухе прыгать нельзя
                    int dx = dir(act, L, R);
                    St q = new St();
                    q.x = p.x; q.y = p.y; q.v = p.v; q.c = p.c;
                    q.ground = p.ground; q.held = p.held; q.dashUsed = p.dashUsed || dash;
                    // зажатые кнопки перед рывком надо отпустить - это ещё один шаг полёта по-старому
                    int pre = dash && (p.side != 0 || p.held) ? 3 : 0;
                    if (dash && dx == 0 && p.ground) continue;
                    int len = dash ? pre + Physics.DASH_WAIT + Physics.DASH_STEPS + BLIND : mac;
                    if (dash) q.c += route != null ? 5 : 9;
                    if (dx != 0) q.c += 0.05f;
                    // не гулять без причины: в центре безопаснее всего
                    if (!flat || route == null) q.c += (sure ? 0.02f : 0.008f) * len * Math.abs(p.x - w / 2f - homeX);
                    if (flat && !p.ground) q.c += 0.02f * len;
                    if (j) q.c += flat && p.v < 0.3f && !p.ground ? 0.4f : 0.06f; // падая, держать прыжок незачем: его потом заново не нажать
                    for (int e = 0; e < len; e++) {
                        float px = q.x, py = q.y;
                        if (dash) {
                            if (e >= len - BLIND) {
                                // рывок кончился, но бот это ещё не разглядел: летим сами по себе
                                if (e == len - BLIND) q.v = q.ground ? 0 : 0.3f;
                                step(q, k + e, dir(act, AL, AR), false, 0, 0, 1);
                                if (k + e < hz || flat) q.c += cost(k + e, q.x, q.y, true);
                                continue;
                            }
                            if (e < pre) {
                                step(q, k + e, 0, false, 0, 0, 1);
                                q.c += cost(k + e, q.x, q.y, true);
                                continue;
                            }
                            boolean up = (act & U) != 0, go = e >= pre + Physics.DASH_WAIT;
                            float sp = !go ? 0 : up && dx != 0 ? Physics.DASH_X : Physics.DASH;
                            if (e == pre) q.dashUsed = true;
                            step(q, k + e, 0, false, dx * sp, !up || !go ? 0.001f : dx != 0 ? Physics.DASH_Y : Physics.DASH_UP, 1);
                        } else step(q, k + e, dx, j, 0, 0, 1);
                        boolean mv = Math.abs(q.x - px) > 0.3f || Math.abs(q.y - py) > 0.3f;
                        if (k + e < hz || flat) q.c += cost(k + e, q.x, q.y, mv);
                    }
                    if (dash) {
                        q.held = false;
                    }
                    q.side = dash ? 0 : act & 3;
                    q.end = k + len;
                    q.first = m == 0 ? act : p.first;
                    q.up = p.up;
                    q.upEnd = p.upEnd || !j;
                    if (!q.upEnd) q.up += len;
                    if (m == 0 && (act & 7) != (held & 7)) q.c += flat ? 0.02f : (act & 3) != 0 && (held & 3) != 0 ? 0.9f : 0.35f;
                    long key = ((long) Math.round(q.x / 1.5f) << 40) | ((long) Math.round(q.y) << 24)
                            | ((long) (Math.round(q.v * 2) + 64) << 5) | (q.held ? 1 : 0) | (q.ground ? 2 : 0) | (q.dashUsed ? 4 : 0) | (q.side != 0 ? 8 : 0);
                    if (q.end > hz) key |= (long) (q.end - hz) << 56;
                    java.util.HashMap<Long, St> to = maps.get(Math.min(layers, dash ? layerAt(k + len, fine) : m + 1));
                    St o = to.get(key);
                    if (o == null || q.c < o.c) to.put(key, q);
                }
        }
        St best = null;
        float bc = 1e9f;
        for (St q : cur) {
            float c = flat && route != null ? q.c + route.cost(off + scroll * (lat + q.end * Physics.DT), q.x, h - q.y, q.v, q.ground, q.dashUsed) : q.c + 0.07f * Math.abs(q.x - w / 2f - homeX) + (q.ground ? 0 : flat ? q.dashUsed ? 9 : 3 : 0.3f);
            if (c < bc) {
                bc = c;
                best = q;
            }
        }
        danger = bc;
        hop = best != null && a.ground && !a.held && (best.first & U) != 0 && best.up <= 5 ? best.up : 0;
        return best == null ? 0 : best.first;
    }

    /** Если сердце почти на полу - считаем, что ровно на полу (точность зрения - полклетки). */
    private void settle(St a) {
        a.ground = isGround(a);
        if (!a.ground) return;
        a.v = 0;
        if (a.y >= h - Physics.R - 1.7f) a.y = h - Physics.R;
    }

    /** Стоит ли сердце на полу или платформе прямо сейчас. */
    boolean stands(Scene s) {
        if (s.sy >= s.h - Physics.R - 1.7f) return true;
        for (Comp p : s.comps)
            if (p.type == Comp.PLATFORM && s.sx >= p.x0 - 3 && s.sx <= p.x1 + 3 && Math.abs(p.y0 - Physics.ON - s.sy) < 1.6f) return true;
        return false;
    }

    boolean isGround(St a) {
        return Math.abs(a.v) < 0.6f && (a.y >= h - Physics.R - 1.7f || onPlatform(a.x, a.y));
    }

    private boolean onPlatform(float x, float y) {
        for (Comp p : plats)
            if (x >= p.x0 - 3 && x <= p.x1 + 3 && Math.abs(p.y0 - Physics.ON - y) < 2f) return true;
        return false;
    }
}
