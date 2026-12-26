package com.leon.sansbot;

/** Кадр на входе - кнопки на выходе. Без Android, поэтому проверяется на компьютере. */
final class Brain {
    final Vision vision = new Vision();
    final Tracker tracker = new Tracker();
    final Physics ph = new Physics();
    final Planner planner = new Planner(ph);
    final Lessons lessons = new Lessons();
    final Memory memory = new Memory();
    final Maps maps = new Maps();
    private int hp = -1, hpLow, hpLast;

    /** Задержка от кадра до реакции игры, секунды. */
    float latency = 0.118f;
    boolean dashEnabled = true;
    String status = "жду бой";
    Scene scene = new Scene();

    private int held;
    private long lastDash = -9999, lastHazard = -9999, lastSoul = -9999;
    private long flyUntil;
    private int after;
    private boolean spent;
    int dashes;
    private final float[] hx = new float[6], hy = new float[6];
    private final long[] ht = new long[6];
    private int hn, lastGrav = -1;
    private boolean lastBlue;
    private long steadySince;
    private float steadyX, steadyY;

    Brain() {
        // таблицы большие, распаковываем заранее и не в главном потоке
        new Thread(() -> {
            for (int i = 0; i < 7; i++) Route.get(i);
        }).start();
    }

    void reset() {
        held = 0;
        hn = 0;
        model = null;
        logN = 0;
        giantAt = platAt = releasedAt = -9999;
        launch.reset();
        cross.reset();
        stage.reset();
        cocked = 0;
        maps.reset();
        changedAt = 0;
        tap = 0;
        commitUntil = jumpAgain = flyUntil = 0;
        spent = false;
        fit.cancel();
        lessons.finish();
        memory.finish();
        planner.memory = memory;
        planner.calm = false;
        hp = -1;
        tracker.reset();
        lastHazard = lastSoul = -9999;
        status = "жду бой";
    }

