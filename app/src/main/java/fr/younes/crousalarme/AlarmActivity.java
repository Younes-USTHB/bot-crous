package fr.younes.crousalarme;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Écran plein écran affiché quand un logement apparaît (même écran verrouillé). */
public class AlarmActivity extends Activity {

    public static final String EXTRA_LINK = "link";

    private String link() {
        String l = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_LINK);
        return l != null ? l : Prefs.lastLink(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        int pad = dp(24);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.parseColor("#E3342F"));

        TextView title = new TextView(this);
        title.setText("🏠\nLogement CROUS disponible !");
        title.setTextSize(30);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("\nOuvre vite le site pour réserver avant les autres.\n");
        hint.setTextSize(18);
        hint.setTextColor(Color.WHITE);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint);

        Button open = new Button(this);
        open.setText("Ouvrir le logement");
        open.setTextSize(20);
        open.setOnClickListener(v -> {
            AlarmPlayer.stop(this);
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link())));
            finish();
        });
        root.addView(open, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(72)));

        Button stop = new Button(this);
        stop.setText("Arrêter la sonnerie");
        stop.setTextSize(18);
        stop.setOnClickListener(v -> {
            AlarmPlayer.stop(this);
            finish();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        lp.topMargin = dp(16);
        root.addView(stop, lp);

        setContentView(root);

        // Option « ouvrir automatiquement » : l'écran d'alerte (lancé par Android, même
        // téléphone verrouillé) ouvre directement le lien du logement.
        if (savedInstanceState == null && Prefs.autoOpen(this)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link())));
            } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
