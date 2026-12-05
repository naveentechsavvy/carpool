package com.carpooling.controller;

import com.carpooling.integration.GeocodingClient;
import com.carpooling.integration.RoutingClient;
import com.carpooling.repository.TripGeoRepository;
import com.carpooling.security.CurrentUserId;
import com.carpooling.security.RateLimiter;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import java.util.UUID;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Place search, reverse geocoding and route estimates for the apps. */
@RestController
@Tag(name = "Maps & locations")
public class GeoController {

    /**
     * {@code straightLineDistanceM} is geographic (PostGIS). {@code roadDistanceM}/{@code roadDurationS}
     * come from the routing provider and are null when it is unavailable.
     */
    public record RouteEstimate(double straightLineDistanceM, Integer roadDistanceM, Integer roadDurationS,
                                String source) {
    }

    private final GeocodingClient geocoding;
    private final RoutingClient routing;
    private final TripGeoRepository geo;
    private final RateLimiter rateLimiter;

    public GeoController(GeocodingClient geocoding, RoutingClient routing, TripGeoRepository geo, RateLimiter rateLimiter) {
        this.geocoding = geocoding;
        this.routing = routing;
        this.geo = geo;
        this.rateLimiter = rateLimiter;
    }

    /**
     * The geocoder is shared by all users and limited to 1 request/second upstream, so each user
     * gets a fair share: 30 lookups per minute (cached results still count, which is fine).
     */
    private void limit(UUID userId) {
        rateLimiter.hit("geo:" + userId, 30, Duration.ofMinutes(1));
    }

    @GetMapping("/api/v1/geo/search")
    public List<GeocodingClient.Place> search(@CurrentUserId UUID me,
                                              @RequestParam @NotBlank @Size(min = 2, max = 200) String q,
                                              @RequestParam(defaultValue = "in") @Pattern(regexp = "[a-zA-Z]{2}") String country,
                                              @RequestParam(required = false) @DecimalMin("-90") @DecimalMax("90") Double lat,
                                              @RequestParam(required = false) @DecimalMin("-180") @DecimalMax("180") Double lng) {
        limit(me);
        return geocoding.search(q, country, lat, lng);
    }

    @GetMapping("/api/v1/geo/reverse")
    public List<GeocodingClient.Place> reverse(@CurrentUserId UUID me,
                                               @RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
                                               @RequestParam @DecimalMin("-180") @DecimalMax("180") double lng) {
        limit(me);
        return geocoding.reverse(lat, lng);
    }

    @GetMapping("/api/v1/geo/estimate")
    @Operation(summary = "Straight-line distance (PostGIS) plus road distance and driving time (routing provider)")
    public RouteEstimate estimate(@CurrentUserId UUID me,
                                  @RequestParam @DecimalMin("-90") @DecimalMax("90") double fromLat,
                                  @RequestParam @DecimalMin("-180") @DecimalMax("180") double fromLng,
                                  @RequestParam @DecimalMin("-90") @DecimalMax("90") double toLat,
                                  @RequestParam @DecimalMin("-180") @DecimalMax("180") double toLng) {
        limit(me);
        double straight = geo.distanceMeters(fromLat, fromLng, toLat, toLng);
        return routing.route(List.of(new RoutingClient.LatLng(fromLat, fromLng), new RoutingClient.LatLng(toLat, toLng)))
                .map(r -> new RouteEstimate(Math.round(straight), r.distanceM(), r.durationS(), "OSRM"))
                .orElse(new RouteEstimate(Math.round(straight), null, null, "STRAIGHT_LINE"));
    }
}
