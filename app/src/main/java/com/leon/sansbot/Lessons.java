package com.leon.sansbot;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Обучение на ошибках. Для каждой атаки (цвет сердца, гравитация, размер рамки) бот помнит,
 * сколько раз его ударили, пробует чуть другие настройки и оставляет те, с которыми бьют реже.
 */
final class Lessons {
    /** Что пробуем менять: {раньше/позже нажимать (мс), сдвиг места ожидания (клетки)}. */
    private static final float[][] TRY = {{14, 0}, {-14, 0}, {0, 7}, {0, -7}, {28, 0}, {-28, 0}, {14, 7}, {-14, -7}};

    private static final class One {
        float bestLag, bestX, lag, x;
        float bestRate = -1;
        int tries, next, lastHits;
    }

    private final Map<String, One> all = new TreeMap<>();
    private String key = "";
    private One cur;
    private float time;
    private int hits;
    private long last;
    /** Всего ударов с запуска. */
    int total;

    float lag() { return cur == null ? 0 : cur.lag / 1000f; }
    float x() { return cur == null ? 0 : cur.x; }

    void see(Scene s, long now) {
        String k = (s.blue ? "B" + s.grav : "R") + "_" + Math.round(s.w / 6f) + "x" + Math.round(s.h / 6f);
        if (!k.equals(key)) {
            finish();
            key = k;
            cur = all.get(k);
            if (cur == null) cur = new One();
            last = now;
        }
        time += Math.min(100, now - last) / 1000f;
        last = now;
    }

    void hit() {
        hits++;
        total++;
    }

    /** Атака кончилась (или нас убили) - подводим итог. */
    void finish() {
        if (cur != null && time > 1.5f) {
            float rate = hits / time;
            all.put(key, cur);
            cur.tries++;
            cur.lastHits = hits;
            boolean same = cur.lag == cur.bestLag && cur.x == cur.bestX;
            if (cur.bestRate < 0 || (!same && rate < cur.bestRate - 0.02f)) {
                cur.bestRate = rate;
                cur.bestLag = cur.lag;
                cur.bestX = cur.x;
            } else if (same) cur.bestRate = cur.bestRate * 0.5f + rate * 0.5f;
            if (hits > 0) {
                float[] t = TRY[cur.next++ % TRY.length];
                cur.lag = Math.max(-45, Math.min(45, cur.bestLag + t[0]));
                cur.x = Math.max(-21, Math.min(21, cur.bestX + t[1]));
            }
        }
        key = "";
        cur = null;
        time = 0;
        hits = 0;
    }

    String brief() {
        return cur == null || cur.tries == 0 ? "учусь: ударов " + total
                : "учусь: попытка " + (cur.tries + 1) + ", было " + cur.lastHits + ", сейчас " + hits;
    }

    String save() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, One> e : all.entrySet()) {
            One o = e.getValue();
            b.append(String.format(Locale.US, "%s %.1f %.1f %.1f %.1f %.4f %d %d %d;", e.getKey(), o.bestLag, o.bestX, o.lag, o.x, o.bestRate, o.tries, o.next, o.lastHits));
        }
        return b.toString();
    }

    void load(String s) {
        for (String p : s.split(";")) {
            String[] a = p.split(" ");
            if (a.length != 9) continue;
            try {
                One o = new One();
                o.bestLag = Float.parseFloat(a[1]); o.bestX = Float.parseFloat(a[2]);
                o.lag = Float.parseFloat(a[3]); o.x = Float.parseFloat(a[4]);
                o.bestRate = Float.parseFloat(a[5]);
                o.tries = Integer.parseInt(a[6]); o.next = Integer.parseInt(a[7]); o.lastHits = Integer.parseInt(a[8]);
                all.put(a[0], o);
            } catch (NumberFormatException ignored) { }
        }
    }
}
