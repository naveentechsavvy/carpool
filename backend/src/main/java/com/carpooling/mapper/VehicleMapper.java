package com.carpooling.mapper;

import com.carpooling.dto.VehicleDtos;
import com.carpooling.entity.DriverVerification;
import com.carpooling.entity.Vehicle;
import com.carpooling.entity.VehicleDocument;
import com.carpooling.entity.VerificationStatus;

import java.util.List;

public final class VehicleMapper {

    private VehicleMapper() {
    }

    public static VehicleDtos.VehicleResponse toResponse(Vehicle v, List<VehicleDocument> docs) {
        return new VehicleDtos.VehicleResponse(v.getId(), v.getVehicleType(), v.getMake(), v.getModel(), v.getColor(),
                v.getManufactureYear(), v.getRegistrationNumber(), v.getSeatCapacity(), v.getPowerType(),
                v.getVerificationStatus(),
                v.getVerificationStatus() == VerificationStatus.APPROVED, v.getRejectionReason(), v.isActive(),
                docs.stream().map(d -> document(v, d)).toList(), v.getPhotoDueAt());
    }

    public static VehicleDtos.DocumentResponse document(Vehicle v, VehicleDocument d) {
        return new VehicleDtos.DocumentResponse(d.getId(), d.getDocumentType(), d.getContentType(), d.getSizeBytes(),
                d.getCreatedAt(), "/api/v1/vehicles/" + v.getId() + "/documents/" + d.getId() + "/content",
                d.getPlateRead(), d.getPlateCheck());
    }

    /** Shown on trips. The registration number is masked unless {@code showRegistration}. */
    public static VehicleDtos.VehicleSummary summary(Vehicle v, boolean showRegistration) {
        if (v == null) {
            return null;
        }
        return new VehicleDtos.VehicleSummary(v.getId(), v.getVehicleType(), v.getMake(), v.getModel(), v.getColor(),
                showRegistration ? v.getRegistrationNumber() : mask(v.getRegistrationNumber()), v.getSeatCapacity(),
                v.getPowerType(), v.getVerificationStatus() == VerificationStatus.APPROVED);
    }

    public static VehicleDtos.DriverVerificationResponse verification(DriverVerification d) {
        if (d == null) {
            return null;
        }
        return new VehicleDtos.DriverVerificationResponse(d.getId(), d.getLicenceNumber(), d.getLicenceExpiry(),
                d.getStatus(), d.getRejectionReason(), d.getUpdatedAt(), d.getReviewedAt(), d.isCoversCar(),
                d.getBikeStatus(), d.getBikeRejectionReason());
    }

    static String mask(String reg) {
        if (reg == null || reg.length() <= 4) {
            return reg;
        }
        return "*".repeat(reg.length() - 4) + reg.substring(reg.length() - 4);
    }
}
