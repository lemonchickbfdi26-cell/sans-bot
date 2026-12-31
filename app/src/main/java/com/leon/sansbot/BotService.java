package com.leon.sansbot;

import android.accessibilityservice.AccessibilityService;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Панелька поверх игры и главный цикл бота. */
public class BotService extends AccessibilityService {

    static volatile BotService instance;

    /** Где кнопки игры на экране 1600x720 (с твоего скриншота), в долях экрана: ←, →, ↑, ↓, Z. */
    private static final float[] DEF = {
            275f / 1600, 572f / 720, 430f / 1600, 572f / 720,
            1376f / 1600, 404f / 720, 1376f / 1600, 572f / 720,
            1268f / 1600, 229f / 720};
    /** То же для игры с Хлебом (ru.jjk.hlebbattles): точки на экране 1600x720. */
    private static final float[] DEF_BREAD = {426, 569, 560, 569, 1145, 457, 1145, 605, 1055, 299};
    private static final String BREAD_APP = "ru.jjk.hlebbattles";
    private static final String[] NAMES = {"←", "→", "↑", "↓", "Z"};

    private WindowManager wm;
    private Handler ui;
    private HandlerThread keyThread;
    private KeyDriver keys;
    private LinearLayout panel;
    private Button play, dash, mode;
    private TextView info;
    private View calib;
    private SharedPreferences prefs;

    private final Brain brain = new Brain();
    private final Bread bread = new Bread();
    /** Дерёмся с Хлебом, а не с Сансом. */
    private volatile boolean hleb;
    private volatile boolean running;
    private Thread loop;

    @Override
    protected void onServiceConnected() {
        instance = this;
        ui = new Handler(getMainLooper());
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        prefs = getSharedPreferences("sansbot", MODE_PRIVATE);
        // физику игры больше не подгоняем: она измерена по записям, а старое «обучение» её только портило
        brain.latency = Math.max(0.105f, Math.min(0.135f, prefs.getFloat("lat5", brain.latency)));
        brain.lessons.load(prefs.getString("lessons3", ""));
        loadMemory();
        brain.dashEnabled = prefs.getBoolean("dash", true);
        hleb = prefs.getBoolean("hleb", false);
        bread.latency = Math.max(0.01f, Math.min(0.15f, prefs.getFloat("hlebLat2", bread.latency)));
        keyThread = new HandlerThread("keys");
        keyThread.start();
        keys = new KeyDriver(this, new Handler(keyThread.getLooper()));
        loadPos();
        buildPanel();
    }

