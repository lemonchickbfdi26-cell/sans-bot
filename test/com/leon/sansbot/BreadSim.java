package com.leon.sansbot;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

/** Мини-бой с Хлебом: те же картинки и тот же размер рамки, что на скриншотах. Аргументы: папка со спрайтами, боёв, скорость крошек, время на реакцию (мс), задержка (мс). */
public class BreadSim {
    static class B { double x, y, vx, vy, go, from, end; BufferedImage im; double acc; }
    static final int X0 = 705, Y0 = 174, X1 = 895, Y1 = 364;
    static List<BufferedImage> crumbs = new ArrayList<>();
    static BufferedImage loaf;
    /** Скорость спирали. */
    static final double SW = Double.parseDouble(System.getProperty("spiral", "200"));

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
                Frame f = frame(ImageIO.read(new File(a[i])));
                int k = b.step(f, 1000, 0);
                System.out.println(new File(a[i]).getName() + " box=" + b.hasBox + " keys=" + k + b.record());
            }
            return;
        }
        File[] fs = new File(a[0]).listFiles();
        Arrays.sort(fs);
        for (File f : fs) if (f.getName().startsWith("crumb")) crumbs.add(ImageIO.read(f)); else if (f.getName().startsWith("loaf")) loaf = ImageIO.read(f);
        int n = Integer.parseInt(a[1]);
        double cs = Double.parseDouble(a[2]), warn = Double.parseDouble(a[3]) / 1000;
        int lat = Integer.parseInt(a[4]);
        for (int kind = a.length > 5 && a[5].startsWith("k") ? a[5].charAt(1) - 48 : 0; kind < 4; kind++) {
            final int kd = kind; final double[] z = new double[8];
            java.util.stream.IntStream.range(0, n).parallel().forEach(s -> {
                long worst = 0, tot = 0, cnt = 0; 
                Bread bot = new Bread();
                Random r = new Random(s * 7 + kd);
                int[] wave = {0}; final int hb = kd == 3 ? 3 : 7; /* спираль при полном размере крошек не проходима вообще */ double t = 0, x = 800, y = 269, next = 0.4; boolean dead = false; double at = 0;
                List<B> bs = new ArrayList<>();
                List<double[]> reds = new ArrayList<>();
                ArrayDeque<String> tr = new ArrayDeque<>();
                ArrayDeque<int[]> eff = new ArrayDeque<>();
                int down = 0, cur = 0; long since = -1000, free = -1000;
                BufferedImage im = new BufferedImage(1600, 720, BufferedImage.TYPE_INT_RGB);
                while (t < 9 && !dead) {
                    t += 1 / 30.0;
                    long ms = (long) (t * 1000);
                    if (t > next && t < 8) {
                        if (kd == 0) {
                            // столбик с дыркой, со случайной стороны
                            boolean side = wave[0]++ % 2 == 0;
                            int gap = 1 + r.nextInt(4);
                            for (int i = 0; i < 6; i++) {
                                if (i == gap || i == gap + (gap < 3 ? 1 : -1)) continue;
                                B b = new B(); b.im = crumbs.get(r.nextInt(crumbs.size()));
                                b.x = side ? X0 - 110 : X1 + 80; b.y = Y0 + 16 + i * 31.5; b.vx = side ? cs : -cs; bs.add(b);
                            }
                            next = t + 0.4;
                        } else if (kd == 1) {
                            int gap = r.nextInt(5);
                            for (int i = 0; i < 5; i++) if (i != gap) { reds.add(new double[]{X0 + 19 + i * 38, -1, t + warn}); for (int q = 0; q < 6; q++) pillar(bs, X0 + 19 + i * 38, q < 1 ? Y0 - 54 : Y0 - 18 + q * 38, t + warn); }
                            next = t + warn + 0.8;
                        } else if (kd == 3) {
                            // клубок пускает шесть лучей, каждый раз чуть повернувшись
                            for (int i = 0; i < 6; i++) {
                                double an = wave[0] * -7.5 * Math.PI / 180 + i * Math.PI / 3 + s;
                                B b = new B(); b.im = crumbs.get(r.nextInt(crumbs.size()));
                                b.x = 800; b.y = 77; b.vx = Math.cos(an) * SW; b.vy = Math.sin(an) * SW; bs.add(b);
                            }
                            wave[0]++;
                            next = t + 27.3 / SW - 1 / 60.0;
                        } else {
                            drop(bs, reds, Math.max(X0 + 19, Math.min(X1 - 19, x)), Y0 - 54, 0, 1, t + warn);
                            drop(bs, reds, X0 - 59, Math.max(Y0 + 19, Math.min(Y1 - 19, y)), 1, 0, t + warn);
                            next = t + warn + 0.25;
                        }
                    }
                    int k = 0;
                    for (int[] e : eff) if (e[0] <= ms - lat) k = e[1];
                    double sp = 160 / 30.0;
                    x = Math.max(X0 + 10, Math.min(X1 - 10, x + Bread.dx(k) * sp));
                    y = Math.max(Y0 + 10, Math.min(Y1 - 10, y + Bread.dy(k) * sp));
                    java.awt.Graphics2D g = im.createGraphics();
                    g.setColor(new java.awt.Color(33, 17, 4)); g.fillRect(0, 0, 1600, 720);
                    g.setColor(new java.awt.Color(0, 191, 0)); g.fillRect(X0 - 5, Y0 - 5, 200, 200);
                    g.setColor(java.awt.Color.BLACK); g.fillRect(X0, Y0, 190, 190);
                    g.setColor(new java.awt.Color(76, 11, 7));
                    for (double[] q : reds) if (t < q[2]) { if (q[1] < 0) g.fillRect((int) q[0] - 19, Y0, 38, 190); else g.fillRect(X0, (int) q[1] - 19, 190, 38); }
                    g.setColor(new java.awt.Color(254, 0, 0)); g.fillRect((int) Math.round(x) - 10, (int) Math.round(y) - 10, 20, 14); g.fillRect((int) Math.round(x) - 6, (int) Math.round(y) + 4, 12, 6);
                    boolean ring = false;
                    for (B b : bs) {
                        if (t > b.go) { b.vx += Math.signum(b.vx) * b.acc / 30; b.vy += Math.signum(b.vy) * b.acc / 30; b.x += b.vx / 30; b.y += b.vy / 30; }
                        if (b.from > t) continue;
                        int w = b.im.getWidth(), h = b.im.getHeight();
                        g.drawImage(b.im, (int) (b.x - w / 2.0), (int) (b.y - h / 2.0), null);
                        double ex = Math.abs(b.x - x) - w / 2.0, ey = Math.abs(b.y - y) - h / 2.0;
                        // попадание: сердце чуть меньше рисунка, как в Deltarune
                        if (ex < 7 && ey < 7) { boolean hit = false;
                            for (int py = 0; py < h && !hit; py += 2) for (int px = 0; px < w; px += 2)
                                if ((b.im.getRGB(px, py) >>> 24) > 128 && Math.abs(b.x - w / 2.0 + px - x) < hb && Math.abs(b.y - h / 2.0 + py - y) < hb) { hit = true; break; }
                            if (hit) { dead = true; at = t; } }
                        if (ex < 24 && ey < 24) ring = true;
                    }
                    if (ring) { g.setColor(java.awt.Color.WHITE); g.drawRoundRect((int) x - 33, (int) y - 33, 66, 66, 30, 30); }
                    g.dispose();
                    final double tt = t; bs.removeIf(b -> b.end > 0 && tt > b.end || b.x < X0 - 130 || b.x > X1 + 130 || b.y > Y1 + 60);
                    long t0 = System.nanoTime();
                    // как настоящий KeyDriver: сначала отпустить (не раньше 55 мс), потом нажать
                    int want = bot.step(frame(im), ms, cur);
                    tr.add(ms + " down" + cur + bot.record()); if (tr.size() > Integer.getInteger("tr", 14)) tr.poll();
                    long d = (System.nanoTime() - t0) / 1000; { worst = Math.max(worst, d); tot += d; cnt++; }
                    if (want != cur) {
                        if (cur != 0) { if (ms - since >= 55) { cur = 0; free = ms; eff.add(new int[]{(int) ms, 0}); bot.pressed(ms, 0);
                                if (want != 0) { cur = want; since = ms + 20; eff.add(new int[]{(int) ms + 8, cur}); bot.pressed(ms + 8, cur); } } }
                        else { cur = want; since = ms; eff.add(new int[]{(int) ms, cur}); bot.pressed(ms, cur); }
                    }
                    if (eff.size() > 200) eff.pollFirst();
                }
                synchronized (z) {
                    if (!dead) z[0]++; else if (a.length > 5) { System.out.println("  kind " + kd + " seed " + s + " умер на " + at); if (a.length > 6) for (String q : tr) System.out.println("    " + q); }
                    z[1] += bot.speed; z[2] += bot.latency; z[3] += tot; z[6] += bot.lookNs / 1000; z[7] += bot.planNs / 1000; z[4] += cnt; z[5] = Math.max(z[5], worst);
                }
            });
            System.out.printf("%s: выжил %d/%d, скорость %.0f, задержка %.0f мс, счёт %d мкс (макс %d), глаза %.0f, план %.0f%n", new String[]{"крошки", "полосы", "крест", "спираль"}[kind], (int) z[0], n, z[1] / n, z[2] / n * 1000, (long) (z[3] / z[4]), (long) z[5], z[6] / z[4], z[7] / z[4]);
        }
    }

    /** По красной полосе разом вырастает столб буханок. */
    static void pillar(List<B> bs, double x, double y, double at) {
        B b = new B(); b.im = y < Y0 - 30 ? loaf : loaf.getSubimage(4, 1, 38, 38); b.x = x; b.y = y; b.from = y < Y0 - 30 ? 0 : at; b.end = at + 0.25; bs.add(b);
    }

    static void drop(List<B> bs, List<double[]> reds, double x, double y, int dx, int dy, double go) {
        B b = new B(); b.im = loaf; b.x = x; b.y = y; b.vx = dx * 420; b.vy = dy * 420; b.acc = 600; b.go = go; bs.add(b);
        reds.add(new double[]{x, dx == 1 ? y : -1, go});
    }
}
