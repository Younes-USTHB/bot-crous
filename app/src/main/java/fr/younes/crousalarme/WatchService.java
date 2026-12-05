package fr.younes.crousalarme;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Service au premier plan : vérifie la recherche CROUS à intervalle régulier
 * et déclenche la sonnerie dès qu'un nouveau logement apparaît.
 * Actions possibles : démarrer, pause, reprendre, vérifier maintenant, arrêter.
 */
public class WatchService extends Service {

    public static final String ACTION_STOP = "fr.younes.crousalarme.STOP";
    public static final String ACTION_PAUSE = "fr.younes.crousalarme.PAUSE";
    public static final String ACTION_RESUME = "fr.younes.crousalarme.RESUME";
    public static final String ACTION_CHECK_NOW = "fr.younes.crousalarme.CHECK_NOW";
    /** Durée de pause en minutes ; -1 = jusqu'à reprise manuelle. */
    public static final String EXTRA_PAUSE_MIN = "pause_min";

    private volatile boolean running;
    private volatile boolean checkRequested;
    private Thread worker;
    private PowerManager.WakeLock wakeLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notifs.createChannels(this);
        Notification n = Notifs.watch(this, Prefs.status(this));
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifs.ID_WATCH, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(Notifs.ID_WATCH, n);
        }

        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            Prefs.setEnabled(this, false);
            Prefs.setPausedUntil(this, 0);
            Prefs.setStatus(this, "Surveillance arrêtée.");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        } else if (ACTION_PAUSE.equals(action)) {
            int min = intent.getIntExtra(EXTRA_PAUSE_MIN, -1);
            Prefs.setPausedUntil(this, min < 0 ? Long.MAX_VALUE
                    : System.currentTimeMillis() + min * 60_000L);
            Prefs.setStatus(this, pauseText());
        } else if (ACTION_RESUME.equals(action)) {
            Prefs.setPausedUntil(this, 0);
            checkRequested = true;
        } else if (ACTION_CHECK_NOW.equals(action)) {
            checkRequested = true;
        }

        Prefs.setEnabled(this, true);
        if (worker == null || !worker.isAlive()) {
            running = true;
            checkRequested = true;
            PowerManager pm = getSystemService(PowerManager.class);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AlarmeCrous:veille");
            wakeLock.acquire();
            worker = new Thread(this::loop, "crous-watch");
            worker.start();
        }
        updateNotif(Prefs.status(this));
        return START_STICKY;
    }

    /** Boucle par pas d'une seconde : pause, reprise et changement d'intervalle s'appliquent vite. */
    private void loop() {
        boolean wasPaused = false;
        while (running) {
            boolean paused = Prefs.isPaused(this);
            if (paused) {
                if (!wasPaused) updateNotif(pauseText());
                wasPaused = true;
            } else {
                if (wasPaused) {           // fin de pause automatique
                    wasPaused = false;
                    checkRequested = true;
                }
                long now = System.currentTimeMillis();
                if (checkRequested || now >= Prefs.nextCheckAt(this)) {
                    checkRequested = false;
                    checkOnce();
                    Prefs.setNextCheckAt(this, System.currentTimeMillis()
                            + Prefs.intervalSec(this) * 1000L);
                }
            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private String pauseText() {
        long until = Prefs.pausedUntil(this);
        if (until == Long.MAX_VALUE) return "En pause jusqu'à reprise.";
        return "En pause jusqu'à " + new SimpleDateFormat("HH:mm", Locale.FRANCE).format(new Date(until)) + ".";
    }

    private void checkOnce() {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(new Date());
        String status;
        try {
            Checker.Result r = Checker.fetch(Prefs.url(this));

            Set<String> seen = Prefs.seen(this);
            List<String> fresh = new ArrayList<>();
            for (String p : r.paths) if (!seen.contains(p)) fresh.add(p);

            status = time + " : " + r.paths.size() + " logement(s) affiché(s)";
            if (!fresh.isEmpty()) {
                seen.addAll(fresh);
                Prefs.setSeen(this, seen);
                String link = Checker.absolute(fresh.get(0));
                Prefs.setLastLink(this, link);
                status += ", dont " + fresh.size() + " NOUVEAU(X) !";
                alarm(fresh.size(), link);
            }
        } catch (Exception e) {
            status = time + " : erreur (" + e.getMessage() + "). Nouvel essai au prochain tour.";
        }
        Prefs.setStatus(this, status);
        updateNotif(status);
    }

    private void alarm(int count, String link) {
        AlarmPlayer.start(this);
        Notifs.alert(this, count + " nouveau(x) logement(s). Touche pour ouvrir.", link);

        // Option « ouvrir automatiquement » : on ouvre le lien du logement dans le navigateur,
        // même si l'appli n'est pas affichée. Android exige pour ça l'autorisation
        // « Afficher par-dessus les autres applis » (bouton dans l'écran principal).
        // Option décochée : seulement la sonnerie + la notification.
        if (Prefs.autoOpen(this) && Settings.canDrawOverlays(this)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
        }
    }

    private void updateNotif(String text) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(Notifs.ID_WATCH, Notifs.watch(this, text));
    }

    @Override
    public void onDestroy() {
        running = false;
        if (worker != null) worker.interrupt();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }
}
