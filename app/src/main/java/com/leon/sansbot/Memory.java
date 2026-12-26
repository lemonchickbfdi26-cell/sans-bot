package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Память атак. Санс каждый раз играет атаку одинаково, поэтому бот узнаёт её, сверяет часы
 * и заранее знает, где будет каждая кость. Первые атаки заложены по записи настоящего боя,
 * остальные бот запоминает сам: увидел один раз - в следующем бою уже знает.
 */
final class Memory {
    /** Атака как функция времени: какие предметы где стоят. Предмет - {вид, x0, x1, y0, y1}. */
    abstract static class Tape {
        String key;
        int length;
        /** На какой секунде после начала куска атаки обычно идёт нулевая секунда плёнки, мс; -1 - неизвестно. */
        int usual = -1;
        abstract List<int[]> at(float ms);
    }

    private static final class Item {
        final int type;
        final float x, y, w, h, vx, vy, from;

        Item(int type, float x, float y, float w, float h, float vx, float vy, float from) {
            this.type = type; this.x = x; this.y = y; this.w = w; this.h = h;
            this.vx = vx; this.vy = vy; this.from = from;
        }
    }

    private static final class Script extends Tape {
        final List<Item> items = new ArrayList<>();
        final int bw, bh;
        /** Ноты: {когда кость дойдёт до точки 0 (мс), мс на клетку вдоль пола, за сколько мс до неё взлетать}. */
        final List<float[]> beats = new ArrayList<>();
        /** Где стоять, -1 - где стоишь. */
        float home = -1;
        /** Сколько мс держать прыжок (0 - обычный тычок) и до какой мс часов потом идти влево. */
        int hold = 0, leftTill = 0;
        /** Кости видны только между этими клетками: дальше их закрывают заборы по бокам. */
        int from = 0, to = 9999;

        Script(String key, int bw, int bh, int length, int usual) {
            this.key = key; this.bw = bw; this.bh = bh; this.length = length; this.usual = usual;
        }

        void add(int type, float x, float y, float w, float h, float vx, float vy, float from) {
            items.add(new Item(type, x, y, w, h, vx, vy, from));
        }

        @Override
        List<int[]> at(float ms) {
            List<int[]> r = new ArrayList<>();
            for (Item i : items) {
                float t = (ms - i.from) / 1000f;
                boolean still = i.vx == 0 && i.vy == 0;
                if (still && t < 0 || !still && (t < -1.5f || from > 0 && t < 0)) continue;
                int x0 = Math.round(i.x + (still ? 0 : i.vx * t)), y0 = Math.round(i.y + (still ? 0 : i.vy * t));
                int x1 = x0 + Math.round(i.w) - 1, y1 = y0 + Math.round(i.h) - 1;
                if (!still && from > 0 && (x0 < from || x1 > to)) continue;
                if (x1 < 0 || y1 < 0 || x0 >= bw || y0 >= bh) continue;
                r.add(new int[]{i.type, Math.max(0, x0), Math.min(bw - 1, x1), Math.max(0, y0), Math.min(bh - 1, y1)});
            }
            return r;
        }
    }

    static final class Reel extends Tape {
        final List<int[]> frames = new ArrayList<>(); // {мс, вид,x0,x1,y0,y1, вид,...}

        @Override
        List<int[]> at(float ms) {
            List<int[]> r = new ArrayList<>();
            if (frames.isEmpty() || ms < -40 || ms > length + 60) return r;
            int a = 0, b = frames.size() - 1;
            while (a < b) {
                int m = (a + b) / 2;
                if (frames.get(m)[0] < ms) a = m + 1; else b = m;
            }
            if (a > 0 && ms - frames.get(a - 1)[0] < frames.get(a)[0] - ms) a--;
            int[] f = frames.get(a);
            for (int i = 1; i + 4 < f.length; i += 5) r.add(new int[]{f[i], f[i + 1], f[i + 2], f[i + 3], f[i + 4]});
            return r;
        }
    }

    private final Map<String, List<Tape>> tapes = new TreeMap<>();
    boolean useScripts = true;
    /** Сколько кусков атак заложено сразу: волна, коридор, ворота (2), третья атака (3). */
    static final int BUILT_IN = 7;

    Memory() { scripts(); }

    static String key(Scene s) {
        return (s.blue ? "B" + s.grav : "R") + "_" + s.w + "x" + s.h;
    }

    /** Одна и та же рамка, если отличается не больше чем на пару клеток. */
    static boolean alike(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        String[] p = a.split("[_x]"), q = b.split("[_x]");
        return p[0].equals(q[0]) && Math.abs(Integer.parseInt(p[1]) - Integer.parseInt(q[1])) <= 3
                && Math.abs(Integer.parseInt(p[2]) - Integer.parseInt(q[2])) <= 3;
    }

