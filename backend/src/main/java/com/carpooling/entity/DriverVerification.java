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
import java.time.LocalDate;
import java.util.UUID;

/** A user's driving-licence submission. One per user; resubmitting replaces it and resets it to PENDING. */
@Entity
@Table(name = "driver_verifications")
public class DriverVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(name = "licence_number", nullable = false, length = 32)
    private String licenceNumber;

    @Column(name = "licence_expiry", nullable = false)
    private LocalDate licenceExpiry;

    @Column(name = "document_key", nullable = false, length = 200)
    private String documentKey;

    @Column(name = "document_type", nullable = false, length = 64)
    private String documentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private VerificationStatus status = VerificationStatus.PENDING;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DriverVerification() {
    }

    public DriverVerification(UUID userId) {
        this.userId = userId;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getLicenceNumber() { return licenceNumber; }
    public void setLicenceNumber(String licenceNumber) { this.licenceNumber = licenceNumber; }
    public LocalDate getLicenceExpiry() { return licenceExpiry; }
    public void setLicenceExpiry(LocalDate licenceExpiry) { this.licenceExpiry = licenceExpiry; }
    public String getDocumentKey() { return documentKey; }
    public void setDocumentKey(String documentKey) { this.documentKey = documentKey; }
    public String getDocumentType() { return documentType; }
    public void setDocumentType(String documentType) { this.documentType = documentType; }
    public VerificationStatus getStatus() { return status; }
    public void setStatus(VerificationStatus status) { this.status = status; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public UUID getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(UUID reviewedBy) { this.reviewedBy = reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public boolean isApprovedAndValid(LocalDate today) {
        return status == VerificationStatus.APPROVED && !licenceExpiry.isBefore(today);
    }

    /** The licence covers cars (LMV). True for licences approved before bike pooling existed. */
    @Column(name = "covers_car", nullable = false)
    private boolean coversCar = true;

    /** Two-wheeler (MCWG) approval: NONE, PENDING, APPROVED or REJECTED. */
    @Column(name = "bike_status", nullable = false, length = 16)
    private String bikeStatus = "NONE";

    @Column(name = "bike_rejection_reason", length = 500)
    private String bikeRejectionReason;

    public boolean isCoversCar() { return coversCar; }
    public void setCoversCar(boolean v) { this.coversCar = v; }
    public String getBikeStatus() { return bikeStatus; }
    public void setBikeStatus(String v) { this.bikeStatus = v; }
    public String getBikeRejectionReason() { return bikeRejectionReason; }
    public void setBikeRejectionReason(String v) { this.bikeRejectionReason = v; }

    /** Can ride a bike on the platform: licence valid and two-wheelers approved. */
    public boolean bikeAllowed(LocalDate today) {
        return isApprovedAndValid(today) && "APPROVED".equals(bikeStatus);
    }

    /** Can drive a car on the platform. */
    public boolean carAllowed(LocalDate today) {
        return isApprovedAndValid(today) && coversCar;
    }
}
