package com.carpooling.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A driver's published journey. The PostGIS columns (origin, destination: generated from lat/lng;
 * route: written by TripRouteRepository) are not mapped here; spatial work happens in SQL.
 * {@code seatsAvailable} is only changed through atomic SQL updates in TripRepository.
 */
@Entity
@Table(name = "trips")
public class Trip {

    public enum Status { DRAFT, PUBLISHED, IN_PROGRESS, COMPLETED, CANCELLED }

    public enum RouteSource { OSRM, STRAIGHT_LINE }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "driver_id", nullable = false)
    private UUID driverId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    /** Set when the trip was created by a repeat-ride series. */
    @Column(name = "series_id")
    private UUID seriesId;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "route_source", length = 16, insertable = false, updatable = false)
    private RouteSource routeSource;
    @Column(name = "route_distance_m", insertable = false, updatable = false)
    private Integer routeDistanceM;
    @Column(name = "route_duration_s", insertable = false, updatable = false)
    private Integer routeDurationS;

    @Column(name = "departure_at", nullable = false)
    private Instant departureAt;

    @Column(name = "seats_total", nullable = false)
    private short seatsTotal;

    @Column(name = "seats_available", nullable = false)
    private short seatsAvailable;

    @Column(name = "price_per_seat", nullable = false, precision = 10, scale = 2)
    private BigDecimal pricePerSeat;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(length = 1000)
    private String description;

    @Column(name = "smoking_allowed", nullable = false)
    private boolean smokingAllowed;
    @Column(name = "pets_allowed", nullable = false)
    private boolean petsAllowed;
    @Column(name = "music_allowed", nullable = false)
    private boolean musicAllowed = true;
    @Column(name = "luggage_allowed", nullable = false)
    private boolean luggageAllowed = true;
    @Column(name = "women_only", nullable = false)
    private boolean womenOnly;

    /** CAR or BIKE, copied from the vehicle so searches can filter quickly. */
    @Column(name = "vehicle_kind", nullable = false, length = 8)
    private String vehicleKind = "CAR";

    /** Bike rides: the rider carries a spare helmet for the passenger. */
    @Column(name = "spare_helmet", nullable = false)
    private boolean spareHelmet;

    public String getVehicleKind() { return vehicleKind; }
    public void setVehicleKind(String v) { this.vehicleKind = v; }
    public boolean isBike() { return "BIKE".equals(vehicleKind); }
    public boolean isSpareHelmet() { return spareHelmet; }
    public void setSpareHelmet(boolean v) { this.spareHelmet = v; }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.PUBLISHED;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Trip() {
    }

    public Trip(UUID driverId) {
        this.driverId = driverId;
    }

    public UUID getId() { return id; }
    public UUID getDriverId() { return driverId; }
    public UUID getVehicleId() { return vehicleId; }
    public UUID getSeriesId() { return seriesId; }
    public void setSeriesId(UUID seriesId) { this.seriesId = seriesId; }
    public void setVehicleId(UUID vehicleId) { this.vehicleId = vehicleId; }
    public String getOriginAddress() { return originAddress; }
    public void setOriginAddress(String originAddress) { this.originAddress = originAddress; }
    public double getOriginLat() { return originLat; }
    public void setOriginLat(double originLat) { this.originLat = originLat; }
    public double getOriginLng() { return originLng; }
    public void setOriginLng(double originLng) { this.originLng = originLng; }
    public String getDestinationAddress() { return destinationAddress; }
    public void setDestinationAddress(String destinationAddress) { this.destinationAddress = destinationAddress; }
    public double getDestinationLat() { return destinationLat; }
    public void setDestinationLat(double destinationLat) { this.destinationLat = destinationLat; }
    public double getDestinationLng() { return destinationLng; }
    public void setDestinationLng(double destinationLng) { this.destinationLng = destinationLng; }
    public RouteSource getRouteSource() { return routeSource; }
    public Integer getRouteDistanceM() { return routeDistanceM; }
    public Integer getRouteDurationS() { return routeDurationS; }
    public Instant getDepartureAt() { return departureAt; }
    public void setDepartureAt(Instant departureAt) { this.departureAt = departureAt; }
    public short getSeatsTotal() { return seatsTotal; }
    public void setSeatsTotal(short seatsTotal) { this.seatsTotal = seatsTotal; }
    public short getSeatsAvailable() { return seatsAvailable; }
    public void setSeatsAvailable(short seatsAvailable) { this.seatsAvailable = seatsAvailable; }
    public BigDecimal getPricePerSeat() { return pricePerSeat; }
    public void setPricePerSeat(BigDecimal pricePerSeat) { this.pricePerSeat = pricePerSeat; }
    public String getCurrency() { return currency; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isSmokingAllowed() { return smokingAllowed; }
    public void setSmokingAllowed(boolean smokingAllowed) { this.smokingAllowed = smokingAllowed; }
    public boolean isPetsAllowed() { return petsAllowed; }
    public void setPetsAllowed(boolean petsAllowed) { this.petsAllowed = petsAllowed; }
    public boolean isMusicAllowed() { return musicAllowed; }
    public void setMusicAllowed(boolean musicAllowed) { this.musicAllowed = musicAllowed; }
    public boolean isLuggageAllowed() { return luggageAllowed; }
    public void setLuggageAllowed(boolean luggageAllowed) { this.luggageAllowed = luggageAllowed; }
    public boolean isWomenOnly() { return womenOnly; }
    public void setWomenOnly(boolean womenOnly) { this.womenOnly = womenOnly; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }
    public Instant getReminderSentAt() { return reminderSentAt; }
    public void setReminderSentAt(Instant reminderSentAt) { this.reminderSentAt = reminderSentAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public int seatsBooked() {
        return seatsTotal - seatsAvailable;
    }
}
