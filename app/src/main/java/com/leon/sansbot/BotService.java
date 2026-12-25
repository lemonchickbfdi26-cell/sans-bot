package com.leon.sansbot;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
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

/** Панелька поверх игры и главный цикл бота. */
public class BotService extends AccessibilityService {

    static volatile BotService instance;

    /** Где кнопки игры на экране 1600x720 (с твоего скриншота), в долях экрана: ←, →, ↑, ↓, Z. */
    private static final float[] DEF = {
            275f / 1600, 572f / 720, 430f / 1600, 572f / 720,
            1376f / 1600, 404f / 720, 1376f / 1600, 572f / 720,
            1268f / 1600, 229f / 720};
    private static final String[] NAMES = {"←", "→", "↑", "↓", "Z"};

    private WindowManager wm;
    private Handler ui;
    private HandlerThread keyThread;
    private KeyDriver keys;
    private LinearLayout panel;
    private Button play, dash;
    private TextView info;
    private View calib;
    private SharedPreferences prefs;

    private final Brain brain = new Brain();
    private volatile boolean running;
    private Thread loop;

    @Override
    protected void onServiceConnected() {
        instance = this;
        ui = new Handler(getMainLooper());
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        prefs = getSharedPreferences("sansbot", MODE_PRIVATE);
        brain.latency = prefs.getFloat("lat", brain.latency);
        brain.ph.walk = prefs.getFloat("walk", brain.ph.walk);
        brain.dashEnabled = prefs.getBoolean("dash", true);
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
        for (int i = 0; i < 10; i++) p[i] = prefs.getFloat("p" + i, DEF[i]) * (i % 2 == 0 ? w : h);
        keys.pos = p;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private Button btn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setTextSize(13);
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

    private void showDash() {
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
        prefs.edit().putFloat("lat", brain.latency).putFloat("walk", brain.ph.walk).apply();
    }

    private void run() {
        long seq = -1, lastFrame = SystemClock.uptimeMillis(), lastUi = 0;
        int frames = 0;
        brain.reset();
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
                int k = brain.step(f, now);
                if (!running) break;
                keys.set(k);
                frames++;
                if (now - lastUi > 500) {
                    final String t = brain.status + "\n" + Math.round(frames * 1000f / Math.max(1, now - lastUi)) + " к/с, "
                            + Math.round(brain.latency * 1000) + " мс\nсбоев: " + keys.cancels;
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
        }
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
        final SharedPreferences.Editor ed = prefs.edit();
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            ed.putFloat("p" + i[0] * 2, e.getRawX() / dm.widthPixels);
            ed.putFloat("p" + (i[0] * 2 + 1), e.getRawY() / dm.heightPixels);
            if (++i[0] < NAMES.length) {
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
    public void onAccessibilityEvent(AccessibilityEvent e) { }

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
