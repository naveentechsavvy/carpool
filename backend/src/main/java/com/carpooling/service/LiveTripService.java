package com.carpooling.service;

import com.carpooling.entity.Booking;
import com.carpooling.entity.Trip;
import com.carpooling.entity.UserProfile;
import com.carpooling.entity.Vehicle;
import com.carpooling.exception.ApiException;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.TripGeoRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.VehicleRepository;
import com.carpooling.security.RateLimiter;
import com.carpooling.security.TokenService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Live trip location and share links.
 * <ul>
 *   <li>While a trip is in progress the driver's app sends its position every few seconds; the latest
 *       one is kept in Valkey for 15 minutes (no location history is stored).</li>
 *   <li>The driver and confirmed passengers can see it, and can create a share link for family. The
 *       link is unguessable (only its hash is stored), shows only what's needed to follow the car, and
 *       stops working when the trip ends or the person who shared it stops sharing.</li>
 * </ul>
 */
@Service
public class LiveTripService {

    public record LiveLocation(double lat, double lng, Instant updatedAt) {
    }

    /** What a share link shows. {@code status}: UPCOMING, ON_THE_WAY or ENDED. */
    public record PublicView(String status, String driverName, String vehicle, String registration,
                             String from, String to, Instant departureAt, Instant estimatedArrivalAt,
                             String sharedBy, List<double[]> route, LiveLocation location) {
    }

    private static final Duration LOCATION_TTL = Duration.ofMinutes(15);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final List<Booking.Status> CONFIRMED = List.of(Booking.Status.ACCEPTED, Booking.Status.COMPLETED);

    private final TripRepository trips;
    private final BookingRepository bookings;
    private final VehicleRepository vehicles;
    private final UserProfileRepository profiles;
    private final TripGeoRepository geo;
    private final StringRedisTemplate redis;
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final RateLimiter rateLimiter;

    public LiveTripService(TripRepository trips, BookingRepository bookings, VehicleRepository vehicles,
                           UserProfileRepository profiles, TripGeoRepository geo, StringRedisTemplate redis,
                           JdbcClient jdbc, JsonMapper json, RateLimiter rateLimiter) {
        this.trips = trips;
        this.bookings = bookings;
        this.vehicles = vehicles;
        this.profiles = profiles;
        this.geo = geo;
        this.redis = redis;
        this.jdbc = jdbc;
        this.json = json;
        this.rateLimiter = rateLimiter;
    }

    // ------------------------------------------------------------------ live location

    /** The driver's app reports where the car is. Only while the trip is in progress. */
    public void updateLocation(UUID driverId, UUID tripId, double lat, double lng) {
        Trip t = trip(tripId);
        if (!t.getDriverId().equals(driverId)) {
            throw ApiException.notFound("Trip");
        }
        if (t.getStatus() != Trip.Status.IN_PROGRESS) {
            throw ApiException.conflict("TRIP_NOT_IN_PROGRESS", "Live location is shared only during the trip");
        }
        rateLimiter.hit("live-loc:" + tripId, 120, Duration.ofMinutes(10));
        redis.opsForValue().set(key(tripId),
                json.writeValueAsString(Map.of("lat", lat, "lng", lng, "at", Instant.now().toString())), LOCATION_TTL);
    }

    /** For the driver and confirmed passengers. Null when no recent position is known. */
    public LiveLocation location(UUID userId, UUID tripId) {
        Trip t = trip(tripId);
        requireParticipant(userId, t);
        return current(tripId);
    }

    // ------------------------------------------------------------------ share links

    /** Creates a share link for the trip. Returns the token (shown once; only its hash is stored). */
    public String share(UUID userId, UUID tripId) {
        Trip t = trip(tripId);
        requireParticipant(userId, t);
        if (t.getStatus() != Trip.Status.PUBLISHED && t.getStatus() != Trip.Status.IN_PROGRESS) {
            throw ApiException.conflict("TRIP_ENDED", "This trip has ended");
        }
        rateLimiter.hit("share-create:" + userId, 20, Duration.ofHours(1));
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("INSERT INTO trip_shares (token_hash, trip_id, created_by) VALUES (:h, :t, :u)")
                .param("h", TokenService.sha256(token)).param("t", tripId).param("u", userId).update();
        return token;
    }