    private void loadPos() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        float w = Math.max(dm.widthPixels, dm.heightPixels), h = Math.min(dm.widthPixels, dm.heightPixels);
        float[] p = new float[10];
        for (int i = 0; i < 10; i++) {
            float side = i % 2 == 0 ? w : h;
            float def = !hleb ? DEF[i] : i % 2 == 0 ? .5f + (DEF_BREAD[i] - 800) * h / 720 / w : DEF_BREAD[i] / 720;
            p[i] = Math.round(prefs.getFloat((hleb ? "h" : "p") + i, def) * side);
        }
        keys.pos = p;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private Button btn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setTextSize(13);
        // тёмные, чтобы бот не путал их с белой рамкой боя
        b.setBackgroundColor(0xFF3A3A3A);
        b.setTextColor(Color.LTGRAY);
        b.setAllCaps(false);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)));
        return b;
    }

    private void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xCC202020);
        play = btn("▶ Старт");
        play.setOnClickListener(v -> {
            if (running) stopBot();
            else startBot();
        });
        panel.addView(play);
        mode = btn("");
        mode.setOnClickListener(v -> setMode(!hleb));
        panel.addView(mode);
        dash = btn("");
        dash.setOnClickListener(v -> {
            brain.dashEnabled = !brain.dashEnabled;
            prefs.edit().putBoolean("dash", brain.dashEnabled).apply();
            showDash();
        });
        showDash();
        panel.addView(dash);
        Button cal = btn("⚙ Кнопки");
        cal.setOnClickListener(v -> calibrate());
        panel.addView(cal);
        Button send = btn("📤 Запись");
        send.setOnClickListener(v -> {
            if (running) {
                shareAfter = true;
                stopBot();
            } else share();
        });
        panel.addView(send);
        info = new TextView(this);
        info.setTextColor(Color.LTGRAY);
        info.setTextSize(10);
        info.setPadding(dp(4), dp(2), dp(4), dp(2));
        info.setText("выключен");
        panel.addView(info);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(92), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.y = dp(8);
        wm.addView(panel, lp);
        panel.setVisibility(landscape() ? View.VISIBLE : View.GONE);
    }

    /** Переключает бой: у Санса и у Хлеба разные глаза, мозги и кнопки. */
    private void setMode(boolean h) {
        if (h == hleb || calib != null) return;
        stopBot();
        hleb = h;
        prefs.edit().putBoolean("hleb", h).apply();
        loadPos();
        showDash();
    }

    private void showDash() {
        mode.setText(hleb ? "Бой: Хлеб" : "Бой: Санс");
        dash.setVisibility(hleb ? View.GONE : View.VISIBLE);
        dash.setText(brain.dashEnabled ? "Рывок: да" : "Рывок: нет");
    }

    private boolean landscape() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (panel == null) return;
        boolean land = c.orientation == Configuration.ORIENTATION_LANDSCAPE;
        panel.setVisibility(land ? View.VISIBLE : View.GONE);
        if (!land) stopBot();
    }

    private void startBot() {
        if (CaptureService.instance == null) {
            info.setText("Сначала разреши видеть экран в приложении бота");
            return;
        }
        if (calib != null) return;
        if (loop != null && loop.isAlive()) return;
        loadPos();
        running = true;
        play.setText("⏸ Стоп");
        loop = new Thread(this::run, "bot");
        loop.setPriority(Thread.MAX_PRIORITY);
        loop.start();
    }

    private void stopBot() {
        if (!running) return;
        running = false;
        keys.set(0);
        play.setText("▶ Старт");
        info.setText("выключен");
        prefs.edit().putFloat("lat5", brain.latency).putFloat("hlebLat2", bread.latency).apply();
    }

    private void run() {
        long seq = -1, lastFrame = SystemClock.uptimeMillis(), lastUi = 0;
        int frames = 0;
        final boolean loaf = hleb;
        brain.reset();
        bread.reset();
        keys.listener = loaf ? bread : null;
        synchronized (log) {
            log.setLength(0);
        }
        try {
            while (running) {
                CaptureService cap = CaptureService.instance;
                if (cap == null) {
                    ui.post(() -> {
                        stopBot();
                        info.setText("Запись экрана выключилась");
                    });
                    break;
                }
                Frame f = cap.grab();
                long now = SystemClock.uptimeMillis();
                if (f == null || f.seq == seq) {
                    // игра замерла - на всякий случай отпускаем кнопки
                    if (now - lastFrame > 300) keys.set(0);
                    SystemClock.sleep(3);
                    continue;
                }
                seq = f.seq;
                lastFrame = now;
                if (loaf) {
                    int k = bread.step(f, now, keys.down);
                    if (!running) break;
                    keys.set(k);
                    recordBread(now);
                    frames++;
                    if (now - lastUi > 500) {
                        final String t = bread.status + "\n" + Math.round(frames * 1000f / Math.max(1, now - lastUi)) + " к/с, "
                                + Math.round(bread.latency * 1000) + " мс\nсердце " + Math.round(bread.speed) + "\nсбоев " + keys.cancels;
                        frames = 0;
                        lastUi = now;
                        ui.post(() -> {
                            if (running) info.setText(t);
                        });
                    }
                    continue;
                }
                if (keys.cancels != seenCancels) {
                    seenCancels = keys.cancels;
                    brain.broken = true;
                }
                int k = brain.step(f, now);
                long spent = SystemClock.uptimeMillis() - now;
                if (spent > 24) brain.planner.width = Math.max(140, brain.planner.width - 20);
                else if (spent < 14) brain.planner.width = Math.min(400, brain.planner.width + 5);
                if (!running) break;
                if (brain.tap > 0) keys.tap(k, brain.jumpKey, brain.tap);
                else if (!brain.committed) keys.set(k);
                record(now, k);
                frames++;
                if (now - lastUi > 500) {
                    // уроки сохраняем на ходу: приложение могут закрыть в любой момент
                    String les = brain.lessons.save();
                    if (!les.equals(savedLessons)) prefs.edit().putString("lessons3", savedLessons = les).apply();
                    final String t = brain.status + "\n" + Math.round(frames * 1000f / Math.max(1, now - lastUi)) + " к/с, "
                            + Math.round(brain.latency * 1000) + " мс\n" + facts();
                    if (brain.memory.version != savedMemory) saveMemory();
                    frames = 0;
                    lastUi = now;
                    ui.post(() -> {
                        if (running) info.setText(t);
                    });
                }
            }
        } catch (Throwable e) {
            ui.post(() -> {
                stopBot();
                info.setText("Ошибка: " + e);
            });
        } finally {
            keys.set(0);
            brain.memory.finish();
            if (brain.memory.version != savedMemory) saveMemory();
            saveLog();
            if (shareAfter) ui.postDelayed(this::share, 400);
        }
    }

    private int seenCancels;
    private String savedLessons = "";
    private float bone;
    private int savedMemory;

    private File memoryFile() { return new File(getFilesDir(), "attacks2.txt"); }

    /** Атаки, которые бот запомнил в прошлых боях. */
    private void loadMemory() {
        File f = memoryFile();
        if (!f.exists()) return;
        try {
            brain.memory.load(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            f.delete();
        }
    }

    private void saveMemory() {
        savedMemory = brain.memory.version;
        File tmp = new File(getFilesDir(), "attacks.tmp");
        try {
            Files.write(tmp.toPath(), brain.memory.save().getBytes(StandardCharsets.UTF_8));
            tmp.renameTo(memoryFile());
        } catch (Exception ignored) { }
    }

    /** Числа, по которым настраивается бот. Видны на любом скриншоте. */
    private String facts() {
        for (Comp c : brain.scene.comps)
            if (c.type != Comp.PLATFORM && c.hn >= 8 && Math.abs(c.vx) > 20) bone = Math.abs(c.vx) * 2;
        JumpFit j = brain.fit;
        return "атак знаю: " + (Memory.BUILT_IN + 2 + brain.memory.learned()) + ", рывков " + brain.dashes + "\n" + brain.lessons.brief() + "\nсбоев " + keys.cancels + ": " + keys.kinds[0] + "/" + keys.kinds[1] + "/" + keys.kinds[2] + "/" + keys.kinds[3]
                + "\nкости " + Math.round(bone)
                + "\nпрыжок " + j.lastHold + "→" + j.lastTop + "/" + j.lastAir;
    }

    private final StringBuilder log = new StringBuilder();
    private int lastCancels;
    private volatile boolean shareAfter;
    private volatile Uri lastLog;

    /** Открывает обычное окно «Поделиться» с последней записью боя. */
    private void share() {
        shareAfter = false;
        if (lastLog == null) {
            info.setText("Записи пока нет: сначала бой с ▶");
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_STREAM, lastLog);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent c = Intent.createChooser(i, "Запись боя");
        c.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(c);
        } catch (RuntimeException e) {
            info.setText("Файл лежит в Загрузках");
        }
    }

    /** Одна строка на кадр: где сердце и кости и что нажал бот. Картинок и звука в записи нет. */
    private void record(long now, int k) {
        Scene s = brain.scene;
        if (!s.hasBox || !s.hasSoul) return;
        synchronized (log) {
            if (log.length() > 6_000_000) return;
            log.append(now).append(" b").append(s.bx).append(',').append(s.by).append(',').append(s.w).append(',').append(s.h)
                    .append(" s").append(s.sx).append(',').append(s.sy).append(s.blue ? " B" : " R").append(s.grav)
                    .append(" k").append(k).append(" t").append(brain.tap).append(brain.committed ? " c" : "")
                    .append(" d").append(Math.round(brain.planner.danger)).append(" L").append(Math.round(brain.latency * 1000))
                    .append(" J").append(brain.ph.jump).append(" W").append(brain.ph.walk).append(" G").append(brain.ph.grav).append(" C").append(brain.ph.cut).append(" H").append(s.hp).append(" E").append(Math.round(brain.lessons.lag() * 1000)).append(',').append(Math.round(brain.lessons.x()))
                    .append(" M").append(brain.memory.knows() ? brain.memory.scripted() ? 2 : 1 : 0).append(',').append(Math.round(brain.memory.clock())).append(',').append(Math.round(brain.memory.miss * 10))
                    .append(" P").append(brain.maps.known() ? 1 + brain.maps.which() : 0).append(',').append(Math.round(brain.maps.off())).append(',').append(brain.dashes);
            for (Comp c : s.comps) comp(c, '|');
            for (Comp c : s.blasters) comp(c, '*');
            log.append(" D").append(keys.down).append(',').append(keys.took);
            if (keys.cancels != lastCancels) {
                lastCancels = keys.cancels;
                log.append(" X ").append(keys.why);
            }
            log.append('\n');
        }
    }

    private void recordBread(long now) {
        if (!bread.hasBox) return;
        synchronized (log) {
            if (log.length() > 6_000_000) return;
            log.append("hleb ").append(now).append(bread.record()).append(" D").append(keys.down).append(',').append(keys.took);
            if (keys.cancels != lastCancels) {
                lastCancels = keys.cancels;
                log.append(" X ").append(keys.why);
            }
            log.append('\n');
        }
    }

    private void comp(Comp c, char q) {
        log.append(q).append(c.type).append(':').append(c.x0).append(',').append(c.x1).append(',').append(c.y0).append(',').append(c.y1)
                .append('@').append(Math.round(c.vx)).append(',').append(Math.round(c.vy));
    }

    private void saveLog() {
        byte[] d;
        synchronized (log) {
            if (log.length() < 2000 || Build.VERSION.SDK_INT < 29) return;
            d = log.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            log.setLength(0);
        }
        String msg;
        try {
            String name = "sansbot-" + System.currentTimeMillis() / 1000 + ".txt";
            ContentValues v = new ContentValues();
            v.put("_display_name", name);
            v.put("mime_type", "text/plain");
            v.put("relative_path", "Download/");
            Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            try (OutputStream o = getContentResolver().openOutputStream(u)) {
                o.write(d);
            }
            lastLog = u;
            msg = "Запись боя в Загрузках:\n" + name;
        } catch (Exception e) {
            msg = "Запись не сохранилась: " + e;
        }
        final String m = msg;
        ui.postDelayed(() -> info.setText(m), 300);
    }

    private void calibrate() {
        stopBot();
        if (calib != null) return;
        FrameLayout v = new FrameLayout(this);
        v.setBackgroundColor(0x66000000);
        TextView t = new TextView(this);
        t.setTextColor(Color.WHITE);
        t.setTextSize(20);
        t.setGravity(Gravity.CENTER);
        t.setText("Тапни в центр кнопки " + NAMES[0]);
        v.addView(t, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        final int[] i = {0};
        final String key = hleb ? "h" : "p";
        final int count = hleb ? 4 : NAMES.length;
        final SharedPreferences.Editor ed = prefs.edit();
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            ed.putFloat(key + i[0] * 2, e.getRawX() / dm.widthPixels);
            ed.putFloat(key + (i[0] * 2 + 1), e.getRawY() / dm.heightPixels);
            if (++i[0] < count) {
                t.setText("Тапни в центр кнопки " + NAMES[i[0]]);
            } else {
                ed.apply();
                loadPos();
                wm.removeView(calib);
                calib = null;
                info.setText("Кнопки запомнил");
            }
            return true;
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        calib = v;
        wm.addView(v, lp);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        // открыл игру с Хлебом - бот сам переключается на неё
        if (panel != null && !hleb && e.getPackageName() != null && BREAD_APP.contentEquals(e.getPackageName())) setMode(true);
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        instance = null;
        running = false;
        try {
            if (panel != null) wm.removeView(panel);
            if (calib != null) wm.removeView(calib);
        } catch (Exception ignored) { }
        if (keyThread != null) keyThread.quitSafely();
        super.onDestroy();
    }
}
