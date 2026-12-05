package com.carpooling.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * All PostGIS work for trips. Distances here are GEOGRAPHIC (straight-line on the earth's surface,
 * in metres, using geography types). Road distance/duration comes from the routing provider and is
 * stored separately in trips.route_distance_m / route_duration_s.
 */
@Repository
public class TripGeoRepository {

    private final JdbcClient jdbc;

    public TripGeoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Matching trip row from a search, with geographic match details. */
    public record Match(UUID tripId, double pickupDistanceM, double dropoffDistanceM,
                        double pickupFraction, double dropoffFraction) {
    }

    /** Nearby trip row: how far the trip's starting point is from the user. */
    public record Nearby(UUID tripId, double distanceM) {
    }

    /**
     * Stores the trip's route line. {@code geoJsonLineString} must be a GeoJSON LineString in
     * [lng, lat] order. When {@code distanceM} is null (no road route), the geographic length of
     * the line is stored instead and the source says STRAIGHT_LINE.
     */
    public void saveRoute(UUID tripId, String geoJsonLineString, String source, Integer distanceM, Integer durationS) {
        jdbc.sql("""
                        UPDATE trips
                           SET route = ST_SetSRID(ST_GeomFromGeoJSON(:geojson), 4326)::geography,
                               route_source = :source,
                               route_distance_m = COALESCE(:distance,
                                   round(ST_Length(ST_SetSRID(ST_GeomFromGeoJSON(:geojson), 4326)::geography))::int),
                               route_duration_s = :duration
                         WHERE id = :id
                        """)
                .param("geojson", geoJsonLineString)
                .param("source", source)
                .param("distance", distanceM)
                .param("duration", durationS)
                .param("id", tripId)
                .update();
    }

    /** Route as [lat, lng] pairs, simplified (~10 m tolerance) for drawing on a map. */
    public List<double[]> routeCoordinates(UUID tripId) {
        return jdbc.sql("""
                        SELECT ST_Y(dp.geom) AS lat, ST_X(dp.geom) AS lng
                          FROM trips t,
                               LATERAL ST_DumpPoints(ST_SimplifyPreserveTopology(t.route::geometry, 0.0001)) dp
                         WHERE t.id = :id AND t.route IS NOT NULL
                         ORDER BY dp.path
                        """)
                .param("id", tripId)
                .query((rs, i) -> new double[]{rs.getDouble("lat"), rs.getDouble("lng")})
                .list();
    }