    private List<Tape> known(String k) {
        for (Map.Entry<String, List<Tape>> e : tapes.entrySet()) if (alike(e.getKey(), k)) return e.getValue();
        return null;
    }

    private void put(Tape t) { tapes.computeIfAbsent(t.key, k -> new ArrayList<>()).add(t); }

    /** За сколько мс до встречи костей отрываться: вверх ногами проём дальше от «пола», и до него лететь дольше. */
    static int LEAD0 = 185, LEAD2 = 172;

    private void scripts() {
        // Вступление: сердце на потолке, голубая кость во всю высоту, за ней волна костей слева
        Script w = new Script("B2_87x86", 87, 86, 2200, 1200);
        w.add(2, 54, 0, 5, 86, 120, 0, 0);
        int[] hump = {15, 18, 21, 24, 27, 30, 33, 35, 36, 38, 38, 36, 35, 33, 30, 27, 24, 21, 18, 15};
        for (int i = 0; i < hump.length; i++) w.add(1, -6 * i, 0, 5, hump[i] + 1, 120, 0, 0);
        // единственный надёжный способ перелететь волну, найден перебором: стоять справа, пропустить голубую кость,
        // самый длинный прыжок на месте, потом навстречу волне
        w.beats.add(new float[]{267, 0, 0});
        w.home = 74;
        w.hold = 800;
        w.leftTill = 1700;
        put(w);
        // Вступление: коридор костей справа, {верхняя кость до, нижняя от}
        Script s = new Script("R_87x86", 87, 86, 5300, 1500);
        int[][] gap = {{26, 61}, {19, 54}, {12, 47}, {6, 40}, {1, 36}, {-1, 32}, {-1, 31}, {-1, 31}, {-1, 34}, {3, 38}, {9, 43},
                {15, 50}, {23, 57}, {30, 65}, {38, 72}, {44, 79}, {50, 84}, {54, 90}, {56, 90}, {57, 90}, {55, 90}, {52, 90},
                {47, 82}, {41, 76}, {33, 69}};
        for (int i = 0; i < gap.length; i++) {
            if (gap[i][0] >= 0) s.add(1, 86 + 12 * i, 0, 5, gap[i][0] + 1, -120, 0, 0);
            if (gap[i][1] < 86) s.add(1, 86 + 12 * i, gap[i][1], 5, 86 - gap[i][1], -120, 0, 0);
        }
        // сразу после коридора два огромных бластера с боков: целой остаётся только полоска у самого края
        s.add(1, 0, 7, 87, 79, 0, 0, 3800);
        put(s);
        // Первая атака: шесть пар встречных ворот, потом то же вверх ногами
        for (int g = 0; g <= 2; g += 2) {
            Script a = new Script("B" + g + "_119x64", 119, 64, 4900, g == 0 ? 60 : 620);
            for (int i = 0; i < 6; i++) {
                int from = i * 58;
                for (int d = -1; d <= 1; d += 2) {
                    float x = d < 0 ? -2 - from : 117 + from, v = d < 0 ? 90 : -90;
                    a.add(1, x, 0, 5, g == 0 ? 45 : 9, v, 0, 0);
                    a.add(1, x, g == 0 ? 56 : 19, 5, g == 0 ? 8 : 45, v, 0, 0);
                }
            }
            // у центра встречные кости сходятся одновременно: один прыжок на пару
            for (int i = 0; i < 6; i++) a.beats.add(new float[]{(59.5f + 58 * i) / 0.09f, 0, g == 0 ? LEAD0 : LEAD2});
            a.home = 59.5f;
            put(a);
        }
        // Третья атака: голубые длинные и белые короткие кости едут вдоль стены
        for (int g = 1; g <= 3; g += 2) {
            Script a = new Script("B" + g + "_181x64", 181, 64, 2300, g == 3 ? 500 : 600);
            for (int i = 0; i < 2; i++) {
                a.add(2, g == 3 ? 134 : 0, 60, g == 3 ? 47 : 48, 5, 0, -120, 800 * i);
                a.add(1, g == 3 ? 173 : 0, 60, 8 + (g == 1 ? 1 : 0), 5, 0, -120, 800 * i + 400);
                a.beats.add(new float[]{800 * i + 400 + 62 / 0.12f, -1 / 0.12f, 170});
            }
            a.add(1, g == 3 ? 0 : 146, 0, 35, 64, 0, 0, 0);
            put(a);
        }
        // Третья атака, конец: сердце на полу между двумя заборами
        Script c = new Script("B0_181x64", 181, 64, 5600, 400);
        for (int i = 0; i < 6; i++) {
            boolean r = i < 3;
            int t = r ? 825 * i : 2660 + 825 * (i - 3);
            c.add(2, r ? 146 : 30, 16, 5, 48, r ? -160 : 160, 0, t);
            c.add(1, r ? 146 : 30, 56, 5, 8, r ? -160 : 160, 0, t + 265);
            c.beats.add(new float[]{t + 265 + (r ? 148 : -32) / 0.16f, (r ? -1 : 1) / 0.16f, 150});
        }
        c.from = 35;
        c.to = 145;
        c.add(1, 0, 0, 35, 64, 0, 0, 0);
        c.add(1, 146, 0, 35, 64, 0, 0, 0);
        put(c);
    }

