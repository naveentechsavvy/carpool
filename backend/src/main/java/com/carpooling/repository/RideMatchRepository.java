package com.carpooling.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Matches published trips with passengers' open ride requests (PostGIS). A pair matches when:
 * <ul>
 *   <li>the trip's route passes within the radius of BOTH the request's pickup and drop-off,</li>
 *   <li>in the right direction (pickup comes before drop-off along the route),</li>
 *   <li>the driver's estimated time at the pickup falls inside the passenger's departure window
 *       (trip departure + the share of the route driven before the pickup),</li>
 *   <li>there are enough free seats, neither user blocked the other, and the women-only rules hold.</li>
 * </ul>
 * The same query answers "which passengers fit this trip" and "which trips fit this request".
 */
@Repository
public class RideMatchRepository {

    /** One matching (trip, request) pair. Fractions are 0..1 along the route. */
    public record Pair(UUID tripId, UUID requestId, double pickupDistanceM, double dropoffDistanceM,
                       double pickupFraction, double dropoffFraction, Instant estimatedPickupAt) {
    }

    // Average speed used to estimate the pickup time when the route has no driving duration: 40 km/h.
    private static final String SQL = """
            SELECT * FROM (
                SELECT t.id AS trip_id, r.id AS request_id,
                       ST_Distance(t.route, r.origin)      AS pickup_m,
                       ST_Distance(t.route, r.destination) AS dropoff_m,
                       ST_LineLocatePoint(t.route::geometry, r.origin::geometry)      AS pf,
                       ST_LineLocatePoint(t.route::geometry, r.destination::geometry) AS df,
                       t.departure_at, t.route_duration_s, t.route_distance_m,
                       r.earliest_departure, r.latest_departure
                  FROM trips t
                  JOIN ride_requests r
                    ON ST_DWithin(t.route, r.origin, :radius)
                   AND ST_DWithin(t.route, r.destination, :radius)
                  JOIN users du ON du.id = t.driver_id AND du.status = 'ACTIVE'
                  JOIN users pu ON pu.id = r.passenger_id AND pu.status = 'ACTIVE'
                 WHERE (CAST(:trip AS uuid) IS NULL OR t.id = CAST(:trip AS uuid))
                   AND (CAST(:req AS uuid) IS NULL OR r.id = CAST(:req AS uuid))
                   AND t.status = 'PUBLISHED' AND t.route IS NOT NULL AND t.departure_at > now()
                   AND r.status = 'ACTIVE' AND r.latest_departure > now()
                   AND r.passenger_id <> t.driver_id
                   AND r.seats <= t.seats_available
                   AND (NOT r.women_only OR t.women_only)
                   AND (NOT t.women_only OR EXISTS (
                         SELECT 1 FROM women_verifications w
                           JOIN user_profiles p ON p.user_id = w.user_id
                          WHERE w.user_id = r.passenger_id AND w.status = 'APPROVED' AND p.gender = 'FEMALE'))
                   AND NOT EXISTS (SELECT 1 FROM user_blocks b
                                    WHERE (b.blocker_id = t.driver_id AND b.blocked_id = r.passenger_id)
                                       OR (b.blocker_id = r.passenger_id AND b.blocked_id = t.driver_id))
            ) m
            CROSS JOIN LATERAL (
                SELECT m.departure_at + make_interval(secs => m.pf *
                       COALESCE(m.route_duration_s::float8, m.route_distance_m / 11.0, 0)) AS pickup_at
            ) e
            WHERE m.pf < m.df
              AND e.pickup_at BETWEEN m.earliest_departure AND m.latest_departure
            ORDER BY m.pickup_m + m.dropoff_m, e.pickup_at
            LIMIT 50
            """;

    private final JdbcClient jdbc;

    public RideMatchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Pass a trip id, a request id, or both (to check one pair). */
    public List<Pair> pairs(UUID tripId, UUID requestId, int radiusM) {
        return jdbc.sql(SQL)
                .param("trip", tripId == null ? null : tripId.toString())
                .param("req", requestId == null ? null : requestId.toString())
                .param("radius", radiusM)
                .query((rs, i) -> new Pair(rs.getObject("trip_id", UUID.class), rs.getObject("request_id", UUID.class),
                        rs.getDouble("pickup_m"), rs.getDouble("dropoff_m"), rs.getDouble("pf"), rs.getDouble("df"),
                        rs.getTimestamp("pickup_at").toInstant()))
                .list();
    }
}
