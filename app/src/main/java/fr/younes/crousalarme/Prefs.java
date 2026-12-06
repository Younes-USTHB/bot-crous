package fr.younes.crousalarme;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Réglages et état de l'appli, stockés sur le téléphone. */
public final class Prefs {

    /** Zone par défaut. */
    public static final String DEFAULT_ZONE = "Île-de-France";

    /** Recherche par défaut : toute l'Île-de-France (ouest_nord_est_sud). */
    public static final String DEFAULT_URL =
            "https://trouverunlogement.lescrous.fr/tools/48/search?bounds=1.4461_49.2413_3.5590_48.1205";

    /** Intervalle minimum autorisé, pour ne pas surcharger le site du CROUS. */
    public static final int MIN_INTERVAL_SEC = 10;

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("crous", Context.MODE_PRIVATE);
    }

    // ---- Recherche

    public static String url(Context c) {
        String u = sp(c).getString("search_url", "");
        return (u == null || u.trim().isEmpty()) ? DEFAULT_URL : u.trim();
    }

    public static void setUrl(Context c, String url) {
        sp(c).edit().putString("search_url", url == null ? "" : url.trim()).apply();
    }

    public static String city(Context c) {
        return sp(c).getString("zone", DEFAULT_ZONE);
    }

    public static void setCity(Context c, String city) {
        sp(c).edit().putString("zone", city).apply();
    }

    public static int radiusKm(Context c) {
        return Math.max(1, sp(c).getInt("radius", 3));
    }

    public static void setRadiusKm(Context c, int km) {
        sp(c).edit().putInt("radius", Math.max(1, km)).apply();
    }

    // ---- Intervalle (en secondes)

    public static int intervalSec(Context c) {
        return Math.max(MIN_INTERVAL_SEC, sp(c).getInt("interval_sec", 60));
    }

    public static void setIntervalSec(Context c, int seconds) {
        sp(c).edit().putInt("interval_sec", Math.max(MIN_INTERVAL_SEC, seconds)).apply();
    }

    // ---- État : marche / pause / arrêt

    public static boolean enabled(Context c) {
        return sp(c).getBoolean("enabled", false);
    }

    public static void setEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("enabled", on).apply();
    }

    /** 0 = pas en pause ; Long.MAX_VALUE = pause jusqu'à reprise manuelle. */
    public static long pausedUntil(Context c) {
        return sp(c).getLong("paused_until", 0);
    }

    public static void setPausedUntil(Context c, long t) {
        sp(c).edit().putLong("paused_until", t).apply();
    }

    public static boolean isPaused(Context c) {
        return pausedUntil(c) > System.currentTimeMillis();
    }

    public static long nextCheckAt(Context c) {
        return sp(c).getLong("next_check", 0);
    }

    public static void setNextCheckAt(Context c, long t) {
        sp(c).edit().putLong("next_check", t).apply();
    }

    public static String status(Context c) {
        return sp(c).getString("status", "Aucune vérification pour l'instant.");
    }

    public static void setStatus(Context c, String s) {
        sp(c).edit().putString("status", s).apply();
    }

    /** Logements déjà signalés (pour ne sonner qu'une fois par logement). */
    public static Set<String> seen(Context c) {
        return new HashSet<>(sp(c).getStringSet("seen", new HashSet<>()));
    }

    public static void setSeen(Context c, Set<String> ids) {
        sp(c).edit().putStringSet("seen", new HashSet<>(ids)).apply();
    }

    // ---- Sonnerie

    public static boolean vibrate(Context c) {
        return sp(c).getBoolean("vibrate", true);
    }

    public static void setVibrate(Context c, boolean on) {
        sp(c).edit().putBoolean("vibrate", on).apply();
    }

    public static boolean maxVolume(Context c) {
        return sp(c).getBoolean("max_volume", true);
    }

    public static void setMaxVolume(Context c, boolean on) {
        sp(c).edit().putBoolean("max_volume", on).apply();
    }

    /** Ouvrir automatiquement le lien du logement trouvé dans le navigateur. */
    public static boolean autoOpen(Context c) {
        return sp(c).getBoolean("auto_open", false);
    }

    public static void setAutoOpen(Context c, boolean on) {
        sp(c).edit().putBoolean("auto_open", on).apply();
    }

    /** Lien du dernier logement trouvé. */
    public static String lastLink(Context c) {
        return sp(c).getString("last_link", url(c));
    }

    public static void setLastLink(Context c, String link) {
        sp(c).edit().putString("last_link", link).apply();
    }

    public static boolean soundEnabled(Context c) {
        return sp(c).getBoolean("sound_on", true);
    }

    public static void setSoundEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("sound_on", on).apply();
    }

    /** Son choisi dans les fichiers (vide = sonnerie d'alarme du téléphone). */
    public static String soundUri(Context c) {
        return sp(c).getString("sound_uri", "");
    }

    public static void setSoundUri(Context c, String uri) {
        sp(c).edit().putString("sound_uri", uri == null ? "" : uri).apply();
    }

    public static String soundName(Context c) {
        return sp(c).getString("sound_name", "");
    }

    public static void setSoundName(Context c, String name) {
        sp(c).edit().putString("sound_name", name == null ? "" : name).apply();
    }

    /** Durée de la sonnerie, en secondes. */
    public static int ringSec(Context c) {
        return Math.max(5, sp(c).getInt("ring_sec", 900));
    }

    public static void setRingSec(Context c, int s) {
        sp(c).edit().putInt("ring_sec", Math.max(5, s)).apply();
    }

    /** Durée du vibreur, en secondes. */
    public static int vibrateSec(Context c) {
        return Math.max(1, sp(c).getInt("vibrate_sec", 900));
    }

    public static void setVibrateSec(Context c, int s) {
        sp(c).edit().putInt("vibrate_sec", Math.max(1, s)).apply();
    }
}
