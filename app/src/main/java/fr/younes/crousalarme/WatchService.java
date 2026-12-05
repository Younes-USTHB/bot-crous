package fr.younes.crousalarme;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Service au premier plan : vérifie la recherche CROUS à intervalle régulier
 * et déclenche la sonnerie dès qu'un nouveau logement apparaît.
 */
public class WatchService extends Service {

    public static final String ACTION_STOP = "fr.younes.crousalarme.STOP";

    private volatile boolean running;
    private Thread worker;
    private PowerManager.WakeLock wakeLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notifs.createChannels(this);
        Notification n = Notifs.watch(this, "Démarrage…");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifs.ID_WATCH, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(Notifs.ID_WATCH, n);
        }

        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            Prefs.setEnabled(this, false);
            Prefs.setStatus(this, "Surveillance arrêtée.");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        Prefs.setEnabled(this, true);
        if (worker == null || !worker.isAlive()) {
            running = true;
            PowerManager pm = getSystemService(PowerManager.class);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AlarmeCrous:veille");
            wakeLock.acquire();
            worker = new Thread(this::loop, "crous-watch");
            worker.start();
        }
        return START_STICKY;
    }

    private void loop() {
        while (running) {
            checkOnce();
            long waitMs = Prefs.intervalMin(this) * 60_000L;
            try {
                Thread.sleep(waitMs);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private void checkOnce() {
        String time = new SimpleDateFormat("HH:mm", Locale.FRANCE).format(new Date());
        String status;
        try {
            Checker.Result r = Checker.fetch(Prefs.url(this));

            Set<String> seen = Prefs.seen(this);
            List<String> fresh = new ArrayList<>();
            for (String id : r.ids) if (!seen.contains(id)) fresh.add(id);

            status = time + " : " + r.ids.size() + " logement(s) affiché(s)";
            if (!fresh.isEmpty()) {
                seen.addAll(fresh);
                Prefs.setSeen(this, seen);
                AlarmPlayer.start(this);
                Notifs.alert(this, fresh.size() + " nouveau(x) logement(s). Touche pour ouvrir.");
                status += ", dont " + fresh.size() + " NOUVEAU(X) !";
            }
        } catch (Exception e) {
            status = time + " : erreur (" + e.getMessage() + "). Nouvel essai au prochain tour.";
        }
        Prefs.setStatus(this, status);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(Notifs.ID_WATCH, Notifs.watch(this, status));
    }

    @Override
    public void onDestroy() {
        running = false;
        if (worker != null) worker.interrupt();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }
}
