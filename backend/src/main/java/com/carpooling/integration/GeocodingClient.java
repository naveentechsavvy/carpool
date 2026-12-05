package com.carpooling.integration;

import com.carpooling.config.AppProperties;
import com.carpooling.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Place search and reverse geocoding, all OpenStreetMap data, no API keys.
 * <ul>
 *   <li><b>Search</b> uses Photon: typo-tolerant and made for search-as-you-type ("banglore electr"
 *       finds Electronic City). {@link PlaceHints} first fixes common city spellings and adds the
 *       city's main places. If Photon fails or finds nothing, Nominatim is tried.</li>
 *   <li><b>Reverse</b> ("address under the pin") uses Nominatim.</li>
 * </ul>
 * Results are cached in Valkey for 24 hours. Nominatim calls are throttled to 1 per second, as its
 * usage policy requires.
 */
@Component
public class GeocodingClient {

    private static final Logger log = LoggerFactory.getLogger(GeocodingClient.class);
    private static final Duration CACHE_TTL = Duration.ofHours(24);
    private static final int MAX_RESULTS = 10;
    /** India, for country=in: minLon,minLat,maxLon,maxLat. */
    private static final String INDIA_BBOX = "68.1,6.5,97.4,35.7";

    /**
     * {@code kind}: city, area, train, bus, airport for suggested main places; for map results the
     * OpenStreetMap type (e.g. "city", "street", "house"); may be null.
     */
    public record Place(String displayName, double lat, double lng, String kind) {
    }

    private final RestClient nominatim;
    private final RestClient photon;
    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final PlaceHints hints;
    private final Object throttleLock = new Object();
    private long lastCallMillis;