    int step(Frame f, long now) {
        Scene s = vision.look(f, now);
        scene = s;
        boolean guess = false;
        if (s.hasBox && !s.hasSoul && now - lastSoul < (stage.on() ? 700 : 450) && lastSoul > 0) guess = recall(s, now);
        if (!s.hasBox || !s.hasSoul) {
            if (now - lastSoul > 400) {
                tracker.reset();
                lessons.finish();
                memory.finish();
                hp = -1;
                hn = 0;
                status = "жду атаку";
            }
            // сердце мигнуло - секунду ничего не держим
            return idle(now);
        }
        if (!guess) lastSoul = now;
        if (now < flyUntil) {
            if (now >= flyUntil - (long) (latency * 1000) - 30 && after != 0 && now >= commitUntil) {
                // стрелку на выход из рывка жмём заранее, с учётом задержки
                tap = 0;
                committed = false;
                held = after;
                log(now, held);
                hn = 0;
                model = null;
                return held;
            }
            // летим рывком: сердце белеет и оставляет копии, верить глазам пока нельзя
            hn = 0;
            model = null;
            // нажатие уже отправлено: второй раз его слать нельзя, иначе пустое затрёт рывок
            tap = 0;
            committed = now < commitUntil;
            if (!committed) held = 0;
            status = "РЫВОК!";
            return held;
        }
        lessons.see(s, now);
        watchHp(s);
        planner.homeX = lessons.x();
        lessons.exact = memory.scripted() || maps.known() || stage.on();
        if (s.blue) planner.calm = true;
        if (s.platforms) platAt = now;
        else if (maps.known() && s.blue && s.grav == Scene.DOWN && s.w > 170 && s.w < 190 && now - platAt < (maps.tail() ? 5000 : 1500)) {
            // платформа на миг пропала из виду, а мир едет дальше: карту не бросаем
            s.platforms = true;
        }
        if (s.platforms) memory.drop();
        else if (!guess) {
            java.util.List<int[]> seen = new java.util.ArrayList<>();
            for (Comp c : s.comps) seen.add(new int[]{c.type, c.x0, c.x1, c.y0, c.y1});
            memory.see(s, seen, now);
        }
        tracker.update(s, now);
        for (Comp c : s.comps)
            if (c.type != Comp.PLATFORM && c.known && c.hn >= 5 && Math.abs(c.vx) + Math.abs(c.vy) > 12) lastHazard = now;
        if (!s.beams.isEmpty() || s.blue) lastHazard = now;
        // лес и последняя кость едут с разной скоростью, на глаз её тут не измерить
        if (maps.tail()) s.scroll = -60;
        if (s.platforms && s.scroll != 0) planner.ahead = maps.beyond(s, now);
        else {
            maps.reset();
            planner.ahead = new java.util.ArrayList<>();
        }
        stage.see(s, now);
        boolean staged = stage.on() && stage.route() != null;
        if (staged && stage.kind == Stage.TOWER) launch.arm();
        cross.see(s, now);
        planner.stage = staged ? stage : null;
        planner.mapped = maps.known();
        planner.route = staged ? stage.route() : maps.known() ? Route.get(maps.which()) : null;
        planner.off = maps.off();
        planner.world = maps.which() == 0 ? Maps.LOW : Maps.HIGH;
        // широкая рамка без движения = меню, выбирает человек
        if (s.w > 230 && !s.blue || s.w > 255 && now - lastHazard > 900) {
            menu = true;
            status = "меню: выбирай сам";
            return idle(now);
        }

        if (menu) {
            // в меню жал человек, и кнопка в игре могла залипнуть: зажатая ↓ гасит ↑, и прыжка нет.
            // Коротко жмём все четыре стрелки сразу - сердце стоит, а залипшее отпускается.
            menu = false;
            hn = 0;
            return poke(now, 15);
        }

        boolean turned = s.blue && lastBlue && s.grav != lastGrav && !guess;
        if (s.blue != lastBlue || s.grav != lastGrav) hn = 0;
        lastBlue = s.blue;
        lastGrav = s.grav;
        if (guess ? launch.on() : launch.see(s, now)) {
            hn = 0;
            model = null;
            return thrown(s, now);
        }
        if (turned && held != 0 && now >= commitUntil) {
            // перевернуло, а кнопка ещё зажата: «в сторону» только что стало «прыгнуть». Отпускаем
            tap = 0;
            committed = false;
            held = 0;
            changedAt = now;
            log(now, 0);
            return 0;
        }
        if (hn == hx.length) {
            System.arraycopy(hx, 1, hx, 0, hn - 1);
            System.arraycopy(hy, 1, hy, 0, hn - 1);
            System.arraycopy(ht, 1, ht, 0, hn - 1);
            hn--;
        }
        hx[hn] = s.sx;
        hy[hn] = s.sy;
        ht[hn++] = now;
        if (guess) {
            steadySince = 0;
            onsetT = -1;
            fit.cancel();
        } else {
            learnWalk(s, now);
            learnLatency(s, now);
            learnJump(s, now);
        }
        prevSx = s.sx;
        prevSy = s.sy;
        prevT = now;
        float latency = this.latency + lessons.lag();
        long latMs = (long) (latency * 1000);
        float vUp = s.blue ? trackV(s, now, latMs) : 0;
        int steps = Math.max(1, Math.round(latency / Physics.DT * 2));
        int[] pending = new int[steps];
        for (int i = 0; i < steps; i++) pending[i] = keysAt(now - latMs + (long) ((i + 0.5f) * latMs / steps));
        int before = keysAt(now - latMs - 5);
        tap = 0;
        if (now < commitUntil) {
            committed = true;
            return held;
        }
        committed = false;
        if (cocked != 0) {
            // стрелки отпущены, ждём, пока игра это заметит, - и только потом рывок
            if (now < cockedAt) return held = 0;
            int k = cocked;
            cocked = 0;
            return dash(k, now);
        }
        // честно нажали, а сердце не взлетело: противоположная стрелка залипла в игре
        if (s.blue && fit.dud >= 1) return poke(now, Planner.fromCanon(Planner.D, s.grav));
        // рывок нужен только на платформах; среди костей он уносит из безопасного центра
        boolean plat = false;
        for (Comp c : s.comps) plat |= c.type == Comp.PLATFORM;
        boolean dashOk = dashEnabled && (plat || s.platforms || stage.on() && stage.kind != Stage.HAIL) && s.blue && now - lastDash > 420;
        Scene k0 = s;
        if (plat && s.blue && s.grav == Scene.DOWN) {
            if (planner.stands(k0) && now - lastDash > 420) spent = false;
            for (Comp c : maps.known() ? planner.ahead : new java.util.ArrayList<Comp>()) if (c.type == Maps.RING && Math.abs(s.sx - (c.x0 + c.x1) / 2f) < 8 && Math.abs(s.sy - (c.y0 + c.y1) / 2f) < 8) spent = false;
        } else spent = false;
        planner.dashSpent = spent;
        if (!s.blue) {
            int edge = giants(s, now);
            if (edge >= 0) return edge;
        }
        // игра теряет нажатие, если перед ним было совсем короткое: начатое держим хотя бы три кадра
        boolean fresh = (held & 15) != 0 && now - changedAt < MIN_PRESS;
        if (memory.drill() && s.blue) return fresh ? held & 15 : drill(s, now);
        if (s.blue && s.grav == Scene.UP && Math.abs(s.w - 87) < 4 && s.comps.isEmpty() && !memory.knows()) {
            // сейчас пойдёт волна: место под неё занимаем заранее, пока голубой кости ещё нет
            int k = fresh ? held & 15 : s.sx < WAVE_X - (held != 0 ? 5 : 3) ? Planner.R : s.sx > WAVE_X + (held != 0 ? 5 : 3) ? Planner.L : 0;
            if (k != held) changedAt = now;
            held = k;
            log(now, k);
            status = "жду волну";
            return k;
        }
        planner.noJump = now < jumpAgain ? (int) Math.ceil((jumpAgain - now) / 33.4) : 0;
        planner.recent = now - releasedAt < GAP - 15;
        long t0 = System.nanoTime();
        int keys;
        if (cross.on() && !s.blue) {
            float px = s.sx, py = s.sy, one = ph.walk * latMs / 33.3f / steps;
            for (int p : pending) {
                px = Math.max(3, Math.min(s.w - 4, px + (((p & Planner.R) != 0 ? 1 : 0) - ((p & Planner.L) != 0 ? 1 : 0)) * one));
                py = Math.max(3, Math.min(s.h - 4, py + (((p & Planner.D) != 0 ? 1 : 0) - ((p & Planner.U) != 0 ? 1 : 0)) * one));
            }
            keys = cross.plan(s, px, py, latMs, held, now);
            planner.hop = 0;
            planner.danger = cross.danger;
        } else keys = planner.plan(s, vUp, held & 15, latency, dashOk, pending, before);
        float spentMs = (System.nanoTime() - t0) / 1e6f;
        if (adaptive) planner.quality = spentMs > 28 ? Math.max(.05f, planner.quality * Math.max(.4f, 24 / spentMs)) : Math.min(1, planner.quality * (spentMs < 14 ? 1.15f : 1));
        // угроз нет - и прыгать незачем: в прыжке любая голубая кость бьёт
        if (s.blue && !s.platforms && s.comps.isEmpty() && s.beams.isEmpty() && (keys & Planner.Z) == 0) {
            keys &= ~Planner.fromCanon(Planner.U, s.grav);
            planner.hop = 0;
        }
        if (fresh) {
            keys = held & 15;
            planner.hop = 0;
        } else if (stuck(s, now)) {
            keys = 0;
            planner.hop = 0;
        }
        // пока держим длинный прыжок, стороны не меняем: смена кнопок оборвала бы прыжок
        int up = s.blue ? Planner.fromCanon(Planner.U, s.grav) : 0;
        if ((held & up) != 0 && (keys & up) != 0 && (keys & Planner.Z) == 0 && planner.route == null) keys = held & 15;
        if ((keys & Planner.Z) != 0) {
            if ((held & 15) != 0 || now - releasedAt < GAP - 15) {
                cocked = keys;
                cockedAt = ((held & 15) != 0 ? now : releasedAt) + GAP;
                if (held != 0) { changedAt = now; releasedAt = late(now); cockedAt = releasedAt + GAP; }
                held = 0;
                log(now, 0);
                status = "готовлю рывок";
                return 0;
            }
            return dash(keys, now);
        }
        if ((keys & 15) != (held & 15)) steadySince = 0;
        if (prevQuiet && (keys & prevMask) != 0 && (keys & Planner.Z) == 0) {
            onsetT = now;
            onX = prevX;
            onY = prevY;
            prevQuiet = false;
        }
        if (keys != held) {
            changedAt = now;
            if ((held & 15) != 0 && (keys & 15) == 0) releasedAt = late(now);
        }
        held = keys;
        log(now, keys);
        if (planner.hop > 0) {
            // низкий прыжок: длину нажатия задаём сразу, до миллисекунды, и не дёргаем кнопку
            tap = Math.round(planner.hop * Physics.DT * 1000);
            jumpKey = Planner.fromCanon(Planner.U, s.grav);
            commitUntil = now + tap;
            held = keys & ~jumpKey;
            log(commitUntil, held);
            // длинное нажатие телефон отпускает позже, чем обещано: рывок сразу после него терял стрелку и летел прямо вверх
            if ((held & 15) == 0) releasedAt = commitUntil + 25;
            fit.press(now, tap);
            jumpAgain = now + 330;
        }
        status = (stage.on() ? stage.kind == Stage.GUNS ? "пушки! " : stage.kind == Stage.HAIL ? "потолок! " : "башня! " : cross.on() ? "столбы! " : maps.known() ? "по карте! " : memory.knows() ? "помню! " : "") + (s.blue ? "синее " + "↓←↑→".charAt(s.grav) : "красное") + "  угроз: " + s.comps.size()
                + (s.beams.isEmpty() ? "" : " +луч " + s.beams.size()) + (planner.danger > 60 ? "  !!!" : "");
        return keys;
    }