    /** Сколько мс до следующей ноты для сердца в точке p вдоль пола; NaN - нот больше нет. next[0] - её время взлёта. */
    float untilBeat(float p, float[] next) {
        if (!scripted()) return Float.NaN;
        float best = Float.NaN;
        for (float[] b : ((Script) tape).beats) {
            float left = b[0] + b[1] * p - clock;
            if (left < b[2] - 40) continue; // уже поздно
            if (Float.isNaN(best) || left < best) {
                best = left;
                next[0] = b[2];
            }
        }
        return best;
    }

    /** Есть ли у этой атаки ноты и где под них стоять. */
    boolean drill() { return scripted() && !((Script) tape).beats.isEmpty(); }

    int hold() { return ((Script) tape).hold; }

    boolean goLeft() { return clock < ((Script) tape).leftTill; }

    float home() { return ((Script) tape).home; }

    // ---------------------------------------------------------------- узнавание и часы

    private String curKey = "";
    private long segStart, lastSeen;
    private Tape tape;
    private float clock;
    private int bad, good;
    private float drift, tracked;
    private Tape wrong;
    private boolean scriptSeen;
    private Reel rec;
    /** Насколько запомненное совпадает с тем, что на экране (меньше - лучше). */
    float miss;
    /** Меняется, когда бот выучил новое и это стоит сохранить. */
    int version;

    float clock() { return clock; }

    /** Известна ли сейчас атака наперёд. */
    boolean knows() { return tape != null && good >= 2; }

    boolean scripted() { return knows() && tape instanceof Script; }

    List<int[]> ahead(float sec) { return tape.at(clock + sec * 1000); }

    /** seen - предметы на этом кадре, до всякой обработки. */
    void see(Scene s, List<int[]> seen, long now) {
        if (s.w > 230) { // меню и текст
            close();
            return;
        }
        String k = key(s);
        if (!alike(k, curKey) || now - lastSeen > 500) {
            close();
            curKey = k;
            segStart = now;
            rec = new Reel();
            scriptSeen = false;
            rec.key = k;
        }
        long dt = now - lastSeen;
        lastSeen = now;
        int[] f = new int[1 + seen.size() * 5];
        f[0] = (int) (now - segStart);
        int n = 1;
        for (int[] c : seen) for (int v : c) f[n++] = v;
        if (rec.frames.size() < 900) rec.frames.add(f);
        rec.length = f[0];

        if (tape != null) {
            clock += dt;
            boolean blind = compare(tape, clock, seen, s) == UNSURE;
            float best = 1e9f, at = clock;
            for (int d = -66; d <= 66; d += 11) {
                float m = compare(tape, clock + d, seen, s) + Math.abs(d) * 0.004f;
                if (m < best) {
                    best = m;
                    at = clock + d;
                }
            }
            miss = best;
            if (clock > tape.length + 400) {
                tape = null;
                good = bad = 0;
            } else if (blind) {
                miss = 0;
            } else if (best < 3.2f) {
                clock += (at - clock) * 0.35f;
                drift += (at - clock) * 0.35f;
                tracked += dt;
                // похоже, но едет с другой скоростью - значит, это другая атака
                if (good > 12 && Math.abs(drift) > 0.14f * tracked) {
                    wrong = tape;
                    tape = null;
                    good = bad = 0;
                    return;
                }
                good++;
                scriptSeen |= good > 12 && tape instanceof Script;
                bad = 0;
            } else if (++bad > (good < 6 ? 3 : 9)) {
                tape = null;
                good = bad = 0;
            }
        }
        if (tape == null) search(s, seen, now);
    }

