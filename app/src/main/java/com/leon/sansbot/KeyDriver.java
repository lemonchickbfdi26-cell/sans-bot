package com.leon.sansbot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;

/**
 * Держит сразу несколько экранных кнопок. Android разрешает только короткие жесты,
 * поэтому «удержание» собирается из кусочков по 24 мс, каждый продолжает предыдущий.
 */
final class KeyDriver {
    private static final int N = 5;
    private static final long SEG = 24;

    private final AccessibilityService svc;
    private final Handler h;
    /** Центры кнопок на экране: ←, →, ↑, ↓, Z. */
    volatile float[] pos;

    private final GestureDescription.StrokeDescription[] cur = new GestureDescription.StrokeDescription[N];
    private final boolean[] shifted = new boolean[N];
    private volatile int want;
    private boolean busy;
    volatile int cancels;
    /** Что на самом деле нажато и сколько мс Android выполнял последний жест - для записи боя. */
    volatile int down, took;
    /** Кому сразу сказать, что нажатие изменилось. */
    volatile Bread listener;
    private long sent, pressedAt, freeAt;
    /** Сколько все кнопки должны побыть отпущенными перед рывком: в записях хватало 50 мс и не хватало 37. */
    private static final int CLEAN = 70;
    private static final int MIN_PRESS = 55;
    /** Почему сорвались последние жесты - для записи боя. */
    volatile String why = "";
    private int tapKeys, tapBit, tapMs;
    /** На чём срывалось: 0 - новое нажатие, 1 - смена кнопок, 2 - просто удержание, 3 - прыжок. */
    final int[] kinds = new int[4];
    private int kind;

    KeyDriver(AccessibilityService s, Handler h) {
        svc = s;
        this.h = h;
    }

    void set(int keys) {
        if (keys == want) return;
        want = keys;
        h.post(this::pump);
    }

    /** Нажать кнопку bit ровно на ms миллисекунд, остальные из keys держать. */
    void tap(int keys, int bit, int ms) {
        want = keys & ~bit;
        h.post(() -> {
            tapKeys = keys;
            tapBit = bit;
            tapMs = ms;
            pump();
        });
    }

    private void pump() {
        if (busy) return;
        int k = want;
        long seg = SEG;
        boolean tap = false;
        if (tapMs > 0 && (tapKeys & 16) != 0) {
            // рывок сразу после отпускания игра понимает неправильно: теряет стрелку или не замечает вовсе
            boolean free = true;
            for (int i = 0; i < N; i++) free &= cur[i] == null;
            long since = android.os.SystemClock.uptimeMillis() - freeAt;
            if (free && since < CLEAN) {
                h.postDelayed(this::pump, CLEAN - since);
                return;
            }
        }
        if (tapMs > 0) {
            tap = true;
            k = tapKeys;
            seg = tapMs;
            tapMs = 0;
        }
        // Запись боя показала: отпустить одну кнопку и нажать другую одним жестом нельзя - Android срывает оба.
        // Поэтому при любой смене сначала отпускаем всё, а следующим жестом нажимаем новое.
        boolean some = false, differ = false;
        for (int i = 0; i < N; i++) {
            some |= cur[i] != null;
            differ |= (cur[i] != null) != ((k & (1 << i)) != 0);
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (some && differ && now - pressedAt < MIN_PRESS) {
            // после слишком короткого нажатия игра теряет следующее - додерживаем
            if (tap) tapMs = (int) seg;
            tap = false;
            seg = SEG;
            k = 0;
            for (int i = 0; i < N; i++) if (cur[i] != null) k |= 1 << i;
        } else if (some && differ) {
            if (tap) tapMs = (int) seg; // прыжок подождёт следующего жеста
            tap = false;
            k = 0;
        }
        GestureDescription.Builder b = new GestureDescription.Builder();
        GestureDescription.StrokeDescription[] next = new GestureDescription.StrokeDescription[N];
        int n = 0;
        try {
            // сначала продолжаем или отпускаем уже нажатые: если забыть хоть одну, Android отменит весь жест
            for (int i = 0; i < N; i++) {
                if (cur[i] == null) continue;
                boolean hold = (k & (1 << i)) != 0;
                GestureDescription.StrokeDescription s = cur[i].continueStroke(wiggle(i), 0, hold ? seg : 2, hold);
                b.addStroke(s);
                n++;
                if (hold) next[i] = s;
            }
            for (int i = 0; i < N; i++) {
                if (cur[i] != null || (k & (1 << i)) == 0) continue;
                boolean once = tap && (tapBit & (1 << i)) != 0;
                GestureDescription.StrokeDescription s = new GestureDescription.StrokeDescription(wiggle(i), 0, seg, !once);
                b.addStroke(s);
                n++;
                if (!once) next[i] = s;
                else shifted[i] = false;
            }
            if (n == 0) return;
            boolean had = false, change = false;
            for (int i = 0; i < N; i++) {
                had |= cur[i] != null;
                change |= (cur[i] == null) != (next[i] == null);
            }
            kind = tap ? 3 : !had ? 0 : change ? 1 : 2;
            busy = svc.dispatchGesture(b.build(), cb, h);
        } catch (RuntimeException e) {
            busy = false;
            why = String.valueOf(e.getMessage());
        }
        if (!busy) {
            drop();
            return;
        }
        if (!some) pressedAt = now;
        System.arraycopy(next, 0, cur, 0, N);
        sent = android.os.SystemClock.uptimeMillis();
        down = k;
        Bread who = listener;
        if (who != null) who.pressed(sent, k);
    }

    /** Палец чуть дрожит на 2 пикселя: совсем неподвижный кусочек жеста Android выбрасывает. */
    private Path wiggle(int i) {
        float x = pos[i * 2], y = pos[i * 2 + 1];
        float a = shifted[i] ? x + 2 : x, c = shifted[i] ? x : x + 2;
        shifted[i] = !shifted[i];
        Path p = new Path();
        p.moveTo(a, y);
        p.lineTo(c, y);
        return p;
    }

    private void drop() {
        for (int i = 0; i < N; i++) {
            cur[i] = null;
            shifted[i] = false;
        }
        freeAt = android.os.SystemClock.uptimeMillis();
        cancels++;
        kinds[kind]++;
        // чем быстрее нажмём снова, тем меньше заметит игра
        h.postDelayed(this::pump, 8);
    }

    private final AccessibilityService.GestureResultCallback cb = new AccessibilityService.GestureResultCallback() {
        @Override
        public void onCompleted(GestureDescription d) {
            busy = false;
            took = (int) (android.os.SystemClock.uptimeMillis() - sent);
            boolean free = true;
            for (int i = 0; i < N; i++) free &= cur[i] == null;
            if (free && down != 0 || kind == 1) freeAt = android.os.SystemClock.uptimeMillis();
            if (free) {
                down = 0;
                Bread b = listener;
                if (b != null) b.pressed(android.os.SystemClock.uptimeMillis(), 0);
            }
            pump();
        }

        @Override
        public void onCancelled(GestureDescription d) {
            busy = false;
            why = "cancel kind=" + kind + " keys=" + want;
            drop();
        }
    };
}
