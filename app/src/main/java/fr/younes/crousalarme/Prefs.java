package fr.younes.crousalarme;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Réglages et état de l'appli, stockés sur le téléphone. */
public final class Prefs {

    /** Recherche par défaut : zone autour de Nanterre (ouest_nord_est_sud). */
    public static final String DEFAULT_URL =
            "https://trouverunlogement.lescrous.fr/tools/48/search?bounds=2.1700_48.9150_2.2450_48.8750";

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("crous", Context.MODE_PRIVATE);
    }

    public static String url(Context c) {
        String u = sp(c).getString("url", "");
        return (u == null || u.trim().isEmpty()) ? DEFAULT_URL : u.trim();
    }

    public static void setUrl(Context c, String url) {
        sp(c).edit().putString("url", url == null ? "" : url.trim()).apply();
    }

    /** Intervalle entre deux vérifications, en minutes (minimum 1). */
    public static int intervalMin(Context c) {
        return Math.max(1, sp(c).getInt("interval", 2));
    }

    public static void setIntervalMin(Context c, int minutes) {
        sp(c).edit().putInt("interval", Math.max(1, minutes)).apply();
    }

    public static boolean enabled(Context c) {
        return sp(c).getBoolean("enabled", false);
    }

    public static void setEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("enabled", on).apply();
    }

    /** Identifiants des logements déjà signalés (pour ne sonner qu'une fois par logement). */
    public static Set<String> seen(Context c) {
        return new HashSet<>(sp(c).getStringSet("seen", new HashSet<>()));
    }

    public static void setSeen(Context c, Set<String> ids) {
        sp(c).edit().putStringSet("seen", new HashSet<>(ids)).apply();
    }

    public static String status(Context c) {
        return sp(c).getString("status", "Aucune vérification pour l'instant.");
    }

    public static void setStatus(Context c, String s) {
        sp(c).edit().putString("status", s).apply();
    }
}
