package com.carpooling.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

/** A passenger's regular journey, e.g. "Vaniyambadi to Bengaluru, Mon-Fri, leaving 7:30-9:00". */
@Entity
@Table(name = "saved_routes")
public class SavedRoute {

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

    @Column(name = "days_mask", nullable = false)
    private short daysMask;

    /** Local time window as minutes after midnight (plain numbers, so no time-zone shifts). */
    @Column(name = "leave_from", nullable = false)
    private short leaveFrom;

    @Column(name = "leave_until", nullable = false)
    private short leaveUntil;

    @Column(nullable = false, length = 40)
    private String timezone = "Asia/Kolkata";

    @Column(nullable = false)
    private short seats;

    @Column(name = "women_only", nullable = false)
    private boolean womenOnly;

    @Column(name = "auto_request", nullable = false)
    private boolean autoRequest = true;

    @Column(nullable = false)
    private boolean active = true;

    /** Shared by a route and its return trip ("I also travel back"); null for a one-way route. */
    @Column(name = "pair_id")
    private UUID pairId;

    /** ANY, CAR or BIKE: which rides this route asks for. */
    @Column(name = "vehicle_pref", nullable = false, length = 8)
    private String vehiclePref = "ANY";

    public String getVehiclePref() { return vehiclePref; }
    public void setVehiclePref(String v) { this.vehiclePref = v; }

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SavedRoute() {
    }

    public SavedRoute(UUID passengerId) {
        this.passengerId = passengerId;
    }

    public UUID getId() { return id; }
    public UUID getPairId() { return pairId; }
    public void setPairId(UUID v) { this.pairId = v; }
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
    public short getDaysMask() { return daysMask; }
    public void setDaysMask(short v) { this.daysMask = v; }
    public LocalTime getLeaveFrom() { return LocalTime.ofSecondOfDay(leaveFrom * 60L); }
    public void setLeaveFrom(LocalTime v) { this.leaveFrom = (short) (v.getHour() * 60 + v.getMinute()); }
    public LocalTime getLeaveUntil() { return LocalTime.ofSecondOfDay(leaveUntil * 60L); }
    public void setLeaveUntil(LocalTime v) { this.leaveUntil = (short) (v.getHour() * 60 + v.getMinute()); }
    public String getTimezone() { return timezone; }
    public void setTimezone(String v) { this.timezone = v; }
    public short getSeats() { return seats; }
    public void setSeats(short v) { this.seats = v; }
    public boolean isWomenOnly() { return womenOnly; }
    public void setWomenOnly(boolean v) { this.womenOnly = v; }
    public boolean isAutoRequest() { return autoRequest; }
    public void setAutoRequest(boolean v) { this.autoRequest = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
    public Instant getCreatedAt() { return createdAt; }
}
