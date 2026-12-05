package fr.younes.crousalarme;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;

/** Fait sonner le téléphone comme un réveil, avec vibrations, jusqu'à l'arrêt. */
public final class AlarmPlayer {

    /** La sonnerie s'arrête toute seule au bout de 15 minutes. */
    private static final long AUTO_STOP_MS = 15 * 60 * 1000L;

    private static MediaPlayer player;
    private static Vibrator vibrator;
    private static Context appContext;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private AlarmPlayer() {}

    public static synchronized boolean isRinging() {
        return player != null || vibrator != null;
    }

    public static synchronized void start(Context ctx) {
        if (isRinging()) return;
        appContext = ctx.getApplicationContext();

        // Volume « alarme » au maximum
        try {
            AudioManager am = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
            am.setStreamVolume(AudioManager.STREAM_ALARM,
                    am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
        } catch (Exception ignored) {}

        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        if (uri == null) uri = Settings.System.DEFAULT_NOTIFICATION_URI;

        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();

        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(attrs);
            mp.setDataSource(appContext, uri);
            mp.setLooping(true);
            mp.prepare();
            mp.start();
            player = mp;
        } catch (Exception e) {
            player = null;
        }

        try {
            Vibrator v = (Vibrator) appContext.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 400}, 0), attrs);
                vibrator = v;
            }
        } catch (Exception ignored) {}

        HANDLER.removeCallbacksAndMessages(null);
        HANDLER.postDelayed(() -> stop(appContext), AUTO_STOP_MS);
    }

    public static synchronized void stop(Context ctx) {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {}
            player.release();
            player = null;
        }
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
        HANDLER.removeCallbacksAndMessages(null);
        if (ctx != null) {
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm != null) nm.cancel(Notifs.ID_ALERT);
        }
    }
}