    private int cocked;
    private long late(long now) { return now - commitUntil < 70 ? now + 25 : now; }

    private long cockedAt, releasedAt = -9999;
    /** Записи: рывок срабатывал каждый раз, когда стрелки до него были отпущены хотя бы два кадра, и ни разу, когда меньше. */
    static int GAP = 80;
    private static final float WAVE_X = 74;

    private int dash(int keys, long now) {
        after = (keys & Planner.AL) != 0 ? Planner.L : (keys & Planner.AR) != 0 ? Planner.R : 0;
        keys &= 31;
        // рывок - одно цельное нажатие: стрелки и Z вместе, и ничем его не перебиваем
        lastDash = now;
        spent = true;
        tap = 110;
        jumpKey = 31;
        committed = false;
        commitUntil = now + tap;
        flyUntil = now + (long) (latency * 1000) + (Physics.DASH_WAIT + Physics.DASH_STEPS) * 33 + 30;
        log(now, keys);
        held = 0;
        log(commitUntil, 0);
        fit.cancel();
        onsetT = -1;
        steadySince = 0;
        dashes++;
        status = "РЫВОК!";
        return keys;
    }

    final Stage stage = new Stage();
    final Launch launch = new Launch();
    final Cross cross = new Cross();
    /** Подстраиваться под скорость телефона (в симуляторе выключено, чтобы прогоны повторялись). */
    boolean adaptive = true;

