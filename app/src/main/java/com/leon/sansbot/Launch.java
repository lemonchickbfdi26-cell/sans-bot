package com.leon.sansbot;

/**
 * Броски о стену: Санс швыряет сердце на любую из четырёх стен, рисует красную рамку, и через секунду
 * огромная пушка сбоку заливает всё, кроме полоски у противоположной стены. Дотуда достаёт только
 * длинный прыжок от стены и рывок в ту же сторону. Всё по часам: от броска до луча всегда одно и то же время.
 */
final class Launch {
    /** Мс: от броска до луча, от появления красной рамки до луча, от луча до следующего луча. */
    static final int SLAM = 1330, WARN = 970, NEXT = 1835;
    /** Рывок летит столько мс (вместе с замиранием) и должен закончиться за столько до луча. */
    static final int FLIGHT = 270, EARLY = 35;
    static final int GAP = 105, LONG = 620, SHORT = 330;

    static final int WAIT = 0, JUMP = 1, DASH = 2;

    private boolean active, armed, frameWas;
    private long lastOn = -9999, boom, slamAt = -9999, prevAt, groundAt, jumpedAt, dashAt, frameOff = -9999;
    private float prevX, prevY;
    /** К какой стене прижало. */
    int grav;
    private int prevG = -1, phase;
    /** Сколько мс держать прыжок, который пора начать. */
    int hold;

    void reset() {
        active = armed = frameWas = false;
        lastOn = slamAt = frameOff = -9999;
        boom = 0;
        prevG = -1;
        phase = WAIT;
    }

    /** Эта атака идёт сразу после башни. */
    void arm() { armed = true; }

    boolean on() { return active; }

    long boomAt() { return boom; }

    long left(long now) { return boom - now; }

    /** Красная рамка на экране: тонкие линии вдоль опасной зоны. */
    private boolean frame(Scene s) {
        boolean side = grav == Scene.LEFT || grav == Scene.RIGHT;
        for (Comp c : s.comps) {
            if (c.type == Comp.PLATFORM || c.type == Comp.CYAN) continue;
            int along = side ? c.w() : c.h(), across = side ? c.h() : c.w(), wall = side ? s.h : s.w;
            if (along >= 56 && along <= 67 && (across <= 2 || across >= wall - 6)) return true;
            // дальняя от стены линия
            int a = side ? c.x0 : c.y0, size = side ? s.w : s.h;
            float u = grav == Scene.DOWN || grav == Scene.RIGHT ? size - a : a;
            if (along <= 2 && across >= wall - 8 && u > 58 && u < 70) return true;
        }
        return false;
    }

    /** true - идёт эта атака, и что делать, решает она. */
    boolean see(Scene s, long now) {
        boolean box = Math.abs(s.w - 87) <= 3 && Math.abs(s.h - 86) <= 3;
        if (box && !s.blue) armed = active = false; // вступление нового боя
        if (!box || !s.blue) {
            if (now - lastOn > 2500) active = false;
            if (s.w > 110 && s.w < 230 && s.h < 80) armed = false; // какая-то другая атака
            return false;
        }
        if (now - lastOn > 2500) {
            active = false;
            boom = 0;
            prevG = -1;
        }
        // во вступлении сердце тоже швыряют о стены, но там дальше кости: берёмся только после башни или по красной рамке
        if (!active) {
            grav = s.grav;
            if (!armed && !frame(s)) return false;
            active = true;
            boom = 0;
            phase = WAIT;
            prevG = -1;
            slamAt = -9999;
        }
        lastOn = now;
        // так быстро сердце само не летает: его швырнули, и видно куда
        float dx = s.sx - prevX, dy = s.sy - prevY, far = Math.max(Math.abs(dx), Math.abs(dy));
        boolean fling = prevG >= 0 && (boom == 0 || now > boom + 300 || boom - now > 1050) && now - prevAt < 70 && far > 7.5f * Math.max(1, (now - prevAt) / 33f);
        if (prevG < 0 || s.grav != prevG && now - slamAt > 150) grav = s.grav;
        if (fling) grav = Math.abs(dx) > Math.abs(dy) ? dx > 0 ? Scene.RIGHT : Scene.LEFT : dy > 0 ? Scene.DOWN : Scene.UP;
        if ((fling || prevG >= 0 && s.grav != prevG) && now - slamAt > 700) {
            slamAt = now;
            boom = now + SLAM;
            phase = WAIT;
            groundAt = 0;
        }
        float u = grav == Scene.DOWN ? s.h - s.sy : grav == Scene.UP ? s.sy : grav == Scene.LEFT ? s.sx : s.w - s.sx;
        if (boom > 0 && now > boom + 420) {
            boom += NEXT;
            phase = WAIT;
        }
        boolean f = frame(s);
        if (f && !frameWas && now - frameOff > 400 && (boom == 0 || Math.abs(now + WARN - boom) < 400)) {
            boom = now + WARN;
            if (phase == JUMP) dashAt = Math.max(jumpedAt + SHORT + GAP, dashAt);
        }
        if (f) frameOff = now;
        frameWas = f;
        if (u < 7) {
            if (groundAt == 0) groundAt = now;
        } else groundAt = 0;
        prevX = s.sx;
        prevY = s.sy;
        prevG = s.grav;
        prevAt = now;
        return true;
    }

    /** 0 - ждать, 1 - пора прыгать (сколько держать - в hold), 2 - пора в рывок. */
    int act(long now, int latMs) {
        if (boom == 0) return WAIT;
        long dash = boom - EARLY - FLIGHT - latMs;
        if (phase == JUMP && now - jumpedAt > latMs + 160 && groundAt != 0 && now - groundAt > 60 && now < dash) phase = WAIT; // прыжок не вышел
        if (phase == WAIT && groundAt != 0 && now - groundAt >= 25) {
            long h = dash - GAP - now;
            if (h > LONG + 8 || dash - now < -200) return WAIT;
            hold = (int) Math.max(SHORT, Math.min(LONG, h));
            jumpedAt = now;
            dashAt = Math.max(dash, now + hold + GAP);
            phase = JUMP;
            return JUMP;
        }
        if (phase == JUMP && now >= dashAt - 14) {
            phase = DASH;
            return DASH;
        }
        return WAIT;
    }
}
