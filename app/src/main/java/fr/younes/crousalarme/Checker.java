package fr.younes.crousalarme;

import android.webkit.CookieManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Télécharge la page de recherche CROUS et repère les logements affichés. */
public final class Checker {

    public static final String BASE = "https://trouverunlogement.lescrous.fr";

    /** Chaque logement a un lien du type /tools/48/accommodations/1234 */
    private static final Pattern ACCOMMODATION =
            Pattern.compile("(?:/tools/\\d+)?/accommodations/\\d+");

    public static final class Result {
        /** Chemins des logements, ex. /tools/48/accommodations/1234 */
        public final List<String> paths;
        public final boolean noResultText;
        /** Nombre annoncé par le site. */
        public final int total;

        Result(List<String> paths, boolean noResultText, int total) {
            this.paths = paths;
            this.noResultText = noResultText;
            this.total = total;
        }
    }

    private Checker() {}

    public static String absolute(String path) {
        return path.startsWith("http") ? path : BASE + path;
    }

    public static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20_000);
        c.setReadTimeout(30_000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36");
        c.setRequestProperty("Accept-Language", "fr-FR,fr;q=0.9");

        // Si tu t'es connecté au CROUS dans l'appli, on réutilise ta session.
        if (url.startsWith(BASE)) {
            try {
                String cookie = CookieManager.getInstance().getCookie(url);
                if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
            } catch (Throwable ignored) {
                // WebView indisponible : on continue sans session.
            }
        }

        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("réponse HTTP " + code);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) sb.append(line).append('\n');
            }
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    /** « 12 logements trouvés » → 12 */
    private static final Pattern TOTAL = Pattern.compile("(\\d+)\\s+logements?\\s+trouv");
    private static final int MAX_PAGES = 10;

    public static Result fetch(String url) throws IOException {
        String html = get(url);
        boolean none = html.contains("Aucun logement trouvé");
        LinkedHashSet<String> paths = new LinkedHashSet<>();
        addPaths(html, paths);

        // Plusieurs pages de résultats : on les parcourt (10 pages max).
        Matcher t = TOTAL.matcher(html);
        int total = t.find() ? Integer.parseInt(t.group(1)) : paths.size();
        String sep = url.contains("?") ? "&" : "?";
        for (int page = 2; page <= MAX_PAGES && paths.size() < total; page++) {
            int before = paths.size();
            addPaths(get(url + sep + "page=" + page), paths);
            if (paths.size() == before) break;
        }
        return new Result(new ArrayList<>(paths), none, total);
    }

    private static void addPaths(String html, LinkedHashSet<String> paths) {
        Matcher m = ACCOMMODATION.matcher(html);
        while (m.find()) paths.add(m.group());
    }
}
