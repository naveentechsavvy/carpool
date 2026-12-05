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
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/** A passenger's "ride needed": from, to, a departure window (max 3 hours) and seats. */
@Entity
@Table(name = "ride_requests")
public class RideRequest {

    public enum Status { ACTIVE, MATCHED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "passenger_id", nullable = false)
    private UUID passengerId;

    @Column(name = "origin_address", nullable = false, length = 300)
    private String originAddress;
    @Column(name = "origin_lat", nullable = false)
    private double originLat;
    @Column(name = "origin_lng", nullable = false)
    private double originLng;

    @Column(name = "destination_address", nullable = false, length = 300)
    private String destinationAddress;
    @Column(name = "destination_lat", nullable = false)
    private double destinationLat;
    @Column(name = "destination_lng", nullable = false)
    private double destinationLng;

    @Column(name = "earliest_departure", nullable = false)
    private Instant earliestDeparture;
    @Column(name = "latest_departure", nullable = false)
    private Instant latestDeparture;

    @Column(nullable = false)
    private short seats;

    @Column(name = "women_only", nullable = false)
    private boolean womenOnly;

    @Column(length = 300)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.ACTIVE;

    @Column(name = "booking_id")
    private UUID bookingId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RideRequest() {
    }

    public RideRequest(UUID passengerId) {
        this.passengerId = passengerId;
    }

    /** Still looking for a ride: active and the window has not passed. */
    public boolean isOpen(Instant now) {
        return status == Status.ACTIVE && latestDeparture.isAfter(now);
    }

    public UUID getId() { return id; }
    public UUID getPassengerId() { return passengerId; }
    public String getOriginAddress() { return originAddress; }
    public void setOriginAddress(String v) { this.originAddress = v; }
    public double getOriginLat() { return originLat; }
    public void setOriginLat(double v) { this.originLat = v; }
    public double getOriginLng() { return originLng; }
    public void setOriginLng(double v) { this.originLng = v; }
    public String getDestinationAddress() { return destinationAddress; }
    public void setDestinationAddress(String v) { this.destinationAddress = v; }
    public double getDestinationLat() { return destinationLat; }
    public void setDestinationLat(double v) { this.destinationLat = v; }
    public double getDestinationLng() { return destinationLng; }
    public void setDestinationLng(double v) { this.destinationLng = v; }
    public Instant getEarliestDeparture() { return earliestDeparture; }
    public void setEarliestDeparture(Instant v) { this.earliestDeparture = v; }
    public Instant getLatestDeparture() { return latestDeparture; }
    public void setLatestDeparture(Instant v) { this.latestDeparture = v; }
    public short getSeats() { return seats; }
    public void setSeats(short v) { this.seats = v; }
    public boolean isWomenOnly() { return womenOnly; }
    public void setWomenOnly(boolean v) { this.womenOnly = v; }
    public String getNote() { return note; }
    public void setNote(String v) { this.note = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { this.status = v; }
    public UUID getBookingId() { return bookingId; }
    public void setBookingId(UUID v) { this.bookingId = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
