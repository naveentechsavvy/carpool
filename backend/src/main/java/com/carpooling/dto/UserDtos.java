package com.carpooling.dto;

import com.carpooling.entity.UserProfile;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.validation.StrongPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class UserDtos {

    private UserDtos() {
    }

    /** The logged-in user's own full profile. */
    public record MeResponse(UUID id, String phone, String email, String role, String status, String fullName,
                             String photoUrl, String gender, LocalDate dateOfBirth, String bio,
                             BigDecimal ratingAvg, int ratingCount, Instant memberSince,
                             DriverStatus driver, WomenStatus women, boolean emailVerified,
                             // False until the user accepts the current Terms of Service and Privacy Policy.
                             boolean termsAccepted) {
    }

    /**
     * What the user still needs to publish trips. {@code canPublishTrips} is true only after an admin
     * has approved both the licence and at least one vehicle (when verification is required).
     */
    /**
     * {@code canPublishTrips}: can offer at least one kind of ride. {@code canDriveCar} / {@code canRideBike}:
     * licence approved for that kind AND an approved vehicle of that kind. {@code bikeLicenceStatus}: NONE,
     * PENDING, APPROVED or REJECTED (two-wheeler approval on the licence).
     */
    public record DriverStatus(VerificationStatus licenceStatus, String licenceRejectionReason,
                               boolean licenceVerified, boolean hasApprovedVehicle, boolean canPublishTrips,
                               boolean canDriveCar, boolean canRideBike, String bikeLicenceStatus,
                               String bikeLicenceRejectionReason) {
    }

    /**
     * Women-only section. {@code verified} is true only after an admin approved her ID.
     * {@code femalePassengersOnly}: her trips are offered to women only.
     */
    public record WomenStatus(VerificationStatus status, String rejectionReason, boolean verified,
                              boolean femalePassengersOnly) {
    }

    public record WomenPreferencesRequest(boolean femalePassengersOnly) {
    }

    public record UpdateProfileRequest(
            @NotBlank @Size(min = 2, max = 100) String fullName,
            @Email @Size(max = 254) String email,
            UserProfile.Gender gender,
            @Past LocalDate dateOfBirth,
            @Size(max = 500) String bio) {
    }

    public record ChangePasswordRequest(@NotBlank @Size(max = 200) String currentPassword,
                                        @StrongPassword String newPassword) {
    }

    public record DeactivateRequest(@NotBlank @Size(max = 200) String password) {
    }

    /** Permanent deletion: the password, plus the word DELETE typed by the user, so it can't happen by accident. */
    public record DeleteAccountRequest(@NotBlank @Size(max = 200) String password,
                                       @NotBlank @Size(max = 20) String confirm) {
    }

    /** Another user's public profile. Phone and email are never included. */
    public record PublicProfileResponse(UUID id, String fullName, String photoUrl, String bio,
                                        BigDecimal ratingAvg, int ratingCount, Instant memberSince,
                                        boolean verifiedDriver, long completedTripsAsDriver,
                                        long completedTripsAsPassenger) {
    }

    public record EmergencyContactRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank String phone,
            @Size(max = 50) String relationship) {
    }

    public record EmergencyContactResponse(UUID id, String name, String phone, String relationship) {
    }

    public record ReviewResponse(UUID id, UUID tripId, CommonDtos.UserSummary reviewer, int rating, String comment,
                                 Instant createdAt) {
    }
}
