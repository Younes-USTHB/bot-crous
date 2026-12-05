package fr.younes.crousalarme;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashSet;

/** Écran principal : réglages, démarrage/arrêt, tests. */
public class MainActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView stateText;
    private TextView statusText;
    private EditText urlInput;
    private EditText intervalInput;
    private Button startStopBtn;
    private Button testRingBtn;
    private Button batteryBtn;
    private Button fullScreenBtn;

    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Notifs.createChannels(this);
        buildUi();

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresher);
        saveSettings();
    }

    // ---------------------------------------------------------------- UI

    private void buildUi() {
        int pad = dp(16);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Alarme CROUS Nanterre");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        stateText = new TextView(this);
        stateText.setTextSize(18);
        stateText.setPadding(0, dp(12), 0, 0);
        root.addView(stateText);

        statusText = new TextView(this);
        statusText.setPadding(0, dp(4), 0, dp(12));
        root.addView(statusText);

        startStopBtn = addButton(root, "", v -> toggleWatch());

        root.addView(label("URL de la recherche CROUS (fais ta recherche sur le site, puis copie l'adresse de la page de résultats) :"));
        urlInput = new EditText(this);
        urlInput.setText(Prefs.url(this));
        urlInput.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(urlInput);

        root.addView(label("Vérifier toutes les … minutes :"));
        intervalInput = new EditText(this);
        intervalInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        intervalInput.setText(String.valueOf(Prefs.intervalMin(this)));
        root.addView(intervalInput);

        addButton(root, "Vérifier maintenant (sans sonner)", v -> checkNow());
        testRingBtn = addButton(root, "", v -> {
            if (AlarmPlayer.isRinging()) AlarmPlayer.stop(this);
            else AlarmPlayer.start(this);
            refresh();
        });

        root.addView(label("Réglages importants pour que l'alarme marche écran éteint :"));
        batteryBtn = addButton(root, "Autoriser en arrière-plan (batterie)", v -> askBattery());
        fullScreenBtn = addButton(root, "Autoriser l'alerte plein écran", v -> askFullScreen());

        root.addView(label("Facultatif :"));
        addButton(root, "Se connecter au CROUS (voir plus d'offres)",
                v -> startActivity(new Intent(this, LoginActivity.class)));
        addButton(root, "Oublier les logements déjà signalés", v -> {
            Prefs.setSeen(this, new HashSet<>());
            Toast.makeText(this, "Liste vidée : les logements actuels resonneront.", Toast.LENGTH_LONG).show();
        });

        setContentView(scroll);
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setPadding(0, dp(16), 0, dp(4));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button addButton(LinearLayout parent, String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        parent.addView(b, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private void refresh() {
        boolean on = Prefs.enabled(this);
        stateText.setText(on ? "🟢 Surveillance ACTIVE" : "🔴 Surveillance arrêtée");
        stateText.setTextColor(on ? Color.parseColor("#1B873F") : Color.parseColor("#C62828"));
        statusText.setText("Dernière vérification : " + Prefs.status(this));
        startStopBtn.setText(on ? "Arrêter la surveillance" : "Démarrer la surveillance");
        testRingBtn.setText(AlarmPlayer.isRinging() ? "Arrêter la sonnerie" : "Tester la sonnerie");

        PowerManager pm = getSystemService(PowerManager.class);
        boolean batteryOk = pm.isIgnoringBatteryOptimizations(getPackageName());
        batteryBtn.setText(batteryOk ? "✅ Arrière-plan autorisé" : "⚠️ Autoriser en arrière-plan (batterie)");

        boolean fullOk = true;
        if (Build.VERSION.SDK_INT >= 34) {
            fullOk = getSystemService(NotificationManager.class).canUseFullScreenIntent();
        }
        fullScreenBtn.setText(fullOk ? "✅ Alerte plein écran autorisée" : "⚠️ Autoriser l'alerte plein écran");
    }

    // ---------------------------------------------------------------- Actions

    private void saveSettings() {
        Prefs.setUrl(this, urlInput.getText().toString());
        try {
            Prefs.setIntervalMin(this, Integer.parseInt(intervalInput.getText().toString().trim()));
        } catch (NumberFormatException ignored) {}
    }

    private void toggleWatch() {
        saveSettings();
        if (Prefs.enabled(this)) {
            startService(new Intent(this, WatchService.class).setAction(WatchService.ACTION_STOP));
            Prefs.setEnabled(this, false);
        } else {
            startForegroundService(new Intent(this, WatchService.class));
            Prefs.setEnabled(this, true);
        }
        refresh();
    }

    private void checkNow() {
        saveSettings();
        String url = Prefs.url(this);
        Toast.makeText(this, "Vérification…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String msg;
            try {
                Checker.Result r = Checker.fetch(url);
                msg = r.ids.size() + " logement(s) affiché(s) en ce moment.";
                if (r.ids.isEmpty() && r.noResultText) msg += "\nLe site indique « Aucun logement trouvé ».";
            } catch (Exception e) {
                msg = "Erreur : " + e.getMessage();
            }
            String finalMsg = msg;
            runOnUiThread(() -> Toast.makeText(this, finalMsg, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void askBattery() {
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm.isIgnoringBatteryOptimizations(getPackageName())) return;
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    private void askFullScreen() {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                        .setData(Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                Toast.makeText(this, "Ouvre les réglages de l'appli pour l'autoriser.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