    static int MIN_PRESS = 50, TAP = 112;
    private long platAt = -9999, changedAt, giantAt = -9999, stillAt;
    private float stillX, stillY;

    /** Держим стрелку, а сердце стоит посреди рамки: игра нажатие потеряла, надо отпустить и нажать заново. */
    private boolean stuck(Scene s, long now) {
        if (s.blue || (held & 15) == 0 || Math.abs(s.sx - stillX) + Math.abs(s.sy - stillY) > 1.2f) {
            stillX = s.sx;
            stillY = s.sy;
            stillAt = now;
            return false;
        }
        boolean wall = (held & 1) != 0 && s.sx < 4.2f || (held & 4) != 0 && s.sy < 3.7f || (held & 2) != 0 && s.sx > s.w - 5.7f || (held & 8) != 0 && s.sy > s.h - 5.7f;
        if (wall || now - stillAt < 170 || now - changedAt < 230) return false;
        stillAt = now;
        return true;
    }

    /** Два огромных бластера заливают всё, кроме кромки. Встаём к краю и не отходим, пока луч не погаснет совсем. */
    private int giants(Scene s, long now) {
        int n = 0;
        for (Comp c : s.blasters) if (c.h() > 80) n++;
        boolean glow = false;
        for (Comp c : s.comps) glow |= c.w() >= s.w - 2 && c.h() >= 6;
        if (n > 0 || glow && now - giantAt < 600) giantAt = now;
        // во вспышке не видно ничего, поэтому ждём ещё чуть-чуть
        if (now - giantAt > 90 || s.w > 110) return -1;
        int keys = s.sy < s.h / 2f ? Planner.U : Planner.D;
        if (stuck(s, now)) keys = 0;
        if (keys != held) {
            if ((held & 15) != 0 && now - changedAt < MIN_PRESS) return held;
            changedAt = now;
        }
        held = keys;
        log(now, keys);
        status = "гиганты: стою у края";
        return keys;
    }