    /** Stops every share link this user made for the trip. */
    public void stopSharing(UUID userId, UUID tripId) {
        jdbc.sql("UPDATE trip_shares SET revoked_at = now() WHERE trip_id = :t AND created_by = :u AND revoked_at IS NULL")
                .param("t", tripId).param("u", userId).update();
    }

    /** What anyone with the link sees. Unknown, stopped or ended links reveal nothing about the trip. */
    public PublicView publicView(String token, String clientIp) {
        rateLimiter.hit("share-view:" + clientIp, 600, Duration.ofHours(1));
        if (token == null || token.length() > 64) {
            throw ApiException.notFound("Shared trip");
        }
        Map<String, Object> share = jdbc.sql("""
                        SELECT trip_id, created_by FROM trip_shares
                         WHERE token_hash = :h AND revoked_at IS NULL
                        """)
                .param("h", TokenService.sha256(token))
                .query((rs, i) -> Map.<String, Object>of("trip", rs.getObject("trip_id", UUID.class),
                        "by", rs.getObject("created_by", UUID.class)))
                .optional().orElseThrow(() -> ApiException.notFound("Shared trip"));
        Trip t = trip((UUID) share.get("trip"));
        if (t.getStatus() != Trip.Status.PUBLISHED && t.getStatus() != Trip.Status.IN_PROGRESS) {
            return new PublicView("ENDED", null, null, null, null, null, null, null, null, List.of(), null);
        }
        Vehicle v = vehicles.findById(t.getVehicleId()).orElse(null);
        String status = t.getStatus() == Trip.Status.IN_PROGRESS ? "ON_THE_WAY" : "UPCOMING";
        return new PublicView(status, firstName(t.getDriverId()),
                v == null ? null : (v.getColor() + " " + v.getMake() + " " + v.getModel()).trim(),
                v == null ? null : v.getRegistrationNumber(),
                shortName(t.getOriginAddress()), shortName(t.getDestinationAddress()), t.getDepartureAt(),
                t.getRouteDurationS() == null ? null : t.getDepartureAt().plusSeconds(t.getRouteDurationS()),
                firstName((UUID) share.get("by")), geo.routeCoordinates(t.getId()),
                t.getStatus() == Trip.Status.IN_PROGRESS ? current(t.getId()) : null);
    }

    // ------------------------------------------------------------------ helpers

    private LiveLocation current(UUID tripId) {
        String raw = redis.opsForValue().get(key(tripId));
        if (raw == null) {
            return null;
        }
        JsonNode n = json.readTree(raw);
        return new LiveLocation(n.path("lat").asDouble(), n.path("lng").asDouble(), Instant.parse(n.path("at").asString()));
    }

    private void requireParticipant(UUID userId, Trip t) {
        if (t.getDriverId().equals(userId)) {
            return;
        }
        boolean passenger = bookings.findByTripIdAndStatusIn(t.getId(), CONFIRMED).stream()
                .anyMatch(b -> b.getPassengerId().equals(userId));
        if (!passenger) {
            throw ApiException.forbidden("Only the driver and confirmed passengers can do this");
        }
    }

    private Trip trip(UUID tripId) {
        return trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
    }

    private String firstName(UUID userId) {
        return profiles.findById(userId).map(UserProfile::getFullName).map(n -> n.trim().split("\\s+")[0]).orElse("Driver");
    }

    private static String shortName(String address) {
        return address == null ? null : address.split(",")[0].trim();
    }

    private static String key(UUID tripId) {
        return "carpool:trip:loc:" + tripId;
    }
}