    private void search(Scene s, List<int[]> seen, long now) {
        List<Tape> all = known(curKey);
        int movers = 0;
        for (int[] c : seen) if (c[2] - c[1] < 50 || c[4] - c[3] < 50) movers++;
        if (all == null || movers < 2 && !(movers == 1 && s.blue)) return;
        float best = 9, at = 0;
        Tape t = null;
        float since = now - segStart;
        for (Tape q : all) {
            if (q == wrong || q instanceof Script && !useScripts) continue;
            for (float m = q instanceof Script ? -500 : 0; m <= q.length; m += 22) {
                float off = q.usual >= 0 ? since - q.usual - m : since - m;
                if (off < -350) break; // игра после удара замирает, но вперёд не убегает
                float raw = compare(q, m, seen, s);
                if (raw > 1.8f) continue;
                float c = raw + Math.min(1.2f, Math.abs(off) * 0.0012f)
                        // начало и хвост атаки похожи, а узнаём мы её обычно в начале
                        + Math.max(0, m) * 0.0003f;
                if (c < best) {
                    best = c;
                    t = q;
                    at = m;
                }
            }
        }
        if (t == null) return;
        tape = t;
        clock = at;
        good = 1;
        bad = 0;
        drift = tracked = 0;
        miss = best;
    }

    private static final float UNSURE = 7.77f;

    /** Среднее расхождение краёв предметов в обе стороны. */
    private static float compare(Tape t, float ms, List<int[]> seen, Scene s) {
        List<int[]> m = t.at(ms);
        float sum = 0;
        int n = 0;
        for (int side = 0; side < 2; side++) {
            List<int[]> a = side == 0 ? seen : m, b = side == 0 ? m : seen;
            for (int[] c : a) {
                if (c[0] == Comp.PLATFORM && side == 0 && t instanceof Script) continue;
                // заборы вдоль стен дышат, по ним часы не сверить; то, что закрыто сердцем, тоже
                if (c[2] - c[1] > 25 && c[0] == 1 || c[4] - c[3] < 3) continue;
                if (c[1] <= s.sx + 5 && c[2] >= s.sx - 5 && c[3] <= s.sy + 5 && c[4] >= s.sy - 5) continue;
                float best = 8;
                for (int[] d : b) {
                    if (d[0] != c[0]) continue;
                    float e = (Math.abs(c[1] - d[1]) + Math.abs(c[2] - d[2]) + Math.abs(c[3] - d[3]) + Math.abs(c[4] - d[4])) * 0.7f;
                    if (e < best) best = e;
                }
                sum += best;
                n++;
            }
        }
        // сверять нечего (кость закрыта сердцем или ещё пусто) - верим часам
        return n == 0 ? UNSURE : sum / n;
    }

    /** Атаки с платформами по памяти не играем: там всё решает живая картинка. */
    void drop() {
        rec = null;
        tape = null;
        good = bad = 0;
        curKey = "";
    }

    /** Кусок атаки кончился: если такого ещё не знали или в этот раз продержались дольше - запоминаем. */
    void finish() {
        close();
        wrong = null;
    }

    private void close() {
        if (rec != null && rec.length > 1800 && moving(rec)) {
            boolean known = tape instanceof Script || scriptSeen;
            List<Tape> all = known(curKey);
            if (all == null) tapes.put(curKey, all = new ArrayList<>());
            if (!known && tape != null) {
                if (rec.length > tape.length * 1.1f) {
                    all.set(all.indexOf(tape), rec);
                    version++;
                }
            } else if (!known && all.size() < 7) {
                all.add(rec);
                version++;
            }
        }
        rec = null;
        tape = null;
        good = bad = 0;
        curKey = "";
    }

    private static boolean moving(Reel r) {
        int n = 0;
        int[] p = null;
        for (int[] f : r.frames) {
            if (p != null && f.length > 5 && !java.util.Arrays.equals(java.util.Arrays.copyOfRange(p, 1, p.length), java.util.Arrays.copyOfRange(f, 1, f.length))) n++;
            p = f;
        }
        return n > 25;
    }

    int learned() {
        int n = 0;
        for (List<Tape> l : tapes.values()) for (Tape t : l) if (t instanceof Reel) n++;
        return n;
    }

    // ---------------------------------------------------------------- файл

    String save() {
        StringBuilder b = new StringBuilder();
        for (List<Tape> l : tapes.values())
            for (Tape t : l) {
                if (!(t instanceof Reel)) continue;
                b.append("# ").append(t.key).append(' ').append(t.length).append('\n');
                for (int[] f : ((Reel) t).frames) {
                    for (int i = 0; i < f.length; i++) {
                        if (i > 0) b.append(' ');
                        b.append(f[i]);
                    }
                    b.append('\n');
                }
            }
        return b.toString();
    }

    void load(String text) {
        Reel r = null;
        for (String line : text.split("\n")) {
            if (line.isEmpty()) continue;
            String[] a = line.split(" ");
            try {
                if (a[0].equals("#")) {
                    r = new Reel();
                    r.key = a[1];
                    r.length = Integer.parseInt(a[2]);
                    put(r);
                } else if (r != null) {
                    int[] f = new int[a.length];
                    for (int i = 0; i < f.length; i++) f[i] = Integer.parseInt(a[i]);
                    r.frames.add(f);
                }
            } catch (RuntimeException ignored) { }
        }
    }
}
