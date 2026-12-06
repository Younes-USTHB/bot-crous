package fr.younes.crousalarme;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Transforme un nom de ville en URL de recherche CROUS :
 * on trouve les coordonnées de la ville (géocodeur public de l'État),
 * puis on construit une zone de N km autour.
 */
public final class CitySearch {

    private static final String[] GEOCODERS = {
            "https://data.geopf.fr/geocodage/search?index=address&type=municipality&limit=1&q=",
            "https://api-adresse.data.gouv.fr/search/?type=municipality&limit=1&q="
    };

    public static final class Place {
        public final String name;
        public final double lon;
        public final double lat;

        Place(String name, double lon, double lat) {
            this.name = name;
            this.lon = lon;
            this.lat = lat;
        }
    }

    private CitySearch() {}

    /** Zones prédéfinies : nom normalisé → {ouest, nord, est, sud}. */
    private static double[] presetBounds(String zone) {
        String z = java.text.Normalizer.normalize(zone, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        switch (z) {
            case "iledefrance":
            case "idf":
            case "paris":
            case "regionparisienne":
                return new double[]{1.4461, 49.2413, 3.5590, 48.1205};
            case "france":
            case "toutelafrance":
                return new double[]{-5.2, 51.2, 9.7, 41.3};
            default:
                return null;
        }
    }

    /**
     * Renvoie l'URL de recherche pour une zone : « Île-de-France », « France »,
     * ou une ville (avec un rayon en km).
     */
    public static String urlForZone(String currentUrl, String zone, int radiusKm) throws IOException {
        double[] b = presetBounds(zone);
        if (b != null) return build(currentUrl, b[0], b[1], b[2], b[3]);
        Place p = geocode(zone);
        double dLat = radiusKm / 111.0;
        double dLon = radiusKm / (111.0 * Math.cos(Math.toRadians(p.lat)));
        return build(currentUrl, p.lon - dLon, p.lat + dLat, p.lon + dLon, p.lat - dLat);
    }

    public static boolean isPreset(String zone) {
        return presetBounds(zone) != null;
    }

    private static String build(String currentUrl, double west, double north, double east, double south) {
        String tool = "48";
        Matcher m = Pattern.compile("/tools/(\\d+)/").matcher(currentUrl == null ? "" : currentUrl);
        if (m.find()) tool = m.group(1);
        return String.format(Locale.US, "%s/tools/%s/search?bounds=%.4f_%.4f_%.4f_%.4f",
                Checker.BASE, tool, west, north, east, south);
    }

    public static Place geocode(String city) throws IOException {
        String q = URLEncoder.encode(city.trim(), StandardCharsets.UTF_8.name());
        IOException last = null;
        for (String base : GEOCODERS) {
            try {
                JSONObject json = new JSONObject(Checker.get(base + q));
                JSONArray features = json.getJSONArray("features");
                if (features.length() == 0) throw new IOException("ville introuvable : " + city);
                JSONObject f = features.getJSONObject(0);
                JSONArray coords = f.getJSONObject("geometry").getJSONArray("coordinates");
                String name = f.getJSONObject("properties").optString("city",
                        f.getJSONObject("properties").optString("label", city));
                return new Place(name, coords.getDouble(0), coords.getDouble(1));
            } catch (IOException e) {
                last = e;
            } catch (Exception e) {
                last = new IOException("réponse illisible du géocodeur");
            }
        }
        throw last != null ? last : new IOException("géocodage impossible");
    }

}
