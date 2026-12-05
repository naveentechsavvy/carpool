package com.carpooling.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Chat list for one user: every booking they take part in, with its last message and unread count. */
@Repository
public class ChatQueryRepository {

    public record ConversationRow(UUID bookingId, UUID tripId, String bookingStatus, UUID passengerId, UUID driverId,
                                  Instant departureAt, String originAddress, String destinationAddress,
                                  String lastBody, Instant lastAt, long unread) {
    }

    private final JdbcClient jdbc;

    public ChatQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ConversationRow> conversations(UUID userId) {
        return jdbc.sql("""
                        SELECT b.id AS booking_id, b.trip_id, b.status, b.passenger_id, t.driver_id, t.departure_at,
                               t.origin_address, t.destination_address, lm.body AS last_body, lm.created_at AS last_at,
                               (SELECT count(*) FROM chat_messages m
                                 WHERE m.booking_id = b.id AND m.sender_id <> :me AND m.read_at IS NULL) AS unread
                          FROM bookings b
                          JOIN trips t ON t.id = b.trip_id
                          LEFT JOIN LATERAL (SELECT m.body, m.created_at FROM chat_messages m
                                              WHERE m.booking_id = b.id ORDER BY m.created_at DESC LIMIT 1) lm ON TRUE
                         WHERE (b.passenger_id = :me OR t.driver_id = :me)
                           AND b.status IN ('PENDING', 'ACCEPTED', 'COMPLETED')
                         ORDER BY COALESCE(lm.created_at, b.created_at) DESC
                         LIMIT 100
                        """)
                .param("me", userId)
                .query((rs, i) -> new ConversationRow(
                        rs.getObject("booking_id", UUID.class), rs.getObject("trip_id", UUID.class),
                        rs.getString("status"), rs.getObject("passenger_id", UUID.class),
                        rs.getObject("driver_id", UUID.class), toInstant(rs.getTimestamp("departure_at")),
                        rs.getString("origin_address"), rs.getString("destination_address"),
                        rs.getString("last_body"), toInstant(rs.getTimestamp("last_at")), rs.getLong("unread")))
                .list();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
