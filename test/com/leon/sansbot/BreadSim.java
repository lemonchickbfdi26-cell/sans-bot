package com.leon.sansbot;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

/**
 * Мини-бой с Хлебом по записям настоящего боя: скорости, время горения красных зон, рисунок спирали и опоздание нажатий - оттуда.
 * Аргументы: папка со спрайтами, сколько боёв, [номер атаки или -1], [сколько последних кадров показать при смерти].
 */
public class BreadSim {
    static final int X0 = 705, Y0 = 174, X1 = 895, Y1 = 364;
    static final String[] NAME = {"крошки", "полосы", "крест", "один столб", "спираль"};
    static List<BufferedImage> crumbs = new ArrayList<>(), grains = new ArrayList<>();
    static BufferedImage loaf;
    static final double HOLD = Double.parseDouble(System.getProperty("hold", "55"));
    static final double LATE = Double.parseDouble(System.getProperty("late", "1"));
    static final boolean SHOTS = !Boolean.getBoolean("noshots");
    /** С какого расстояния до середины крошка спирали ранит. */
    static final double HIT = Double.parseDouble(System.getProperty("hit", "20.5"));

    /** Крошка: 0 - столбики (попадание по рисунку), 1 - спираль (по центру). */
    static class B { double x, y, vx, vy; BufferedImage im; int kind; }
    /** Красная зона, потом столб. */
    static class Z { double x0, y0, x1, y1, on, hit, off; }

