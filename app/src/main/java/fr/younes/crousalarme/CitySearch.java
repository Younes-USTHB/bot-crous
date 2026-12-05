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

    /** Construit l'URL CROUS pour une zone de radiusKm autour du point. */
    public static String buildUrl(String currentUrl, Place p, int radiusKm) {
        String tool = "48";
        Matcher m = Pattern.compile("/tools/(\\d+)/").matcher(currentUrl == null ? "" : currentUrl);
        if (m.find()) tool = m.group(1);

        double dLat = radiusKm / 111.0;
        double dLon = radiusKm / (111.0 * Math.cos(Math.toRadians(p.lat)));
        return String.format(Locale.US,
                "%s/tools/%s/search?bounds=%.4f_%.4f_%.4f_%.4f",
                Checker.BASE, tool, p.lon - dLon, p.lat + dLat, p.lon + dLon, p.lat - dLat);
    }
}
