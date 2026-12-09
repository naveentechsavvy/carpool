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

@Entity
@Table(name = "vehicle_documents")
public class VehicleDocument {

    public enum Type { REGISTRATION, INSURANCE, POLLUTION, PHOTO }

    /** Result of comparing the number plate in a vehicle photo with the registration number. */
    public enum PlateCheck { MATCHED, MISMATCH, NOT_CHECKED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 16)
    private Type documentType;

    @Column(name = "object_key", nullable = false, length = 200)
    private String objectKey;

    @Column(name = "content_type", nullable = false, length = 64)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    /** Plate text the app read from a PHOTO (null when it could not check). */
    @Column(name = "plate_read", length = 32)
    private String plateRead;

    @Enumerated(EnumType.STRING)
    @Column(name = "plate_check", length = 12)
    private PlateCheck plateCheck;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected VehicleDocument() {
    }

    public VehicleDocument(UUID vehicleId, Type documentType, String objectKey, String contentType, long sizeBytes) {
        this.vehicleId = vehicleId;
        this.documentType = documentType;
        this.objectKey = objectKey;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
    }

    public UUID getId() { return id; }
    public UUID getVehicleId() { return vehicleId; }
    public Type getDocumentType() { return documentType; }
    public String getObjectKey() { return objectKey; }
    public String getContentType() { return contentType; }
    public long getSizeBytes() { return sizeBytes; }
    public Instant getCreatedAt() { return createdAt; }
    public String getPlateRead() { return plateRead; }
    public PlateCheck getPlateCheck() { return plateCheck; }

    public void setPlateCheck(String plateRead, PlateCheck plateCheck) {
        this.plateRead = plateRead;
        this.plateCheck = plateCheck;
    }
}
