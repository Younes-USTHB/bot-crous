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

    public static Notification watch(Context c, String text) {
        PendingIntent open = PendingIntent.getActivity(c, 0,
                new Intent(c, MainActivity.class), FLAGS);
        PendingIntent stop = PendingIntent.getService(c, 1,
                new Intent(c, WatchService.class).setAction(WatchService.ACTION_STOP), FLAGS);

        return new Notification.Builder(c, CH_WATCH)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Surveillance CROUS active")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder((Icon) null, "Arrêter la surveillance", stop).build())
                .build();
    }

    public static void alert(Context c, String text) {
        Intent full = new Intent(c, AlarmActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent fullPi = PendingIntent.getActivity(c, 2, full, FLAGS);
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
                .addAction(new Notification.Action.Builder((Icon) null, "Arrêter la sonnerie", stopPi).build())
                .setAutoCancel(true)
                .build();

        c.getSystemService(NotificationManager.class).notify(ID_ALERT, n);
    }
}
