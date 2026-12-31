package com.leon.sansbot;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_CAPTURE = 42;
    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pad = dp(16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Санс Бот");
        title.setTextSize(26);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(16);
        status.setPadding(0, dp(12), 0, dp(12));
        root.addView(status);

        Button acc = new Button(this);
        acc.setText("1. Включить бота в «Специальных возможностях»");
        acc.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(acc);

        Button cap = new Button(this);
        cap.setText("2. Разрешить боту видеть экран");
        cap.setOnClickListener(v -> requestCapture());
        root.addView(cap);

        TextView help = new TextView(this);
        help.setTextSize(15);
        help.setPadding(0, dp(16), 0, 0);
        help.setText(
                "Как пользоваться:\n\n" +
                "1) Нажми первую кнопку, найди «Санс Бот» и включи.\n\n" +
                "2) Нажми вторую кнопку и разреши запись ВСЕГО экрана.\n\n" +
                "3) Открой игру. Слева появится панелька бота.\n\n" +
                "4) Перед боем нажми ▶. Меню (битва, действие, вещи, пощада) выбираешь ты, а от атак уворачивается бот.\n\n" +
                "5) Пока идёт атака, НЕ трогай экран нигде, даже чёрные края: любое касание сбивает боту нажатия. Лучше положи телефон на стол.\n\n" +
                "Бой: Санс / Хлеб - против кого дерёмся. Игру с Хлебом бот узнаёт сам, но проверь перед ▶.\n\n" +
                "⚙ - нужна, только если ты двигал кнопки в игре: тапни по очереди ← → ↑ ↓ и Z.\n\n" +
                "Рывок - на атаках с платформами бот летает рывком (Z + стрелки) по карте, оставь «да». На панельке там будет «по карте!» и «РЫВОК!».\n\n" +
                "📤 - остановить бота и отправить запись боя (координаты костей и нажатия).\n\nПлавающее окошко с видео на время боя закрой: оно закрывает боту часть экрана.\n\n" +
                "Бот помнит атаки. Первые он уже знает и прыгает в них по ритму (на панельке «ритм!» или «помню!»). Новую атаку запоминает, когда видит её в первый раз, и в следующем бою узнаёт. Чем дольше он в ней прожил, тем больше запомнил, так что подлечивай его.");
        root.addView(help);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        boolean acc = BotService.instance != null;
        boolean cap = CaptureService.instance != null;
        status.setText((acc ? "✅" : "❌") + " Специальные возможности\n"
                + (cap ? "✅" : "❌") + " Бот видит экран\n"
                + (acc && cap ? "\nВсё готово! Открывай игру." : ""));
        status.setTextColor(acc && cap ? Color.rgb(40, 160, 60) : Color.GRAY);
    }

    private void requestCapture() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        MediaProjectionManager mpm = getSystemService(MediaProjectionManager.class);
        Intent ask = Build.VERSION.SDK_INT >= 34
                ? mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : mpm.createScreenCaptureIntent();
        startActivityForResult(ask, REQ_CAPTURE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_CAPTURE) return;
        if (res != RESULT_OK || data == null) {
            Toast.makeText(this, "Без разрешения бот не увидит игру", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent s = new Intent(this, CaptureService.class);
        s.putExtra("code", res);
        s.putExtra("data", data);
        startForegroundService(s);
        Toast.makeText(this, "Готово! Теперь открой игру", Toast.LENGTH_SHORT).show();
        status.postDelayed(this::updateStatus, 700);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
