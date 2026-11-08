package io.github.michael1297.twinbybot.client;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Connection settings, service state, server status and the resume button. Layout built in code. */
public class MainActivity extends Activity {

    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private BotSettings settings;
    private EditText serverUrl;
    private EditText token;
    private TextView services;
    private TextView serverStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new BotSettings(this);
        Notifications.ensureChannels(this);
        setContentView(buildLayout());
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        services.setText("Чтение экрана: " + (isEnabled(ObserverService.class) ? "включено ✅" : "выключено ❌")
                + "\nСервис автосвайпа: " + (isEnabled(AutoSwipeService.class) ? "включён ⚠️" : "выключен")
                + "\nПереключатель автосвайпа: " + (settings.autoSwipe() ? "вкл" : "выкл")
                + "\nПоследний жест: " + AutoSwipeService.lastResult()
                + "\nСкриншоты анкет: " + (isEnabled(ScreenshotService.class)
                        ? "включены, последний — " + ScreenshotService.lastResult()
                        : "выключены (сервис «TwinbyBot: скриншоты анкет»)")
                + "\nЭкран: " + ScreenKeeper.state());
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private View buildLayout() {
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(padding, padding, padding, padding);

        column.addView(label("Адрес сервера (http:// или https://, с путём приложения в Tomcat)"));
        serverUrl = new EditText(this);
        serverUrl.setText(settings.serverUrl());
        serverUrl.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        serverUrl.setHint("https://bot.example.com/twinby-bot");
        column.addView(serverUrl);

        column.addView(label("Токен устройства (TWINBY_DEVICE_TOKEN на сервере)"));
        token = new EditText(this);
        token.setText(settings.deviceToken());
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        column.addView(token);

        column.addView(button("Сохранить", () -> {
            String url = serverUrl.getText().toString().trim();
            if (!BotSettings.isValidUrl(url)) {
                serverStatus.setText("Адрес должен начинаться с http:// или https://");
                return;
            }
            settings.setServerUrl(url);
            settings.setDeviceToken(token.getText().toString());
            refreshStatus();
            if (settings.isCleartext()) {
                Toast.makeText(this, "http: токен и текст экрана идут без шифрования", Toast.LENGTH_LONG).show();
            }
        }));

        services = new TextView(this);
        services.setPadding(0, padding, 0, 0);
        column.addView(services);
        column.addView(button("Открыть «Специальные возможности»",
                () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));

        Switch autoSwipe = new Switch(this);
        autoSwipe.setText("Разрешить автосвайп");
        autoSwipe.setChecked(settings.autoSwipe());
        autoSwipe.setOnCheckedChangeListener(this::onAutoSwipeChanged);
        column.addView(autoSwipe);
        column.addView(label("Twinby распознаёт программные жесты и сервис с правом жестов. "
                + "Нужно ещё включить «TwinbyBot: автосвайп» в специальных возможностях. "
                + "Выключенный переключатель — подсказки вместо свайпов."));

        column.addView(label("Лайков автосвайпом в день (дальше — подсказки)"));
        EditText maxLikes = numberField(settings.maxLikesPerDay());
        column.addView(maxLikes);
        column.addView(label("Пауза перед свайпом, секунд: от и до (каждый раз случайная в этих пределах)"));
        EditText minDelay = numberField(settings.minDelaySeconds());
        EditText maxDelay = numberField(settings.maxDelaySeconds());
        LinearLayout delays = new LinearLayout(this);
        delays.addView(minDelay, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        delays.addView(maxDelay, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        column.addView(delays);
        column.addView(button("Сохранить лимиты", () -> saveLimits(maxLikes, minDelay, maxDelay)));

        Switch closeAds = new Switch(this);
        closeAds.setText("Закрывать рекламу");
        closeAds.setChecked(settings.closeAds());
        closeAds.setOnCheckedChangeListener((view, checked) -> settings.setCloseAds(checked));
        column.addView(closeAds);
        column.addView(label("Работает только вместе с автосвайпом: нажимает крестик рекламы (в углу карточки "
                + "или экрана; если правила его не нашли, крестик ищет ИИ). Не нашёл — пришлёт уведомление."));

        Switch keepScreenOn = new Switch(this);
        keepScreenOn.setText("Не гасить экран, пока открыт Twinby");
        keepScreenOn.setChecked(settings.keepScreenOn());
        keepScreenOn.setOnCheckedChangeListener((view, checked) -> settings.setKeepScreenOn(checked));
        column.addView(keepScreenOn);
        column.addView(label("Экран не гаснет, пока Twinby на экране и в нём что-то меняется, и ещё 10 минут "
                + "после этого. Держит его невидимое окно 1×1 пиксель от сервиса чтения экрана."));

        serverStatus = new TextView(this);
        serverStatus.setPadding(0, padding, 0, 0);
        column.addView(serverStatus);
        column.addView(button("Обновить статус", this::refreshStatus));
        column.addView(button("Снять паузу", () -> call(() -> new BotApi(settings).resume())));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        scroll.setOnApplyWindowInsetsListener(MainActivity::padForSystemBars);
        return scroll;
    }

    /**
     * With targetSdk 35 Android 15 draws the app edge-to-edge, under the status and navigation bars;
     * pad the content so the first label is not hidden behind the status bar.
     */
    @SuppressWarnings("deprecation") // getSystemWindowInset* is the only option below API 30
    private static WindowInsets padForSystemBars(View view, WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
        } else {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
        }
        return insets;
    }

    private EditText numberField(int value) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setText(String.valueOf(value));
        return field;
    }

