package com.carpooling.integration;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Helps place search with two things the map provider can't do well on its own:
 * <ul>
 *   <li><b>Spelling:</b> "banglore", "chenai", "trichy" are corrected to the city's name before searching.</li>
 *   <li><b>Main places:</b> typing a city suggests its well-known pickup points first (bus stands,
 *       railway stations, airport, big areas).</li>
 * </ul>
 * The list lives in {@code resources/popular-places.json}; add cities or places there.
 */
@Component
public class PlaceHints {

    public record HintPlace(String name, String kind, double lat, double lng) {
    }

    public record City(String city, String state, double lat, double lng, List<String> aliases,
                       List<HintPlace> places) {
    }

    /** The query with city spellings fixed, and the city it mentions (if any). */
    public record Corrected(String query, City city, List<String> otherWords) {
    }

    private final List<City> cities;

    public PlaceHints(JsonMapper json) throws IOException {
        try (InputStream in = new ClassPathResource("popular-places.json").getInputStream()) {
            this.cities = json.readValue(in, new TypeReference<List<City>>() {
            });
        }
    }

    public Corrected correct(String rawQuery) {
        String q = rawQuery.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        // Two-word aliases first ("new delhi").
        for (City c : cities) {
            for (String a : c.aliases()) {
                if (a.contains(" ") && q.contains(a)) {
                    String rest = q.replace(a, " ").trim();
                    return new Corrected((rest + " " + c.city()).trim(), c, words(rest));
                }
            }
        }
        List<String> words = words(q);
        for (int i = 0; i < words.size(); i++) {
            City c = cityFor(words.get(i));
            if (c != null) {
                List<String> rest = new ArrayList<>(words);
                rest.remove(i);
                String fixed = String.join(" ", rest) + " " + c.city();
                return new Corrected(fixed.trim(), c, rest);
            }
        }
        return new Corrected(q, null, words);
    }

    /**
     * Main places for the matched city. With extra words ("banglore electronic") only places whose name
     * contains those words; with the city alone, the city itself and all its main places.
     */
    public List<GeocodingClient.Place> suggestions(Corrected c) {
        List<GeocodingClient.Place> out = new ArrayList<>();
        if (c.city() != null) {
            City city = c.city();
            String suffix = ", " + city.city() + ", " + city.state() + ", India";
            if (c.otherWords().isEmpty()) {
                out.add(new GeocodingClient.Place(city.city() + ", " + city.state() + ", India", city.lat(), city.lng(), "city"));
            }
            for (HintPlace p : city.places()) {
                if (c.otherWords().isEmpty() || matchesAll(p.name(), c.otherWords())) {
                    out.add(new GeocodingClient.Place(p.name() + suffix, p.lat(), p.lng(), p.kind()));
                }
            }
            return out;
        }
        // No city named: a well-known place typed on its own ("majestic", "koyambedu").
        if (!c.otherWords().isEmpty()) {
            for (City city : cities) {
                for (HintPlace p : city.places()) {
                    if (matchesAll(p.name(), c.otherWords())) {
                        out.add(new GeocodingClient.Place(p.name() + ", " + city.city() + ", " + city.state() + ", India",
                                p.lat(), p.lng(), p.kind()));
                    }
                }
            }
        }
        return out;
    }

    private static final java.util.Set<String> GENERIC = java.util.Set.of("bus", "station", "stand", "railway", "junction",
            "terminus", "airport", "international", "road", "main", "city", "new", "old", "near", "opp", "opposite",
            "cross", "stop", "the", "and");

    /**
     * The place NAME in a chosen address, as a PostgreSQL word regex for "rides that mention this place".
     * "Vaniyambadi Bus Station, Krishnagiri - Ranipet Road, ..." gives {@code \m(vaniyambadi)\M};
     * "KSR Bengaluru City Railway Station" also matches Bangalore/Bengaluru spellings.
     * Empty when the address has no usable name (only numbers or generic words).
     */
    public String nameRegex(String address) {
        if (address == null || address.isBlank()) {
            return "";
        }
        java.util.LinkedHashSet<String> terms = new java.util.LinkedHashSet<>();
        for (String part : address.split(",")) {
            List<String> kept = new ArrayList<>();
            for (String w : words(part.toLowerCase(Locale.ROOT))) {
                if (w.length() >= 3 && !GENERIC.contains(w) && !Character.isDigit(w.charAt(0))) {
                    kept.add(w);
                }
            }
            if (kept.isEmpty()) {
                continue; // e.g. "12" or "Bus Stand": try the next part
            }
            terms.add(String.join("\\s+", kept));
            for (String w : kept) {
                City c = cityFor(w);
                if (c != null) {
                    terms.add(c.city().toLowerCase(Locale.ROOT));
                    c.aliases().stream().filter(a -> a.length() >= 4 && !a.contains(" ")).forEach(terms::add);
                }
            }
            break; // only the first meaningful part is the place's own name
        }
        if (terms.isEmpty()) {
            return "";
        }
        return "\\m(" + String.join("|", terms) + ")\\M";
    }

    private City cityFor(String word) {
        if (word.length() < 3) {
            return null;
        }
        for (City c : cities) {
            for (String a : c.aliases()) {
                if (a.equals(word)) {
                    return c;
                }
            }
        }
        // Allow small typos in longer words: 1 letter for 5-7 letters, 2 letters for 8+.
        int allowed = word.length() >= 8 ? 2 : word.length() >= 5 ? 1 : 0;
        if (allowed == 0) {
            return null;
        }
        City best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (City c : cities) {
            for (String a : c.aliases()) {
                if (a.contains(" ")) {
                    continue;
                }
                int d = distance(word, a);
                if (d <= allowed && d < bestDistance) {
                    best = c;
                    bestDistance = d;
                }
            }
        }
        return best;
    }

    /** People say "bus stop", "bus stand", "busstand" or "bus station" for the same place. */
    private static final java.util.Set<String> BUS_WORDS =
            java.util.Set.of("stop", "stand", "station", "stn", "busstand", "bustand", "busstop", "bustop", "terminus");
    private static final java.util.regex.Pattern BUS_PHRASE = java.util.regex.Pattern.compile(
            "\\b(bus\\s*(stop|stand|stn|station)|busstand|bustand|busstop|bustop)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** True when the query is about a bus stop / stand / station. */
    public static boolean mentionsBusStop(String query) {
        return BUS_PHRASE.matcher(query).find();
    }

    /** The same query with any bus wording turned into "bus station" (how most such places are named on the map). */
    public static String asBusStation(String query) {
        return BUS_PHRASE.matcher(query).replaceAll("bus station").replaceAll("\\s+", " ").trim();
    }

    /** Each typed word must start a word of the place name (allowing one typo in words of 5+ letters). */
    private static boolean matchesAll(String placeName, List<String> typed) {
        List<String> nameWords = words(placeName.toLowerCase(Locale.ROOT));
        for (String t : typed) {
            boolean ok = false;
            for (String n : nameWords) {
                if ((BUS_WORDS.contains(t) && BUS_WORDS.contains(n)) || (t.equals("bus") && n.startsWith("bus"))) {
                    ok = true;
                    break;
                }
                if (n.startsWith(t) || (t.length() >= 5 && n.length() >= t.length()
                        && distance(n.substring(0, t.length()), t) <= 1)) {
                    ok = true;
                    break;
                }
            }
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        for (String w : s.split("[^\\p{L}\\p{N}]+")) {
            if (!w.isBlank()) {
                out.add(w);
            }
        }
        return out;
    }

    /** Levenshtein edit distance. */
    static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}
