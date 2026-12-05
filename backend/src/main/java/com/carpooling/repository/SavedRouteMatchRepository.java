package com.carpooling.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Finds published trips that fit a passenger's saved route (PostGIS), with the same rules as ride
 * requests: route near both points, right direction, free seats, women-only rules, no blocks; and
 * the driver's estimated time at the pickup falls on one of the route's weekdays, inside its daily
 * time window (in the route's time zone). Pairs already handled are skipped.
 */
@Repository
public class SavedRouteMatchRepository {

    public record Pair(UUID routeId, UUID passengerId, UUID tripId, Instant estimatedPickupAt) {
    }

    private static final String SQL = """
            SELECT * FROM (
                SELECT s.id AS route_id, s.passenger_id, s.days_mask, s.leave_from, s.leave_until, s.timezone,
                       t.id AS trip_id,
                       ST_LineLocatePoint(t.route::geometry, s.origin::geometry)      AS pf,
                       ST_LineLocatePoint(t.route::geometry, s.destination::geometry) AS df,
                       t.departure_at, t.route_duration_s, t.route_distance_m
                  FROM trips t
                  JOIN saved_routes s
                    ON ST_DWithin(t.route, s.origin, :radius)
                   AND ST_DWithin(t.route, s.destination, :radius)
                  JOIN users du ON du.id = t.driver_id AND du.status = 'ACTIVE'
                  JOIN users pu ON pu.id = s.passenger_id AND pu.status = 'ACTIVE'
                 WHERE (CAST(:trip AS uuid) IS NULL OR t.id = CAST(:trip AS uuid))
                   AND (CAST(:route AS uuid) IS NULL OR s.id = CAST(:route AS uuid))
                   AND t.status = 'PUBLISHED' AND t.route IS NOT NULL
                   AND t.departure_at > now() AND t.departure_at < :until
                   AND s.active
                   AND s.passenger_id <> t.driver_id
                   AND s.seats <= t.seats_available
                   AND (NOT s.women_only OR t.women_only)
                   AND (s.vehicle_pref = 'ANY' OR s.vehicle_pref = t.vehicle_kind)
                   AND (NOT t.women_only OR EXISTS (
                         SELECT 1 FROM women_verifications w
                           JOIN user_profiles p ON p.user_id = w.user_id
                          WHERE w.user_id = s.passenger_id AND w.status = 'APPROVED' AND p.gender = 'FEMALE'))
                   AND NOT EXISTS (SELECT 1 FROM user_blocks b
                                    WHERE (b.blocker_id = t.driver_id AND b.blocked_id = s.passenger_id)
                                       OR (b.blocker_id = s.passenger_id AND b.blocked_id = t.driver_id))
                   AND NOT EXISTS (SELECT 1 FROM saved_route_matches m WHERE m.saved_route_id = s.id AND m.trip_id = t.id)
            ) m
            CROSS JOIN LATERAL (
                SELECT m.departure_at + make_interval(secs => m.pf *
                       COALESCE(m.route_duration_s::float8, m.route_distance_m / 11.0, 0)) AS pickup_at
            ) e
            CROSS JOIN LATERAL (SELECT e.pickup_at AT TIME ZONE m.timezone AS local_pickup) l
            WHERE m.pf < m.df
              AND (m.days_mask::int & (1 << (EXTRACT(ISODOW FROM l.local_pickup)::int - 1))) <> 0
              AND (EXTRACT(HOUR FROM l.local_pickup) * 60 + EXTRACT(MINUTE FROM l.local_pickup)) BETWEEN m.leave_from AND m.leave_until
            ORDER BY e.pickup_at
            LIMIT 200
            """;

    private final JdbcClient jdbc;

    public SavedRouteMatchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Pass a trip id (a trip was just published) or a route id (a route was just saved). */
    public List<Pair> pairs(UUID tripId, UUID routeId, int radiusM, Instant until) {
        return jdbc.sql(SQL)
                .param("trip", tripId == null ? null : tripId.toString())
                .param("route", routeId == null ? null : routeId.toString())
                .param("radius", radiusM)
                .param("until", Timestamp.from(until))
                .query((rs, i) -> new Pair(rs.getObject("route_id", UUID.class), rs.getObject("passenger_id", UUID.class),
                        rs.getObject("trip_id", UUID.class), rs.getTimestamp("pickup_at").toInstant()))
                .list();
    }

    /** Records that this pair was handled. False when another worker handled it first. */
    public boolean claim(UUID routeId, UUID tripId, String outcome) {
        return jdbc.sql("""
                        INSERT INTO saved_route_matches (saved_route_id, trip_id, outcome) VALUES (:r, :t, :o)
                        ON CONFLICT DO NOTHING
                        """)
                .param("r", routeId).param("t", tripId).param("o", outcome)
                .update() == 1;
    }

    public void setOutcome(UUID routeId, UUID tripId, String outcome, UUID bookingId) {
        jdbc.sql("UPDATE saved_route_matches SET outcome = :o, booking_id = :b WHERE saved_route_id = :r AND trip_id = :t")
                .param("o", outcome).param("b", bookingId).param("r", routeId).param("t", tripId)
                .update();
    }

    public int requestsSent(UUID routeId) {
        return jdbc.sql("SELECT count(*) FROM saved_route_matches WHERE saved_route_id = :r AND outcome = 'REQUESTED'")
                .param("r", routeId).query(Integer.class).single();
    }

    /** The passenger already has an active booking leaving within 3 hours of this time (same journey). */
    public boolean hasBookingAround(UUID passengerId, Instant at) {
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM bookings b JOIN trips t ON t.id = b.trip_id
                                        WHERE b.passenger_id = :p AND b.status IN ('PENDING', 'ACCEPTED')
                                          AND t.departure_at BETWEEN CAST(:a AS timestamptz) - INTERVAL '3 hours'
                                                              AND CAST(:a AS timestamptz) + INTERVAL '3 hours')
                        """)
                .param("p", passengerId).param("a", Timestamp.from(at))
                .query(Boolean.class).single();
    }
}
