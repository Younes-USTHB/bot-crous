package fr.younes.crousalarme;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;

/** Notifications : une permanente (surveillance) et une d'alerte (logement trouvé). */
public final class Notifs {

    public static final String CH_WATCH = "veille";
    public static final String CH_ALERT = "alerte";
    public static final int ID_WATCH = 1;
    public static final int ID_ALERT = 2;

    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;

    private Notifs() {}

    public static void createChannels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);

        NotificationChannel watch = new NotificationChannel(
                CH_WATCH, "Surveillance en cours", NotificationManager.IMPORTANCE_LOW);

        NotificationChannel alert = new NotificationChannel(
                CH_ALERT, "Alerte logement", NotificationManager.IMPORTANCE_HIGH);
        alert.setSound(null, null);        // le son est joué par AlarmPlayer
        alert.enableVibration(false);
        alert.setBypassDnd(true);
        alert.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

        nm.createNotificationChannel(watch);
        nm.createNotificationChannel(alert);
    }

    private static PendingIntent serviceAction(Context c, int code, String action, int pauseMin) {
        Intent i = new Intent(c, WatchService.class).setAction(action);
        if (pauseMin != 0) i.putExtra(WatchService.EXTRA_PAUSE_MIN, pauseMin);
        return PendingIntent.getService(c, code, i, FLAGS);
    }

    private static Notification.Action action(String title, PendingIntent pi) {
        return new Notification.Action.Builder((Icon) null, title, pi).build();
    }

    public static Notification watch(Context c, String text) {
        PendingIntent open = PendingIntent.getActivity(c, 0,
                new Intent(c, MainActivity.class), FLAGS);
        boolean paused = Prefs.isPaused(c);

        Notification.Builder b = new Notification.Builder(c, CH_WATCH)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(paused ? "Surveillance CROUS en pause" : "Surveillance CROUS active")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open);

        if (paused) {
            b.addAction(action("Reprendre", serviceAction(c, 10, WatchService.ACTION_RESUME, 0)));
        } else {
            b.addAction(action("Vérifier", serviceAction(c, 11, WatchService.ACTION_CHECK_NOW, 0)));
            b.addAction(action("Pause 1 h", serviceAction(c, 12, WatchService.ACTION_PAUSE, 60)));
        }
        b.addAction(action("Arrêter", serviceAction(c, 13, WatchService.ACTION_STOP, 0)));
        return b.build();
    }

    public static Intent alarmIntent(Context c, String link) {
        return new Intent(c, AlarmActivity.class)
                .putExtra(AlarmActivity.EXTRA_LINK, link)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    public static void alert(Context c, String text, String link) {
        PendingIntent fullPi = PendingIntent.getActivity(c, 2, alarmIntent(c, link), FLAGS);
        PendingIntent stopPi = PendingIntent.getBroadcast(c, 3,
                new Intent(c, StopReceiver.class), FLAGS);

        Notification n = new Notification.Builder(c, CH_ALERT)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("🏠 Logement CROUS disponible !")
                .setContentText(text)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setFullScreenIntent(fullPi, true)
                .setContentIntent(fullPi)
                .setDeleteIntent(stopPi)
                .addAction(action("Arrêter la sonnerie", stopPi))
                .setAutoCancel(true)
                .build();

        c.getSystemService(NotificationManager.class).notify(ID_ALERT, n);
    }
}