    /** Бросили о стену: длинный прыжок и рывок прочь от неё, ровно к началу луча. */
    private int thrown(Scene s, long now) {
        tap = 0;
        if (now < commitUntil) {
            committed = true;
            return held;
        }
        committed = false;
        int away = Planner.fromCanon(Planner.U, launch.grav), latMs = (int) ((latency + lessons.lag()) * 1000);
        status = "швыряет " + "↓←↑→".charAt(launch.grav) + "  луч через " + Math.max(0, launch.left(now)) + " мс";
        int a = launch.act(now, latMs);
        if (a == Launch.DASH && dashEnabled) return dash(away | Planner.Z, now);
        if (a == Launch.JUMP) {
            tap = launch.hold;
            jumpKey = away;
            commitUntil = now + tap;
            log(now, away);
            held = 0;
            log(commitUntil, 0);
            releasedAt = commitUntil + 25;
            changedAt = now;
            return away;
        }
        if (held != 0) {
            changedAt = now;
            releasedAt = now;
            log(now, 0);
        }
        return held = 0;
    }

    /** Известная атака как ритм-игра: стоим на месте и прыгаем точно по нотам. */
    private int drill(Scene s, long now) {
        boolean side = s.grav == Scene.LEFT || s.grav == Scene.RIGHT;
        float p = side ? s.sy : s.sx, home = memory.home();
        float[] lead = new float[1];
        float left = memory.untilBeat(p, lead);
        float reach = 124 + lessons.lag() * 1000 + (latency - 0.118f) * 1000;
        int keys = 0;
        jumpKey = Planner.fromCanon(Planner.U, s.grav);
        boolean ground = s.ry(s.sx, s.sy) > (side ? s.w : s.h) - 7;
        float wait = Float.isNaN(left) ? 9999 : left - lead[0] - reach;
        boolean blueBone = false;
        for (Comp c : s.comps) blueBone |= c.type == Comp.CYAN;
        if (memory.hold() > 0 && (Float.isNaN(left) || blueBone)) {
            // голубая рядом - замереть; прыжок отыгран - навстречу волне
            if (Float.isNaN(left) && memory.goLeft()) keys = Planner.L;
        } else if (home >= 0 && Math.abs(p - home) > (held != 0 ? 1.5f : 3) && wait > 130) {
            keys = side ? (p > home ? Planner.U : Planner.D) : p > home ? Planner.L : Planner.R;
        }
        // кадр приходит раз в ~30 мс: жмём на ближайшем к нужному моменту
        if (wait < 16 && now >= jumpAgain) {
            tap = memory.hold() > 0 ? memory.hold() : home >= 0 ? TAP : 100;
            keys = jumpKey;
            commitUntil = now + tap;
            // кнопке прыжка нужно побыть отпущенной, иначе игра не заметит нового нажатия
            jumpAgain = Math.max(now + 330, commitUntil + 70);
            if ((held & 15) == 0) releasedAt = commitUntil + 25;
            log(now, keys);
            held = 0;
            log(commitUntil, 0);
            fit.press(now, tap);
            status = "ритм! " + Math.round(memory.miss * 10) / 10f + (ground ? "" : " в воздухе");
            return keys;
        }
        if (keys != held) changedAt = now;
        held = keys;
        log(now, keys);
        status = "ритм! жду " + (wait > 9000 ? "-" : Math.round(wait)) + " мс";
        return keys;
    }

    /** Больше нуля - нажать прыжок ровно на столько миллисекунд. */
    int tap, jumpKey;
    /** Идёт заданное нажатие, новых команд нет. */
    boolean committed;
    private long commitUntil, jumpAgain;
    final JumpFit fit = new JumpFit(ph);

    /** Нажатие сорвалось: этот прыжок для измерений не годится. */
    volatile boolean broken;

