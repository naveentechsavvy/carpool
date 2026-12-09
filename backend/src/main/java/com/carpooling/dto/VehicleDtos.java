package com.carpooling.dto;

import com.carpooling.entity.Vehicle;
import com.carpooling.entity.VehicleDocument;
import com.carpooling.entity.VerificationStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class VehicleDtos {

    private VehicleDtos() {
    }

    public record VehicleRequest(
            @NotNull Vehicle.Type vehicleType,
            @NotBlank @Size(max = 50) String make,
            @NotBlank @Size(max = 50) String model,
            @NotBlank @Size(max = 30) String color,
            @Min(1980) @Max(2100) Short manufactureYear,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9 -]{4,16}$", message = "Enter a valid registration number")
            String registrationNumber,
            @NotNull @Min(2) @Max(12) Short seatCapacity,
            /** ELECTRIC or FUEL; FUEL when left out. */
            Vehicle.PowerType powerType) {
    }

    /** plateRead/plateCheck are only set for PHOTO documents. */
    public record DocumentResponse(UUID id, VehicleDocument.Type documentType, String contentType, long sizeBytes,
                                   Instant uploadedAt, String contentUrl, String plateRead,
                                   VehicleDocument.PlateCheck plateCheck) {
    }

    public record VehicleResponse(UUID id, Vehicle.Type vehicleType, String make, String model, String color,
                                  Short manufactureYear, String registrationNumber, short seatCapacity,
                                  Vehicle.PowerType powerType, VerificationStatus verificationStatus, boolean verified, String rejectionReason,
                                  boolean active, List<DocumentResponse> documents,
                                  /** Approved without a photo: the photo is due by then. Null otherwise. */
                                  java.time.Instant photoDueAt) {
    }

    /** Vehicle as shown to passengers. Full registration number only for confirmed passengers. */
    public record VehicleSummary(UUID id, Vehicle.Type vehicleType, String make, String model, String color,
                                 String registrationNumber, short seatCapacity, Vehicle.PowerType powerType,
                                 boolean verified) {
    }

    public record DriverVerificationResponse(UUID id, String licenceNumber, LocalDate licenceExpiry,
                                             VerificationStatus status, String rejectionReason, Instant submittedAt,
                                             Instant reviewedAt, boolean coversCar, String bikeStatus,
                                             String bikeRejectionReason) {
    }
}
