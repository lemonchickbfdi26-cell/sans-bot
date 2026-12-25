package com.leon.sansbot;

import java.util.ArrayList;
import java.util.List;

/** Что бот увидел на одном кадре. Всё внутри рамки - относительно её левого верхнего угла. */
final class Scene {
    static final int DOWN = 0, LEFT = 1, UP = 2, RIGHT = 3;
    int bx, by, w, h;
    boolean hasBox, hasSoul, blue;
    /** Сколько жёлтого осталось в полосках здоровья, -1 - не видно. */
    int hp = -1;
    int grav = DOWN;
    float sx, sy;
    List<Comp> comps = new ArrayList<>();
    /** Бластеры снаружи рамки. */
    List<Comp> blasters = new ArrayList<>();
    /** Горящие колечки: возвращают рывок в воздухе. Это не угроза. */
    List<Comp> rings = new ArrayList<>();
    /** Есть ли в кадре платформы и с какой скоростью едет весь мир. */
    boolean platforms;
    float scroll;
    /** Предсказанные лучи: {x, y, dx, dy, полуширина, время начала (с), тип}. */
    List<float[]> beams = new ArrayList<>();

    float rx(float x, float y) {
        return grav == DOWN || grav == UP ? x : y;
    }

    float ry(float x, float y) {
        switch (grav) {
            case UP: return h - 1 - y;
            case LEFT: return w - 1 - x;
            case RIGHT: return x;
            default: return y;
        }
    }

    float rvx(float vx, float vy) { return grav == DOWN || grav == UP ? vx : vy; }

    float rvy(float vx, float vy) {
        switch (grav) {
            case UP: return -vy;
            case LEFT: return -vx;
            case RIGHT: return vx;
            default: return vy;
        }
    }

    /** Поворачивает картинку так, чтобы сердце «падало» вниз. */
    Scene canonical() {
        if (grav == DOWN) return this;
        Scene s = new Scene();
        boolean side = grav == LEFT || grav == RIGHT;
        s.w = side ? h : w;
        s.h = side ? w : h;
        s.hasBox = hasBox; s.hasSoul = hasSoul; s.blue = blue;
        s.sx = rx(sx, sy); s.sy = ry(sx, sy);
        for (Comp c : comps) {
            Comp d = new Comp();
            d.type = c.type; d.n = c.n; d.known = c.known; d.born = c.born;
            d.xs = new int[c.n]; d.ys = new int[c.n];
            for (int i = 0; i < c.n; i++) {
                d.xs[i] = Math.round(rx(c.xs[i], c.ys[i]));
                d.ys[i] = Math.round(ry(c.xs[i], c.ys[i]));
            }
            float ax = rx(c.x0, c.y0), bx2 = rx(c.x1, c.y1), ay = ry(c.x0, c.y0), by2 = ry(c.x1, c.y1);
            d.x0 = Math.round(Math.min(ax, bx2)); d.x1 = Math.round(Math.max(ax, bx2));
            d.y0 = Math.round(Math.min(ay, by2)); d.y1 = Math.round(Math.max(ay, by2));
            d.vx = rvx(c.vx, c.vy); d.vy = rvy(c.vx, c.vy);
            s.comps.add(d);
        }
        for (float[] b : beams) {
            s.beams.add(new float[]{rx(b[0], b[1]), ry(b[0], b[1]), rvx(b[2], b[3]), rvy(b[2], b[3]), b[4], b[5], b[6]});
        }
        return s;
    }
}
