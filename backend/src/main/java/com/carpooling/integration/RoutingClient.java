package com.carpooling.integration;

import com.carpooling.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Road routing through OSRM (OpenStreetMap data). Returns road distance, travel time and the
 * route line. The public demo server is for development only; set OSRM_BASE_URL to a self-hosted
 * OSRM in production. Any failure returns empty so callers can fall back to straight lines.
 */
@Component
public class RoutingClient {

    private static final Logger log = LoggerFactory.getLogger(RoutingClient.class);

    public record LatLng(double lat, double lng) {
    }

    /** {@code geoJson} is a GeoJSON LineString ([lng, lat] order). */
    public record Route(int distanceM, int durationS, String geoJson) {
    }

    private final RestClient http;
    private final JsonMapper json;

    public RoutingClient(AppProperties props, JsonMapper json) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(6000);
        this.http = RestClient.builder()
                .baseUrl(props.maps().osrmBaseUrl())
                .defaultHeader("User-Agent", props.maps().userAgent())
                .requestFactory(factory)
                .build();
        this.json = json;
    }

    public Optional<Route> route(List<LatLng> points) {
        if (points.size() < 2) {
            return Optional.empty();
        }
        String coords = points.stream()
                .map(p -> String.format(Locale.ROOT, "%.6f,%.6f", p.lng(), p.lat()))
                .collect(Collectors.joining(";"));
        try {
            String body = http.get()
                    .uri("/route/v1/driving/" + coords + "?overview=full&geometries=geojson&steps=false")
                    .retrieve()
                    .body(String.class);
            JsonNode root = json.readTree(body);
            if (!"Ok".equals(root.path("code").asString()) || root.path("routes").isEmpty()) {
                log.warn("OSRM returned no route: {}", root.path("code").asString());
                return Optional.empty();
            }
            JsonNode route = root.path("routes").get(0);
            JsonNode geometry = route.path("geometry");
            if (geometry.path("coordinates").size() < 2) {
                return Optional.empty();
            }
            return Optional.of(new Route(
                    (int) Math.round(route.path("distance").asDouble()),
                    (int) Math.round(route.path("duration").asDouble()),
                    json.writeValueAsString(geometry)));
        } catch (RuntimeException e) {
            log.warn("Routing provider unavailable, falling back to straight line: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** GeoJSON LineString through the given points (used when no road route is available). */
    public String straightLine(List<LatLng> points) {
        String coords = points.stream()
                .map(p -> String.format(Locale.ROOT, "[%.6f,%.6f]", p.lng(), p.lat()))
                .collect(Collectors.joining(","));
        return "{\"type\":\"LineString\",\"coordinates\":[" + coords + "]}";
    }
}
