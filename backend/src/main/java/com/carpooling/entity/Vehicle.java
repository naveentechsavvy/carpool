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

@Entity
@Table(name = "vehicles")
public class Vehicle {

    /** BIKE covers bikes and scooters: always 2 seats (the rider + 1 passenger). */
    /** BIKE is the two-wheeler type (bike or scooter); every other type is a four-wheeler. */
    public enum Type { HATCHBACK, SEDAN, SUV, MUV, VAN, OTHER, BIKE }

    /** How the vehicle is powered. FUEL covers petrol, diesel and CNG. */
    public enum PowerType { ELECTRIC, FUEL }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type", nullable = false, length = 16)
    private Type vehicleType;

    @Column(nullable = false, length = 50)
    private String make;

    @Column(nullable = false, length = 50)
    private String model;

    @Column(nullable = false, length = 30)
    private String color;

    @Column(name = "manufacture_year")
    private Short manufactureYear;

    @Column(name = "registration_number", nullable = false, unique = true, length = 16)
    private String registrationNumber;

    @Column(name = "seat_capacity", nullable = false)
    private short seatCapacity;

    @Enumerated(EnumType.STRING)
    @Column(name = "power_type", nullable = false, length = 10)
    private PowerType powerType = PowerType.FUEL;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 16)
    private VerificationStatus verificationStatus = VerificationStatus.PENDING;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    /** Approved without a photo: the photo must arrive by then, or the vehicle goes back to PENDING. */
    @Column(name = "photo_due_at")
    private Instant photoDueAt;

    @Column(nullable = false)
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Vehicle() {
    }

    public Vehicle(UUID ownerId) {
        this.ownerId = ownerId;
    }

    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public Type getVehicleType() { return vehicleType; }
    public void setVehicleType(Type vehicleType) { this.vehicleType = vehicleType; }
    public String getMake() { return make; }
    public void setMake(String make) { this.make = make; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public Short getManufactureYear() { return manufactureYear; }
    public void setManufactureYear(Short manufactureYear) { this.manufactureYear = manufactureYear; }
    public String getRegistrationNumber() { return registrationNumber; }
    public void setRegistrationNumber(String registrationNumber) { this.registrationNumber = registrationNumber; }
    public short getSeatCapacity() { return seatCapacity; }
    public void setSeatCapacity(short seatCapacity) { this.seatCapacity = seatCapacity; }
    public PowerType getPowerType() { return powerType; }
    public void setPowerType(PowerType powerType) { this.powerType = powerType; }
    public VerificationStatus getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(VerificationStatus verificationStatus) { this.verificationStatus = verificationStatus; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public UUID getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(UUID reviewedBy) { this.reviewedBy = reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Instant getPhotoDueAt() { return photoDueAt; }
    public void setPhotoDueAt(Instant photoDueAt) { this.photoDueAt = photoDueAt; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