    private void learnJump(Scene s, long now) {
        if (broken) {
            broken = false;
            fit.cancel();
        }
        if (!s.blue) {
            fit.cancel();
            return;
        }
        for (Comp c : s.comps) if (c.type == Comp.PLATFORM) fit.cancel();
        float floor = (s.grav == Scene.DOWN || s.grav == Scene.UP ? s.h : s.w) - Physics.R - 0.5f;
        float lag = fit.see(now, floor - s.ry(s.sx, s.sy));
    }

    /** Мы только что были в меню. */
    private boolean menu;

    /** Коротко нажать и отпустить кнопки, чтобы игра их точно отпустила. */
    private int poke(long now, int k) {
        tap = 40;
        jumpKey = k;
        committed = false;
        commitUntil = now + tap;
        held = 0;
        log(now, k);
        log(commitUntil, 0);
        fit.cancel();
        fit.dud = 0;
        onsetT = -1;
        steadySince = 0;
        status = "отпускаю кнопки";
        return k;
    }

    /** Полоски здоровья укоротились и так и остались - значит, ударили. */
    private void watchHp(Scene s) {
        if (s.hp < 0) return;
        if (hp < 0 || s.hp > hp) {
            hp = s.hp;
            hpLow = 0;
        } else if (s.hp <= hp - 3) {
            hpLow = Math.abs(s.hp - hpLast) <= 1 ? hpLow + 1 : 1;
            if (hpLow >= 3) {
                lessons.hit();
                hp = s.hp;
                hpLow = 0;
            }
        } else hpLow = 0;
        hpLast = s.hp;
    }

    private float prevSx, prevSy;
    private long prevT;

    /** Луч закрыл сердце: считаем, где оно сейчас, по нажатым кнопкам. */
    private boolean recall(Scene s, long now) {
        s.hasSoul = true;
        s.blue = lastBlue;
        s.grav = Math.max(0, lastGrav);
        s.sx = prevSx;
        s.sy = prevSy;
        long lat = (long) (latency * 1000);
        float dt = (now - prevT) / 1000f;
        if (s.blue) {
            if (model == null) return true;
            Scene c = s.canonical();
            Planner.St q = planner.advance(c, model, Planner.toCanon(keysAt(now - lat), s.grav), Planner.toCanon(keysAt(prevT - lat), s.grav), dt);
            // обратно в экранные координаты
            switch (s.grav) {
                case Scene.UP: s.sx = q.x; s.sy = s.h - 1 - q.y; break;
                case Scene.LEFT: s.sy = q.x; s.sx = s.w - 1 - q.y; break;
                case Scene.RIGHT: s.sy = q.x; s.sx = q.y; break;
                default: s.sx = q.x; s.sy = q.y;
            }
            return true;
        }
        int k = keysAt(now - lat);
        float d = ph.walk * dt / Physics.DT;
        s.sx += d * (((k & 2) != 0 ? 1 : 0) - ((k & 1) != 0 ? 1 : 0));
        s.sy += d * (((k & 8) != 0 ? 1 : 0) - ((k & 4) != 0 ? 1 : 0));
        s.sx = Math.max(3, Math.min(s.w - 4, s.sx));
        s.sy = Math.max(3, Math.min(s.h - 4, s.sy));
        return true;
    }

    private int idle(long now) {
        tap = 0;
        committed = false;
        commitUntil = 0;
        fit.cancel();
        model = null;
        log(now, 0);
        return held = 0;
    }

    // журнал нажатий: что и когда бот попросил нажать
    private final int[] logK = new int[64];
    private final long[] logT = new long[64];
    private int logN;

    private void log(long t, int k) {
        logK[logN & 63] = k;
        logT[logN & 63] = t;
        logN++;
    }

    private int keysAt(long t) {
        for (int i = logN - 1; i >= 0 && i > logN - 60; i--) if (logT[i & 63] <= t) return logK[i & 63];
        return 0;
    }

    private Planner.St model;
    private long modelT;
    private int modelH, modelW;

