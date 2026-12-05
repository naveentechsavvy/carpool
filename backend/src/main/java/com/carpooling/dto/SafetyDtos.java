package com.carpooling.dto;

import com.carpooling.entity.Report;
import com.carpooling.entity.SosEvent;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SafetyDtos {

    private SafetyDtos() {
    }

    public record ReportRequest(@NotNull UUID reportedUserId, UUID tripId, @NotNull Report.Category category,
                                @NotBlank @Size(min = 10, max = 2000) String description) {
    }

    public record ReportResponse(UUID id, CommonDtos.UserSummary reporter, CommonDtos.UserSummary reportedUser,
                                 UUID tripId, Report.Category category, String description, Report.Status status,
                                 String adminNotes, Instant createdAt, Instant resolvedAt) {
    }

    public record BlockedUserResponse(CommonDtos.UserSummary user, Instant blockedAt) {
    }

    public record SosRequest(UUID tripId,
                             @DecimalMin("-90.0") @DecimalMax("90.0") Double lat,
                             @DecimalMin("-180.0") @DecimalMax("180.0") Double lng,
                             @Size(max = 500) String message) {
    }

    /**
     * The backend records the alert and notifies platform admins. It does NOT send SMS to contacts
     * (no SMS provider is configured); the app offers to call the emergency number and to message
     * the user's emergency contacts from the phone itself.
     */
    public record SosResponse(UUID sosId, String emergencyNumber, List<UserDtos.EmergencyContactResponse> contacts,
                              String shareText) {
    }

    public record SosEventResponse(UUID id, CommonDtos.UserSummary user, String userPhone, UUID tripId, Double lat,
                                   Double lng, String message, SosEvent.Status status, Instant createdAt,
                                   Instant resolvedAt) {
    }
}
