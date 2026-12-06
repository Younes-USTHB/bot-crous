package fr.younes.crousalarme;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashSet;
import java.util.List;

/** Écran principal : contrôle du bot, recherche, intervalle, sonnerie, autorisations. */
public class MainActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextView stateText, statusText, nextText;
    private Button startBtn, pauseBtn, stopBtn, testRingBtn;
    private Button batteryBtn, fullScreenBtn, overlayBtn;
    private static final int REQ_SOUND = 42;

    private EditText cityInput, radiusInput, urlInput, minInput, secInput;
    private EditText ringMinInput, ringSecInput, vibMinInput, vibSecInput;
    private Switch autoOpenSwitch, vibrateSwitch, volumeSwitch, soundSwitch;
    private Button soundBtn;

    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 1000);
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
        saveSettings(false);
    }

    // =============================================================== Interface

    private void buildUi() {
        int pad = dp(16);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Alarme CROUS");
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        stateText = new TextView(this);
        stateText.setTextSize(20);
        stateText.setTypeface(Typeface.DEFAULT_BOLD);
        stateText.setPadding(0, dp(8), 0, 0);
        root.addView(stateText);
        statusText = new TextView(this);
        root.addView(statusText);
        nextText = new TextView(this);
        nextText.setPadding(0, 0, 0, dp(8));
        root.addView(nextText);

        // ---- Contrôle du bot
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        startBtn = rowButton(row, "▶ Démarrer", v -> startOrResume());
        pauseBtn = rowButton(row, "⏸ Pause", v -> askPause());
        stopBtn = rowButton(row, "⏹ Arrêter", v -> stopWatch());
        root.addView(row);

        addButton(root, "🔎 Recherche instantanée (voir les logements)", v -> instantSearch());

        // ---- Ville
        section(root, "Zone surveillée");
        hint(root, "« Île-de-France » (par défaut), « France », ou le nom d'une ville :");
        cityInput = input(root, "Île-de-France", InputType.TYPE_CLASS_TEXT);
        cityInput.setText(Prefs.city(this));
        radiusInput = input(root, "Rayon autour de la ville en km (ignoré pour une région)", InputType.TYPE_CLASS_NUMBER);
        radiusInput.setText(String.valueOf(Prefs.radiusKm(this)));
        LinearLayout zr = new LinearLayout(this);
        zr.setOrientation(LinearLayout.HORIZONTAL);
        rowButton(zr, "📍 Appliquer", v -> applyCity());
        rowButton(zr, "↩ Île-de-France", v -> {
            cityInput.setText(Prefs.DEFAULT_ZONE);
            applyCity();
        });
        root.addView(zr);

        hint(root, "Ou colle directement l'adresse d'une recherche faite sur le site du CROUS :");
        urlInput = input(root, "URL de recherche", InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setText(Prefs.url(this));

        // ---- Intervalle
        section(root, "Intervalle de vérification");
        LinearLayout iv = new LinearLayout(this);
        iv.setOrientation(LinearLayout.HORIZONTAL);
        int total = Prefs.intervalSec(this);
        minInput = smallInput(iv, "minutes", String.valueOf(total / 60));
        secInput = smallInput(iv, "secondes", String.valueOf(total % 60));
        root.addView(iv);
        hint(root, "Minimum " + Prefs.MIN_INTERVAL_SEC + " secondes, pour ne pas te faire bloquer par le site.");
        addButton(root, "💾 Enregistrer les réglages", v -> saveSettings(true));

        // ---- Quand un logement est trouvé
        section(root, "Quand un logement est trouvé");
        autoOpenSwitch = toggle(root, "Ouvrir automatiquement le lien dans le navigateur",
                Prefs.autoOpen(this), on -> {
                    Prefs.setAutoOpen(this, on);
                    if (on && !Settings.canDrawOverlays(this)) askOverlay();
                });
        // Sonnerie
        section(root, "Sonnerie");
        soundSwitch = toggle(root, "Sonnerie activée", Prefs.soundEnabled(this),
                on -> Prefs.setSoundEnabled(this, on));
        soundBtn = addButton(root, "", v -> pickSound());
        addButton(root, "↩ Revenir à la sonnerie d'alarme du téléphone", v -> {
            Prefs.setSoundUri(this, "");
            Prefs.setSoundName(this, "");
            refresh();
        });
        volumeSwitch = toggle(root, "Mettre le volume d'alarme au maximum",
                Prefs.maxVolume(this), on -> Prefs.setMaxVolume(this, on));
        hint(root, "Durée de la sonnerie :");
        LinearLayout rr = new LinearLayout(this);
        rr.setOrientation(LinearLayout.HORIZONTAL);
        ringMinInput = smallInput(rr, "min", String.valueOf(Prefs.ringSec(this) / 60));
        ringSecInput = smallInput(rr, "s", String.valueOf(Prefs.ringSec(this) % 60));
        root.addView(rr);

        // Vibreur
        section(root, "Vibreur");
        vibrateSwitch = toggle(root, "Vibreur activé", Prefs.vibrate(this), on -> Prefs.setVibrate(this, on));
        hint(root, "Durée du vibreur :");
        LinearLayout vr = new LinearLayout(this);
        vr.setOrientation(LinearLayout.HORIZONTAL);
        vibMinInput = smallInput(vr, "min", String.valueOf(Prefs.vibrateSec(this) / 60));
        vibSecInput = smallInput(vr, "s", String.valueOf(Prefs.vibrateSec(this) % 60));
        root.addView(vr);

        testRingBtn = addButton(root, "", v -> {
            saveSettings(false);
            if (AlarmPlayer.isRinging()) AlarmPlayer.stop(this);
            else AlarmPlayer.start(this);
            refresh();
        });

        // ---- Autorisations
        section(root, "Autorisations (indispensables écran éteint)");
        batteryBtn = addButton(root, "", v -> askBattery());
        overlayBtn = addButton(root, "", v -> askOverlay());
        fullScreenBtn = addButton(root, "", v -> askFullScreen());

        // ---- Divers
        section(root, "Divers");
        addButton(root, "🔐 Se connecter au CROUS (voir plus d'offres)",
                v -> startActivity(new Intent(this, LoginActivity.class)));
        addButton(root, "🧹 Oublier les logements déjà signalés", v -> {
            Prefs.setSeen(this, new HashSet<>());
            toast("Liste vidée : les logements actuels sonneront de nouveau.");
        });

        setContentView(scroll);
    }

    private void refresh() {
        boolean on = Prefs.enabled(this);
        boolean paused = on && Prefs.isPaused(this);

        if (!on) {
            stateText.setText("🔴 Bot arrêté");
            stateText.setTextColor(Color.parseColor("#C62828"));
        } else if (paused) {
            stateText.setText("🟠 Bot en pause");
            stateText.setTextColor(Color.parseColor("#E07B00"));
        } else {
            stateText.setText("🟢 Bot actif");
            stateText.setTextColor(Color.parseColor("#1B873F"));
        }
        statusText.setText("Dernière vérification : " + Prefs.status(this));

        if (on && !paused) {
            long s = Math.max(0, (Prefs.nextCheckAt(this) - System.currentTimeMillis()) / 1000);
            nextText.setText("Prochaine vérification dans " + s + " s");
        } else {
            nextText.setText("");
        }

        startBtn.setText(paused ? "▶ Reprendre" : "▶ Démarrer");
        startBtn.setEnabled(!on || paused);
        pauseBtn.setEnabled(on && !paused);
        stopBtn.setEnabled(on);
        testRingBtn.setText(AlarmPlayer.isRinging() ? "🔕 Arrêter l'alarme" : "🔔 Tester l'alarme (son + vibreur)");
        String sn = Prefs.soundName(this);
        soundBtn.setText("🎵 Choisir un son dans mes fichiers (actuel : "
                + (sn.isEmpty() ? "alarme du téléphone" : sn) + ")");

        PowerManager pm = getSystemService(PowerManager.class);
        batteryBtn.setText(pm.isIgnoringBatteryOptimizations(getPackageName())
                ? "✅ Batterie : autorisé en arrière-plan" : "⚠️ Autoriser en arrière-plan (batterie)");
        overlayBtn.setText(Settings.canDrawOverlays(this)
                ? "✅ Ouverture automatique autorisée"
                : "⚠️ Autoriser « afficher par-dessus » (ouverture auto)");
        boolean fullOk = Build.VERSION.SDK_INT < 34
                || getSystemService(NotificationManager.class).canUseFullScreenIntent();
        fullScreenBtn.setText(fullOk ? "✅ Alerte plein écran autorisée" : "⚠️ Autoriser l'alerte plein écran");
    }

    // =============================================================== Actions du bot

    private Intent service(String action) {
        Intent i = new Intent(this, WatchService.class);
        if (action != null) i.setAction(action);
        return i;
    }

    private void startOrResume() {
        saveSettings(false);
        if (Prefs.enabled(this) && Prefs.isPaused(this)) {
            startForegroundService(service(WatchService.ACTION_RESUME));
        } else {
            Prefs.setPausedUntil(this, 0);
            startForegroundService(service(null));
            Prefs.setEnabled(this, true);
        }
        refresh();
    }

    private void askPause() {
        String[] labels = {"15 minutes", "30 minutes", "1 heure", "3 heures", "Jusqu'à ce que je reprenne"};
        int[] minutes = {15, 30, 60, 180, -1};
        new AlertDialog.Builder(this)
                .setTitle("Mettre en pause")
                .setItems(labels, (d, which) -> {
                    startForegroundService(service(WatchService.ACTION_PAUSE)
                            .putExtra(WatchService.EXTRA_PAUSE_MIN, minutes[which]));
                    toast("Bot en pause.");
                })
                .show();
    }

    private void stopWatch() {
        startForegroundService(service(WatchService.ACTION_STOP));
        Prefs.setEnabled(this, false);
        refresh();
    }

    private void instantSearch() {
        saveSettings(false);
        String url = Prefs.url(this);
        toast("Recherche en cours…");
        new Thread(() -> {
            try {
                Checker.Result r = Checker.fetch(url);
                runOnUiThread(() -> showResults(r, url));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Erreur : " + e.getMessage()));
            }
        }).start();
        if (Prefs.enabled(this) && !Prefs.isPaused(this)) {
            startForegroundService(service(WatchService.ACTION_CHECK_NOW));
        }
    }

    private void showResults(Checker.Result r, String url) {
        List<String> paths = r.paths;
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(Math.max(paths.size(), r.total) + " logement(s) trouvé(s)")
                .setPositiveButton("Ouvrir la recherche", (d, w) -> openLink(url))
                .setNegativeButton("Fermer", null);
        if (paths.isEmpty()) {
            b.setMessage(r.noResultText ? "Le site indique « Aucun logement trouvé »."
                    : "Aucun logement détecté sur la page.");
        } else {
            String[] items = new String[paths.size()];
            for (int i = 0; i < items.length; i++) {
                String p = paths.get(i);
                items[i] = "Logement n°" + p.substring(p.lastIndexOf('/') + 1) + "  →  ouvrir";
            }
            b.setItems(items, (d, which) -> openLink(Checker.absolute(paths.get(which))));
        }
        b.show();
    }

    private void applyCity() {
        String zone = cityInput.getText().toString().trim();
        if (zone.isEmpty()) zone = Prefs.DEFAULT_ZONE;
        String z = zone;
        int km = parseInt(radiusInput, 3);
        toast("Recherche de « " + z + " »…");
        new Thread(() -> {
            try {
                String url = CitySearch.urlForZone(Prefs.url(this), z, km);
                runOnUiThread(() -> {
                    Prefs.setCity(this, z);
                    Prefs.setRadiusKm(this, km);
                    Prefs.setUrl(this, url);
                    cityInput.setText(z);
                    urlInput.setText(url);
                    Prefs.setSeen(this, new HashSet<>());
                    toast("Zone appliquée : " + z + (CitySearch.isPreset(z) ? "" : " (" + km + " km)"));
                    if (Prefs.enabled(this) && !Prefs.isPaused(this)) {
                        startForegroundService(service(WatchService.ACTION_CHECK_NOW));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Erreur : " + e.getMessage()));
            }
        }).start();
    }

    private void saveSettings(boolean showToast) {
        Prefs.setUrl(this, urlInput.getText().toString());
        int total = parseInt(minInput, 0) * 60 + parseInt(secInput, 0);
        if (total < Prefs.MIN_INTERVAL_SEC) {
            total = Prefs.MIN_INTERVAL_SEC;
            if (showToast) toast("Intervalle trop court : réglé sur " + total + " s.");
        }
        Prefs.setIntervalSec(this, total);
        minInput.setText(String.valueOf(total / 60));
        secInput.setText(String.valueOf(total % 60));
        Prefs.setRingSec(this, parseInt(ringMinInput, 0) * 60 + parseInt(ringSecInput, 0));
        Prefs.setVibrateSec(this, parseInt(vibMinInput, 0) * 60 + parseInt(vibSecInput, 0));
        // Le nouvel intervalle s'applique dès maintenant
        long next = System.currentTimeMillis() + total * 1000L;
        if (Prefs.nextCheckAt(this) > next) Prefs.setNextCheckAt(this, next);
        if (showToast) toast("Réglages enregistrés (toutes les " + total / 60 + " min " + total % 60 + " s).");
    }

    // =============================================================== Choix du son

    private void pickSound() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*");
        try {
            startActivityForResult(i, REQ_SOUND);
        } catch (Exception e) {
            toast("Aucun gestionnaire de fichiers trouvé.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SOUND || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            // Garder l'accès au fichier même après redémarrage du téléphone
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {}
        String name = uri.getLastPathSegment();
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Exception ignored) {}
        Prefs.setSoundUri(this, uri.toString());
        Prefs.setSoundName(this, name);
        toast("Son choisi : " + name);
        refresh();
    }

    // =============================================================== Autorisations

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

    private void askOverlay() {
        if (Settings.canDrawOverlays(this)) return;
        new AlertDialog.Builder(this)
                .setTitle("Autoriser l'ouverture automatique")
                .setMessage("Android bloque cette autorisation pour les applis installées hors Play Store "
                        + "(« L'accès a été refusé à cette appli »). Pour la débloquer :\n\n"
                        + "1. Appuie sur « Infos de l'appli » ci-dessous.\n"
                        + "2. Appuie sur les 3 points ⋮ en haut à droite.\n"
                        + "3. Choisis « Autoriser les paramètres restreints » et confirme.\n"
                        + "4. Reviens ici et appuie sur « Autoriser la superposition », "
                        + "puis active « Alarme CROUS ».\n\n"
                        + "Si tu ne vois pas les 3 points, ouvre d'abord une fois l'écran de superposition "
                        + "(il sera refusé), puis recommence l'étape 1.")
                .setPositiveButton("Infos de l'appli", (d, w) ->
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName()))))
                .setNeutralButton("Autoriser la superposition", (d, w) ->
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName()))))
                .setNegativeButton("Plus tard", null)
                .show();
    }

    private void askFullScreen() {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                        .setData(Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                toast("Ouvre les réglages de l'appli pour l'autoriser.");
            }
        }
    }

    // =============================================================== Petits outils

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("Impossible d'ouvrir le lien.");
        }
    }

    private int parseInt(EditText e, int def) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private void section(LinearLayout parent, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(20), 0, dp(4));
        parent.addView(t);
    }

    private void hint(LinearLayout parent, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setPadding(0, dp(6), 0, 0);
        parent.addView(t);
    }

    private EditText input(LinearLayout parent, String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        parent.addView(e);
        return e;
    }

    private EditText smallInput(LinearLayout row, String suffix, String value) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(value);
        e.setEms(3);
        row.addView(e);
        TextView t = new TextView(this);
        t.setText(" " + suffix + "   ");
        row.addView(t);
        return e;
    }

    private interface OnToggle {
        void changed(boolean on);
    }

    private Switch toggle(LinearLayout parent, String text, boolean checked, OnToggle l) {
        Switch s = new Switch(this);
        s.setText(text);
        s.setChecked(checked);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((b, on) -> l.changed(on));
        parent.addView(s, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return s;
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

    private Button rowButton(LinearLayout row, String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        row.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