    /** Saved within the bounds {@link BotSettings#setLimits} keeps; the fields show what was actually saved. */
    private void saveLimits(EditText maxLikes, EditText minDelay, EditText maxDelay) {
        int likes;
        int min;
        int max;
        try {
            likes = Integer.parseInt(maxLikes.getText().toString().trim());
            min = Integer.parseInt(minDelay.getText().toString().trim());
            max = Integer.parseInt(maxDelay.getText().toString().trim());
        } catch (NumberFormatException e) {
            Toast.makeText(this, "Введите целые числа", Toast.LENGTH_SHORT).show();
            return;
        }
        settings.setLimits(likes, min, max);
        maxLikes.setText(String.valueOf(settings.maxLikesPerDay()));
        minDelay.setText(String.valueOf(settings.minDelaySeconds()));
        maxDelay.setText(String.valueOf(settings.maxDelaySeconds()));
        Toast.makeText(this, "Лимиты сохранены: " + settings.maxLikesPerDay() + " в день, пауза "
                + settings.minDelaySeconds() + "–" + settings.maxDelaySeconds() + " с. Сервер получит их "
                + "со следующим экраном", Toast.LENGTH_LONG).show();
    }

    private void onAutoSwipeChanged(CompoundButton view, boolean checked) {
        if (!checked || settings.autoSwipe()) {
            settings.setAutoSwipe(checked);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Включить автосвайп?")
                .setMessage("В Twinby есть антибот-модуль, который замечает программные касания. "
                        + "С автосвайпом аккаунт могут ограничить или заблокировать.")
                .setPositiveButton("Включить", (d, w) -> settings.setAutoSwipe(true))
                .setNegativeButton("Отмена", (d, w) -> view.setChecked(false))
                .setOnCancelListener(d -> view.setChecked(false))
                .show();
    }

    private void refreshStatus() {
        call(() -> new BotApi(settings).status());
    }

    private void call(Callable<String> request) {
        serverStatus.setText("…");
        io.execute(() -> {
            String text;
            try {
                text = request.call();
            } catch (Exception e) {
                text = "Ошибка: " + e.getMessage();
            }
            String result = text;
            runOnUiThread(() -> serverStatus.setText(result));
        });
    }

    private boolean isEnabled(Class<?> service) {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) {
            return false;
        }
        String name = new ComponentName(this, service).flattenToString();
        for (String entry : enabled.split(":")) {
            if (entry.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        return view;
    }

    private Button button(String text, Runnable onClick) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(v -> onClick.run());
        return button;
    }
}
