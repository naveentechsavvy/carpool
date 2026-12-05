package com.carpooling.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/** A driver inviting a passenger's ride request onto one of their trips. */
@Entity
@Table(name = "trip_invites")
public class TripInvite {

    public enum Status { PENDING, ACCEPTED, DECLINED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(name = "ride_request_id", nullable = false)
    private UUID rideRequestId;

    @Column(name = "driver_id", nullable = false)
    private UUID driverId;

    @Column(name = "passenger_id", nullable = false)
    private UUID passengerId;

    @Column(length = 300)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.PENDING;

    @Column(name = "booking_id")
    private UUID bookingId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    protected TripInvite() {
    }

    public TripInvite(UUID tripId, UUID rideRequestId, UUID driverId, UUID passengerId) {
        this.tripId = tripId;
        this.rideRequestId = rideRequestId;
        this.driverId = driverId;
        this.passengerId = passengerId;
    }

    public UUID getId() { return id; }
    public UUID getTripId() { return tripId; }
    public UUID getRideRequestId() { return rideRequestId; }
    public UUID getDriverId() { return driverId; }
    public UUID getPassengerId() { return passengerId; }
    public String getMessage() { return message; }
    public void setMessage(String v) { this.message = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { this.status = v; }
    public UUID getBookingId() { return bookingId; }
    public void setBookingId(UUID v) { this.bookingId = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getRespondedAt() { return respondedAt; }
    public void setRespondedAt(Instant v) { this.respondedAt = v; }
}