    /** Вертикальная скорость: модель прыжка, поправленная тем, что видно на экране. */
    private float trackV(Scene s, long now, long latMs) {
        Scene c = s.canonical();
        Planner.St n = new Planner.St();
        n.x = c.sx;
        n.y = c.sy;
        float dt = (now - modelT) / 1000f;
        // рамка на ходу растёт вверх: сердце от этого не падает, просто потолок уехал
        if (model != null && Math.abs(c.w - modelW) < 4) model.y += c.h - modelH;
        modelH = c.h;
        modelW = c.w;
        if (hn >= 2 && model != null && dt > 0.004f && dt < 0.2f) {
            int g = s.grav;
            float meas = (model.y - n.y) / dt * Physics.DT;
            // нажатия могли смениться между кадрами - идём мелкими шагами
            Planner.St q = model;
            int parts = Math.max(1, Math.round(dt / 0.012f));
            for (int i = 0; i < parts; i++) {
                long a = modelT - latMs + (long) (dt * 1000 * i / parts), b = modelT - latMs + (long) (dt * 1000 * (i + 1) / parts);
                q = planner.advance(c, q, Planner.toCanon(keysAt(b), g), Planner.toCanon(keysAt(a), g), dt / parts);
            }
            float err = q.y - n.y; // плюс - на экране сердце выше, чем думали
            if (Math.abs(err) < 2.2f) n.v = q.v + 0.35f * err / (dt / Physics.DT);
            else n.v = meas;
        }
        n.v = Math.max(-4.5f, Math.min(3.2f, n.v));
        model = n;
        modelT = now;
        return n.v;
    }

    /** Меряем задержку: сколько прошло от «нажми» до того, как сердце сдвинулось. */
    boolean autoLatency = true;
    private long quietSince = -1, onsetT = -1;
    private float onX, onY;

    private void learnLatency(Scene s, long now) {
        boolean side = s.blue && (s.grav == Scene.LEFT || s.grav == Scene.RIGHT);
        int mask = !s.blue ? 15 : side ? Planner.U | Planner.D : Planner.L | Planner.R;
        int k = held & mask;
        float p = side ? s.sy : s.sx, q = s.blue ? 0 : s.sy;
        if (onsetT >= 0) {
            float d = Math.max(Math.abs(p - onX), Math.abs(q - onY));
            if (now - onsetT > 400 || k == 0 || s.comps.stream().anyMatch(c -> c.type == Comp.PLATFORM)) {
                onsetT = -1;
            } else if (d >= 0.9f) {
                float sample = (now - onsetT) / 1000f - d / ph.walk * Physics.DT;
                if (autoLatency && sample > 0.09f && sample < 0.15f) latency = Math.max(0.105f, Math.min(0.135f, latency + (sample - latency) * 0.15f));
                onsetT = -1;
            }
        }
        if (k != 0 || (held & Planner.Z) != 0) quietSince = -1;
        else if (quietSince < 0) quietSince = now;
        prevQuiet = quietSince >= 0 && now - quietSince > 150;
        prevX = p;
        prevY = q;
        prevMask = mask;
    }

    private boolean prevQuiet;
    private float prevX, prevY;
    private int prevMask;

    /** Меряем настоящую скорость ходьбы сердца, когда кнопка долго зажата. */
    private void learnWalk(Scene s, long now) {
        int k = held & 15;
        boolean one = k == Planner.L || k == Planner.R || (!s.blue && (k == Planner.U || k == Planner.D));
        if (s.blue && s.grav != Scene.DOWN && s.grav != Scene.UP) one = false;
        if (!one || (held & Planner.Z) != 0 || now - lastDash < 500) {
            steadySince = 0;
            return;
        }
        if (steadySince == 0) {
            steadySince = now;
            return;
        }
        long t = now - steadySince;
        if (t > 130 && steadyX < 0) {
            steadyX = s.sx;
            steadyY = s.sy;
            steadyT = now;
        } else if (t <= 130) steadyX = -1;
        else if (now - steadyT > 100) {
            boolean wall = s.sx < 6 || s.sy < 6 && !s.blue || s.sx > s.w - 7 || s.sy > s.h - 7 && !s.blue;
            float d = Math.max(Math.abs(s.sx - steadyX), s.blue ? 0 : Math.abs(s.sy - steadyY));
            float v = d / ((now - steadyT) / 1000f) * Physics.DT;
            // на платформе скорость складывается с её движением - не учимся
            boolean plat = false;
            for (Comp c : s.comps) plat |= c.type == Comp.PLATFORM;

            steadySince = 0;
        }
    }

    private long steadyT;
}