    public GeocodingClient(AppProperties props, StringRedisTemplate redis, JsonMapper json, PlaceHints hints) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(6000);
        this.nominatim = RestClient.builder()
                .baseUrl(props.maps().nominatimBaseUrl())
                .defaultHeader("User-Agent", props.maps().userAgent())
                .requestFactory(factory)
                .build();
        this.photon = RestClient.builder()
                .baseUrl(props.maps().photonBaseUrl())
                .defaultHeader("User-Agent", props.maps().userAgent())
                .requestFactory(factory)
                .build();
        this.redis = redis;
        this.json = json;
        this.hints = hints;
    }

    /**
     * @param nearLat/nearLng optional: results near this point (e.g. the map's centre) rank higher.
     */
    public List<Place> search(String query, String countryCode, Double nearLat, Double nearLng) {
        String cc = countryCode == null ? "" : countryCode.toLowerCase(Locale.ROOT);
        PlaceHints.Corrected fixed = hints.correct(query);
        // A town named in the query ("... vaniyambadi") wins over the map's position: results are centred
        // on it and kept within TOWN_RADIUS_KM, so a similar-looking town elsewhere never shows up.
        PlaceHints.City town = fixed.city();
        Double biasLat = town != null ? Double.valueOf(town.lat()) : nearLat;
        Double biasLng = town != null ? Double.valueOf(town.lng()) : nearLng;

        // "bus stop" / "bus stand" / "busstand": also try "bus station", the name most such places have on the map.
        List<String> queries = new ArrayList<>(List.of(fixed.query()));
        if (PlaceHints.mentionsBusStop(fixed.query())) {
            queries.add(PlaceHints.asBusStation(fixed.query()));
        }
        List<Place> map = new ArrayList<>();
        for (String q : queries) {
            for (Place p : mapSearch(q, cc, biasLat, biasLng)) {
                if (town == null || kmBetween(p.lat(), p.lng(), town.lat(), town.lng()) <= TOWN_RADIUS_KM) {
                    map.add(p);
                }
            }
        }

        // Main places first (they are the usual pickup points), then map results; no near-duplicates.
        List<Place> merged = new ArrayList<>(hints.suggestions(fixed));
        for (Place p : map) {
            boolean dup = merged.stream().anyMatch(m -> close(m, p)
                    && first(m.displayName()).equalsIgnoreCase(first(p.displayName())));
            if (!dup) {
                merged.add(p);
            }
        }
        // The landmark isn't on the map (common for small shops and hotels): offer the town itself, so the
        // user can open it and move the pin to the exact spot instead of getting nothing (or another town).
        if (merged.isEmpty() && town != null) {
            merged.add(new Place(town.city() + ", " + town.state() + ", India", town.lat(), town.lng(), "fallback"));
        }
        return merged.size() > MAX_RESULTS ? merged.subList(0, MAX_RESULTS) : merged;
    }

    /** One provider search, cached: Photon first, Nominatim when Photon fails or finds nothing. */
    private List<Place> mapSearch(String q, String cc, Double lat, Double lng) {
        String bias = lat == null || lng == null ? "" : String.format(Locale.ROOT, "%.2f,%.2f", lat, lng);
        return cached("carpool:geo:search2:" + cc + ":" + bias + ":" + q, () -> {
            List<Place> found;
            try {
                found = photonSearch(q, cc, lat, lng);
            } catch (RuntimeException e) {
                log.warn("Photon search failed, using Nominatim: {}", e.getMessage());
                found = List.of();
            }
            return found.isEmpty() ? nominatimSearch(q, cc) : found;
        });
    }

    private static final double TOWN_RADIUS_KM = 30;

    /** Straight-line distance, good enough for "is this in that town". */
    public static double kmBetween(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1), dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    public List<Place> reverse(double lat, double lng) {
        String cacheKey = String.format(Locale.ROOT, "carpool:geo:rev:%.5f,%.5f", lat, lng);
        String path = String.format(Locale.ROOT, "/reverse?format=jsonv2&lat=%.6f&lon=%.6f&zoom=18", lat, lng);
        return cached(cacheKey, () -> {
            JsonNode n = json.readTree(callNominatim(path));
            if (n.has("error")) {
                return List.of();
            }
            return List.of(new Place(n.path("display_name").asString(), n.path("lat").asDouble(),
                    n.path("lon").asDouble(), null));
        });
    }

    // ------------------------------------------------------------------ providers

    private List<Place> photonSearch(String q, String cc, Double lat, Double lng) {
        StringBuilder path = new StringBuilder("/api/?limit=10&lang=en&q=")
                .append(URLEncoder.encode(q, StandardCharsets.UTF_8));
        if ("in".equals(cc)) {
            path.append("&bbox=").append(INDIA_BBOX);
        }
        if (lat != null && lng != null) {
            path.append(String.format(Locale.ROOT, "&lat=%.5f&lon=%.5f", lat, lng));
        }
        JsonNode root = json.readTree(photon.get().uri(path.toString()).retrieve().body(String.class));
        List<Place> places = new ArrayList<>();
        for (JsonNode f : root.path("features")) {
            JsonNode p = f.path("properties");
            if (!cc.isEmpty() && p.has("countrycode") && !cc.equalsIgnoreCase(p.path("countrycode").asString())) {
                continue;
            }
            JsonNode c = f.path("geometry").path("coordinates");
            places.add(new Place(photonName(p), c.path(1).asDouble(), c.path(0).asDouble(),
                    p.path("type").asString(null)));
        }
        return places;
    }

    /** "Electronic City, Bangalore South, Karnataka, India" from Photon's address parts. */
    private static String photonName(JsonNode p) {
        Set<String> parts = new LinkedHashSet<>();
        String name = p.path("name").asString("");
        String street = p.path("street").asString("");
        String house = p.path("housenumber").asString("");
        if (!name.isBlank()) {
            parts.add(name);
        } else if (!street.isBlank()) {
            parts.add(house.isBlank() ? street : house + " " + street);
        }
        if (!name.isBlank() && !street.isBlank()) {
            parts.add(street);
        }
        for (String k : List.of("locality", "district", "city", "county", "state", "country")) {
            String v = p.path(k).asString("");
            if (!v.isBlank()) {
                parts.add(v);
            }
        }
        return String.join(", ", parts);
    }

    private List<Place> nominatimSearch(String q, String cc) {
        String path = "/search?format=jsonv2&limit=8&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8)
                + (cc.isEmpty() ? "" : "&countrycodes=" + URLEncoder.encode(cc, StandardCharsets.UTF_8));
        JsonNode root = json.readTree(callNominatim(path));
        List<Place> places = new ArrayList<>();
        for (JsonNode n : root) {
            places.add(new Place(n.path("display_name").asString(), n.path("lat").asDouble(), n.path("lon").asDouble(),
                    n.path("type").asString(null)));
        }
        return places;
    }

    // ------------------------------------------------------------------ helpers

    private static String first(String displayName) {
        int i = displayName.indexOf(',');
        return (i < 0 ? displayName : displayName.substring(0, i)).trim();
    }

    /** Within roughly 1 km. */
    private static boolean close(Place a, Place b) {
        return Math.abs(a.lat() - b.lat()) < 0.01 && Math.abs(a.lng() - b.lng()) < 0.01;
    }

    private interface Loader {
        List<Place> load();
    }

    private List<Place> cached(String key, Loader loader) {
        try {
            String hit = redis.opsForValue().get(key);
            if (hit != null) {
                return json.readValue(hit, new TypeReference<List<Place>>() {
                });
            }
        } catch (RuntimeException e) {
            log.debug("Geocoding cache read failed: {}", e.getMessage());
        }
        List<Place> result;
        try {
            result = loader.load();
        } catch (RuntimeException e) {
            log.warn("Geocoding provider unavailable: {}", e.getMessage());
            throw ApiException.unavailable("GEOCODING_UNAVAILABLE", "Place search is unavailable. Please try again.");
        }
        try {
            redis.opsForValue().set(key, json.writeValueAsString(result), CACHE_TTL);
        } catch (RuntimeException e) {
            log.debug("Geocoding cache write failed: {}", e.getMessage());
        }
        return result;
    }

    /** Serialises calls so this server sends at most one request per second to Nominatim. */
    private String callNominatim(String path) {
        synchronized (throttleLock) {
            long wait = 1000 - (System.currentTimeMillis() - lastCallMillis);
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted");
                }
            }
            try {
                return nominatim.get().uri(path).retrieve().body(String.class);
            } finally {
                lastCallMillis = System.currentTimeMillis();
            }
        }
    }
}