    /** Geographic distance in metres between two points (ST_Distance on geography). */
    public double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        return jdbc.sql("""
                        SELECT ST_Distance(ST_SetSRID(ST_MakePoint(:lng1, :lat1), 4326)::geography,
                                           ST_SetSRID(ST_MakePoint(:lng2, :lat2), 4326)::geography)
                        """)
                .param("lat1", lat1).param("lng1", lng1).param("lat2", lat2).param("lng2", lng2)
                .query(Double.class)
                .single();
    }

    /**
     * Where a pickup and drop-off fall on the trip's route: fractions 0..1 along the line and the
     * geographic distance from the route. Used to validate a booking's points and estimate its segment.
     */
    public Match locateOnRoute(UUID tripId, double pickupLat, double pickupLng, double dropLat, double dropLng) {
        return jdbc.sql("""
                        WITH p AS (SELECT ST_SetSRID(ST_MakePoint(:plng, :plat), 4326)::geography AS pickup,
                                          ST_SetSRID(ST_MakePoint(:dlng, :dlat), 4326)::geography AS dropoff)
                        SELECT t.id,
                               ST_Distance(t.route, p.pickup)  AS pickup_m,
                               ST_Distance(t.route, p.dropoff) AS dropoff_m,
                               ST_LineLocatePoint(t.route::geometry, p.pickup::geometry)  AS pickup_frac,
                               ST_LineLocatePoint(t.route::geometry, p.dropoff::geometry) AS dropoff_frac
                          FROM trips t, p
                         WHERE t.id = :id AND t.route IS NOT NULL
                        """)
                .param("plat", pickupLat).param("plng", pickupLng)
                .param("dlat", dropLat).param("dlng", dropLng)
                .param("id", tripId)
                .query((rs, i) -> new Match(rs.getObject("id", UUID.class), rs.getDouble("pickup_m"),
                        rs.getDouble("dropoff_m"), rs.getDouble("pickup_frac"), rs.getDouble("dropoff_frac")))
                .optional()
                .orElse(null);
    }

    /**
     * Trips whose route passes within {@code radiusM} of BOTH the passenger's pickup and drop-off,
     * travelling in the right direction (pickup comes before drop-off along the route).
     * Uses the GiST index on trips.route through ST_DWithin.
     */
    public List<Match> search(double pickupLat, double pickupLng, double dropLat, double dropLng,
                              Instant from, Instant to, int seats, int radiusM, UUID viewerId,
                              boolean viewerIsFemale, boolean womenOnly, String pickRx, String dropRx, int limit, int offset,
                              String kind, boolean helmet) {
        return jdbc.sql(SEARCH_SQL + """
                         ORDER BY (ST_Distance(t.route, p.pickup) + ST_Distance(t.route, p.dropoff)), t.departure_at
                         LIMIT :limit OFFSET :offset
                        """)
                .params(searchParams(pickupLat, pickupLng, dropLat, dropLng, from, to, seats, radiusM, viewerId, viewerIsFemale, womenOnly, pickRx, dropRx, kind, helmet))
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, i) -> new Match(rs.getObject("id", UUID.class), rs.getDouble("pickup_m"),
                        rs.getDouble("dropoff_m"), rs.getDouble("pickup_frac"), rs.getDouble("dropoff_frac")))
                .list();
    }

    public long countSearch(double pickupLat, double pickupLng, double dropLat, double dropLng,
                            Instant from, Instant to, int seats, int radiusM, UUID viewerId, boolean viewerIsFemale, boolean womenOnly,
                            String pickRx, String dropRx, String kind, boolean helmet) {
        return jdbc.sql("SELECT count(*) FROM (" + SEARCH_SQL + ") s")
                .params(searchParams(pickupLat, pickupLng, dropLat, dropLng, from, to, seats, radiusM, viewerId, viewerIsFemale, womenOnly, pickRx, dropRx, kind, helmet))
                .query(Long.class)
                .single();
    }

    /** Published trips starting within {@code radiusM} of a point and departing in the given window. */
    public List<Nearby> nearby(double lat, double lng, int radiusM, Instant from, Instant to, UUID viewerId,
                               boolean viewerIsFemale, boolean womenOnly, int limit) {
        return jdbc.sql("""
                        WITH p AS (SELECT ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography AS here)
                        SELECT t.id, ST_Distance(t.origin, p.here) AS distance_m
                          FROM trips t
                          JOIN users u ON u.id = t.driver_id AND u.status = 'ACTIVE'
                          CROSS JOIN p
                         WHERE t.status = 'PUBLISHED'
                           AND t.seats_available > 0
                           AND t.departure_at BETWEEN :from AND :to
                           AND t.driver_id <> :viewer
                           AND (NOT t.women_only OR :female)
               AND (NOT :womenOnly OR t.women_only)
                           AND ST_DWithin(t.origin, p.here, :radius)
                           AND NOT EXISTS (SELECT 1 FROM user_blocks b
                                            WHERE (b.blocker_id = t.driver_id AND b.blocked_id = :viewer)
                                               OR (b.blocker_id = :viewer AND b.blocked_id = t.driver_id))
                         ORDER BY distance_m, t.departure_at
                         LIMIT :limit
                        """)
                .param("lat", lat).param("lng", lng).param("radius", radiusM)
                .param("from", Timestamp.from(from)).param("to", Timestamp.from(to))
                .param("viewer", viewerId).param("female", viewerIsFemale).param("womenOnly", womenOnly).param("limit", limit)
                .query((rs, i) -> new Nearby(rs.getObject("id", UUID.class), rs.getDouble("distance_m")))
                .list();
    }

    private static final String SEARCH_SQL = """
            WITH p AS (SELECT ST_SetSRID(ST_MakePoint(:plng, :plat), 4326)::geography AS pickup,
                              ST_SetSRID(ST_MakePoint(:dlng, :dlat), 4326)::geography AS dropoff)
            SELECT t.id, t.departure_at, t.route,
                   ST_Distance(t.route, p.pickup)  AS pickup_m,
                   ST_Distance(t.route, p.dropoff) AS dropoff_m,
                   ST_LineLocatePoint(t.route::geometry, p.pickup::geometry)  AS pickup_frac,
                   ST_LineLocatePoint(t.route::geometry, p.dropoff::geometry) AS dropoff_frac
              FROM trips t
              JOIN users u ON u.id = t.driver_id AND u.status = 'ACTIVE'
              CROSS JOIN p
             WHERE t.status = 'PUBLISHED'
               AND t.route IS NOT NULL
               AND t.departure_at BETWEEN :from AND :to
               AND t.seats_available >= :seats
               AND t.driver_id <> :viewer
               AND (NOT t.women_only OR :female)
               AND (NOT :womenOnly OR t.women_only)
               AND (:kind = '' OR t.vehicle_kind = :kind)
               AND (NOT :helmet OR t.spare_helmet)
               -- Near the route, OR the ride names that place as its start/stop (pickup) or stop/destination (drop).
               AND (ST_DWithin(t.route, p.pickup, :radius)
                    OR (:pickRx <> '' AND (t.origin_address ~* :pickRx OR EXISTS (
                        SELECT 1 FROM trip_stops s WHERE s.trip_id = t.id AND s.address ~* :pickRx))))
               AND (ST_DWithin(t.route, p.dropoff, :radius)
                    OR (:dropRx <> '' AND (t.destination_address ~* :dropRx OR EXISTS (
                        SELECT 1 FROM trip_stops s WHERE s.trip_id = t.id AND s.address ~* :dropRx))))
               AND ST_LineLocatePoint(t.route::geometry, p.pickup::geometry)
                   < ST_LineLocatePoint(t.route::geometry, p.dropoff::geometry)
               AND NOT EXISTS (SELECT 1 FROM user_blocks b
                                WHERE (b.blocker_id = t.driver_id AND b.blocked_id = :viewer)
                                   OR (b.blocker_id = :viewer AND b.blocked_id = t.driver_id))
            """;

    private static java.util.Map<String, Object> searchParams(double pickupLat, double pickupLng, double dropLat,
                                                              double dropLng, Instant from, Instant to, int seats,
                                                              int radiusM, UUID viewerId, boolean viewerIsFemale, boolean womenOnly,
                                                              String pickRx, String dropRx, String kind, boolean helmet) {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("kind", kind == null ? "" : kind);
        m.put("helmet", helmet);
        m.put("plat", pickupLat);
        m.put("plng", pickupLng);
        m.put("dlat", dropLat);
        m.put("dlng", dropLng);
        m.put("from", Timestamp.from(from));
        m.put("to", Timestamp.from(to));
        m.put("seats", seats);
        m.put("radius", radiusM);
        m.put("viewer", viewerId);
        m.put("female", viewerIsFemale);
        m.put("womenOnly", womenOnly);
        m.put("pickRx", pickRx == null ? "" : pickRx);
        m.put("dropRx", dropRx == null ? "" : dropRx);
        return m;
    }
}
