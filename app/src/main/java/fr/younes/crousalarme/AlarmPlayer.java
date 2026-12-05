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

/**
 * Fait sonner le téléphone comme un réveil.
 * Son (alarme du téléphone ou fichier choisi) et vibreur ont chacun leur durée.
 */
public final class AlarmPlayer {

    private static MediaPlayer player;
    private static Vibrator vibrator;
    private static Context appContext;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static final Object SOUND_TOKEN = new Object();
    private static final Object VIBRATE_TOKEN = new Object();

    private AlarmPlayer() {}

    public static synchronized boolean isRinging() {
        return player != null || vibrator != null;
    }

    public static synchronized void start(Context ctx) {
        if (isRinging()) return;
        appContext = ctx.getApplicationContext();

        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();

        if (Prefs.soundEnabled(appContext)) {
            if (Prefs.maxVolume(appContext)) {
                try {
                    AudioManager am = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
                    am.setStreamVolume(AudioManager.STREAM_ALARM,
                            am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
                } catch (Exception ignored) {}
            }
            player = createPlayer(attrs, customUri());
            if (player == null) player = createPlayer(attrs, defaultUri());   // fichier illisible → son par défaut
            if (player != null) {
                HANDLER.postAtTime(AlarmPlayer::stopSound, SOUND_TOKEN,
                        android.os.SystemClock.uptimeMillis() + Prefs.ringSec(appContext) * 1000L);
            }
        }

        if (Prefs.vibrate(appContext)) {
            try {
                Vibrator v = (Vibrator) appContext.getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null && v.hasVibrator()) {
                    v.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 400}, 0), attrs);
                    vibrator = v;
                    HANDLER.postAtTime(AlarmPlayer::stopVibration, VIBRATE_TOKEN,
                            android.os.SystemClock.uptimeMillis() + Prefs.vibrateSec(appContext) * 1000L);
                }
            } catch (Exception ignored) {}
        }
    }

    private static Uri customUri() {
        String s = Prefs.soundUri(appContext);
        return s.isEmpty() ? null : Uri.parse(s);
    }

    private static Uri defaultUri() {
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        if (uri == null) uri = Settings.System.DEFAULT_NOTIFICATION_URI;
        return uri;
    }

    private static MediaPlayer createPlayer(AudioAttributes attrs, Uri uri) {
        if (uri == null) return null;
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(attrs);
            mp.setDataSource(appContext, uri);
            mp.setLooping(true);
            mp.prepare();
            mp.start();
            return mp;
        } catch (Exception e) {
            return null;
        }
    }

    private static synchronized void stopSound() {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {}
            player.release();
            player = null;
        }
        HANDLER.removeCallbacksAndMessages(SOUND_TOKEN);
    }

    private static synchronized void stopVibration() {
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
        HANDLER.removeCallbacksAndMessages(VIBRATE_TOKEN);
    }

    public static synchronized void stop(Context ctx) {
        stopSound();
        stopVibration();
        if (ctx != null) {
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm != null) nm.cancel(Notifs.ID_ALERT);
        }
    }
}