    static Frame frame(BufferedImage b) {
        Frame f = new Frame();
        f.w = b.getWidth(); f.h = b.getHeight(); f.pixelStride = 4; f.rowStride = f.w * 4;
        f.data = new byte[f.w * f.h * 4];
        int[] p = b.getRGB(0, 0, f.w, f.h, null, 0, f.w);
        for (int i = 0; i < p.length; i++) { f.data[i * 4] = (byte) (p[i] >> 16); f.data[i * 4 + 1] = (byte) (p[i] >> 8); f.data[i * 4 + 2] = (byte) p[i]; }
        return f;
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("look")) {
            for (int i = 1; i < a.length; i++) {
                Bread b = new Bread();
                int k = b.step(frame(ImageIO.read(new File(a[i]))), 1000, 0);
                System.out.println(new File(a[i]).getName() + " keys=" + k + b.record());
            }
            return;
        }
        File[] fs = new File(a[0]).listFiles();
        Arrays.sort(fs);
        for (File f : fs) {
            BufferedImage im = ImageIO.read(f);
            if (f.getName().startsWith("crumb")) crumbs.add(im);
            if (f.getName().startsWith("grain")) grains.add(im);
            if (f.getName().startsWith("loaf")) loaf = im;
        }
        int n = Integer.parseInt(a[1]), only = a.length > 2 ? Integer.parseInt(a[2]) : -1, show = a.length > 3 ? Integer.parseInt(a[3]) : 0;
        for (int kind = 0; kind < NAME.length; kind++) {
            if (only >= 0 && only != kind) continue;
            final int kd = kind;
            final double[] z = new double[6];
            final List<String> dead = new ArrayList<>();
            java.util.stream.IntStream.range(0, n).parallel().forEach(s -> fight(kd, s, show, z, dead));
            System.out.printf("%s: выжил %d/%d, глаза %.0f мкс, план %.0f мкс; смерти %s%n", NAME[kind], (int) z[0], n, z[1] / z[3], z[2] / z[3], dead);
        }
    }

    /** Следующая дырка всегда рядом с прежней. */
    static int walk(int g, Random r) { return Math.max(0, Math.min(4, g + r.nextInt(3) - 1)); }

    static Z zone(double x0, double y0, double x1, double y1, double t, double warn) {
        Z z = new Z();
        z.x0 = Math.max(X0, x0); z.y0 = Math.max(Y0, y0); z.x1 = Math.min(X1, x1); z.y1 = Math.min(Y1, y1);
        z.on = t; z.hit = t + warn; z.off = z.hit + 0.235;
        return z;
    }

    static void fight(int kd, int s, int show, double[] out, List<String> dead) {
        Bread bot = new Bread();
        Random r = new Random(s * 7 + kd);
        double t = 0, x = 800, y = 269, next = 0.4, shot = 1.2, at = -1, phase = r.nextDouble() * 6;
        int gap = 2;
        boolean row = false;
        int wave = 0, cur = 0, want = 0, tick = 0;
        long since = -1000;
        List<B> bs = new ArrayList<>();
        List<Z> zs = new ArrayList<>();
        ArrayDeque<String> tr = new ArrayDeque<>();
        BufferedImage im = new BufferedImage(1600, 720, BufferedImage.TYPE_INT_RGB);
        long eye = 0, plan = 0;
        while (t < 8 && at < 0) {
            tick++;
            t += 1 / 30.0;
            // --- нажатия: чаще доходят к следующему кадру, в трети случаев опаздывают ещё на один
            if (want != cur && t * 1000 - since >= HOLD && r.nextDouble() > (cur == 0 ? 0.25 : 0.35) * LATE) { cur = want; since = (long) (t * 1000); bot.pressed(since, cur); }
            // --- атаки
            if (t > next && t < 7) {
                if (kd == 0) {
                    boolean side = wave++ % 2 == 0;
                    gap = walk(gap, r);
                    for (int i = 0; i < 6; i++) if (i != gap && i != gap + 1) { B b = new B(); b.im = crumbs.get(r.nextInt(crumbs.size())); b.x = side ? X0 - 130 : X1 + 90; b.y = Y0 + 16 + i * 31.5; b.vx = side ? 320 : -320; bs.add(b); }
                    next = t + 0.417;
                } else if (kd == 1) {
                    gap = walk(gap, r);
                    if (wave++ % 4 == 3) { row = !row; gap = Math.max(1, Math.min(3, gap)); }
                    for (int i = 0; i < 5; i++) if (i != gap) zs.add(row ? zone(X0, Y0 + i * 38, X1, Y0 + i * 38 + 38, t, 0.645) : zone(X0 + i * 38, Y0, X0 + i * 38 + 38, Y1, t, 0.645));
                    next = t + 0.9;
                } else if (kd == 2) {
                    zs.add(zone(x - 19, Y0, x + 19, Y1, t, 0.632));
                    zs.add(zone(X0, y - 19, X1, y + 19, t, 0.632));
                    next = t + 0.58;
                } else if (kd == 3) {
                    zs.add(zone(x - 24, Y0, x + 24, Y1, t, 0.431));
                    next = t + 0.565;
                } else if (tick % 4 == 0) {
                    for (int i = 0; i < 6; i++) {
                        double an = Math.toRadians(wave * 7.5 + i * 60) + phase;
                        B b = new B(); b.im = turn(grains.get(r.nextInt(grains.size())), r); b.kind = 1; b.x = 800; b.y = 82; b.vx = Math.cos(an) * 200; b.vy = Math.sin(an) * 200; bs.add(b);
                    }
                    wave++;
                }
            }
            if (kd == 4 && SHOTS && t > shot && t < 7) {
                // посторонняя крошка: из-за края прямо в сердце
                double an = Math.toRadians(r.nextInt(180));
                B b = new B(); b.im = grains.get(r.nextInt(grains.size())); b.kind = 1; b.x = x + Math.cos(an) * 240; b.y = Math.min(450, y + Math.sin(an) * 240);
                double d = Math.hypot(x - b.x, y - b.y); b.vx = (x - b.x) / d * 350; b.vy = (y - b.y) / d * 350; bs.add(b);
                shot = t + 0.5;
            }
            // --- картина
            Graphics2D g = im.createGraphics();
            g.setColor(new Color(33, 17, 4)); g.fillRect(500, 0, 600, 480);
            g.setColor(new Color(0, 191, 0)); g.fillRect(X0 - 5, Y0 - 5, 200, 200);
            g.setColor(Color.BLACK); g.fillRect(X0, Y0, 190, 190);
            g.setColor(new Color(89, 0, 0));
            for (Z q : zs) if (t >= q.on && t < q.hit) g.fillRect((int) q.x0, (int) q.y0, (int) (q.x1 - q.x0), (int) (q.y1 - q.y0));
            for (Z q : zs) if (t >= q.hit && t < q.off) {
                boolean col = q.y1 - q.y0 > 180;
                for (int i = 0; i < 5; i++) { if (col) g.drawImage(loaf, (int) q.x0, Y0 + i * 38, (int) (q.x1 - q.x0), 40, null); else g.drawImage(loaf, X0 + i * 38, (int) q.y0, 40, (int) (q.y1 - q.y0), null); }
            }
            g.setColor(new Color(254, 0, 0)); g.fillRect((int) Math.round(x) - 10, (int) Math.round(y) - 10, 20, 14); g.fillRect((int) Math.round(x) - 6, (int) Math.round(y) + 4, 12, 6);
            boolean ring = false;
            for (B b : bs) {
                b.x += b.vx / 30; b.y += b.vy / 30;
                int w = b.im.getWidth(), h = b.im.getHeight();
                g.drawImage(b.im, (int) (b.x - w / 2.0), (int) (b.y - h / 2.0), null);
                double d = Math.hypot(b.x - x, b.y - y);
                if (d < 42) ring = true;
                if (b.kind == 1 ? d < HIT : Math.abs(b.x - x) < w / 2.0 + 5 && Math.abs(b.y - y) < h / 2.0 + 5) at = t;
            }
            for (Z q : zs) if (t >= q.hit && t < q.off && x + 9.5 > q.x0 && x - 9.5 < q.x1 && y + 9.5 > q.y0 && y - 9.5 < q.y1) at = t;
            if (ring) { g.setColor(new Color(200, 170, 165)); g.drawRoundRect((int) x - 33, (int) y - 33, 66, 66, 30, 30); }
            g.dispose();
            bs.removeIf(b -> b.x < X0 - 250 || b.x > X1 + 250 || b.y > Y1 + 110 || b.y < -250);
            final double tt = t;
            zs.removeIf(q -> tt > q.off);
            // --- бот смотрит кадр и выбирает стрелки
            want = bot.step(frame(im), (long) (t * 1000), cur);
            if (show > 0) { tr.add(String.format("%5d down%d", (long) (t * 1000), cur) + bot.record().replaceAll(" #.*", "")); if (tr.size() > show) tr.poll(); }
            // игра двигает сердце по тому, что нажато сейчас
            x = Math.max(X0 + 10, Math.min(X1 - 10, x + Bread.dx(cur) * 16 / 3.0));
            y = Math.max(Y0 + 10, Math.min(Y1 - 10, y + Bread.dy(cur) * 16 / 3.0));
        }
        synchronized (out) {
            if (at < 0) out[0]++;
            else { dead.add(String.format("%d@%.1f", s, at)); if (show > 0 && dead.size() < 3) { System.out.println("-- бой " + s + ", смерть на " + at); for (String q : tr) System.out.println(q.length() > 330 ? q.substring(0, 330) : q); } }
            out[1] += bot.lookNs / 1000.0; out[2] += bot.planNs / 1000.0; out[3] += tick;
        }
    }

    static BufferedImage turn(BufferedImage b, Random r) {
        int n = 44;
        BufferedImage o = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = o.createGraphics();
        g.rotate(r.nextDouble() * 6.28, n / 2.0, n / 2.0);
        g.drawImage(b, (n - b.getWidth()) / 2, (n - b.getHeight()) / 2, null);
        g.dispose();
        return o;
    }
}
