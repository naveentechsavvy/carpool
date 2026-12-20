package com.carpooling.dto;

import com.carpooling.entity.Report;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class AdminDtos {

    private AdminDtos() {
    }

    public record StatsResponse(long totalUsers, long activeUsers, long suspendedUsers, long newUsersLast7Days,
                                long verifiedDrivers, long pendingDriverVerifications, long pendingVehicleVerifications,
                                long upcomingPublishedTrips, long completedTrips, long cancelledTrips,
                                long pendingBookings, long acceptedBookings, long completedBookings,
                                BigDecimal totalPaidAmount, long openReports, long activeSosAlerts,
                                long pendingWomenVerifications, long openRideRequests) {
    }

    public record DailyPoint(LocalDate day, long newUsers, long tripsCreated, long bookingsCreated,
                             BigDecimal paidAmount) {
    }

    public record AnalyticsResponse(int days, List<DailyPoint> points) {
    }

    public record AdminUserResponse(UUID id, String phone, String email, String fullName, String role, String status,
                                    java.math.BigDecimal ratingAvg, int ratingCount, String driverLicenceStatus,
                                    Instant createdAt, Instant lastLoginAt) {
    }

    public record AdminUserDetailResponse(AdminUserResponse user, VehicleDtos.DriverVerificationResponse driverVerification,
                                          List<VehicleDtos.VehicleResponse> vehicles, long tripsAsDriver,
                                          long completedBookingsAsPassenger, long reportsAgainst,
                                          List<UserDtos.EmergencyContactResponse> emergencyContacts) {
    }

    public record AdminDriverVerificationResponse(UUID id, CommonDtos.UserSummary user, String phone,
                                                  String licenceNumber, LocalDate licenceExpiry, String status,
                                                  String rejectionReason, Instant submittedAt, Instant reviewedAt,
                                                  String documentUrl, boolean coversCar, String bikeStatus) {
    }

    public record AdminWomenVerificationResponse(UUID id, CommonDtos.UserSummary user, String phone, String gender,
                                                 String status, String rejectionReason, Instant submittedAt,
                                                 Instant reviewedAt, String documentUrl) {
    }

    /** {@code submittedAt}: last change by the owner; for a pending vehicle, how long it has waited for review. */
    public record AdminVehicleResponse(VehicleDtos.VehicleResponse vehicle, CommonDtos.UserSummary owner,
                                       Instant submittedAt) {
    }

    public record RejectRequest(@NotBlank @Size(max = 500) String reason) {
    }

    /** Optional message to the owner. Required when the vehicle has no photo yet. */
    public record ApproveRequest(@Size(max = 500) String message) {
    }

    public record SuspendRequest(@NotBlank @Size(max = 500) String reason) {
    }

    public record ReportUpdateRequest(@NotNull Report.Status status, @Size(max = 2000) String adminNotes) {
    }

    public record AdminBookingResponse(BookingDtos.BookingResponse booking, UUID driverId, String tripTitle,
                                       Instant departureAt) {
    }

    public record AdminPaymentResponse(PaymentDtos.PaymentResponse payment, CommonDtos.UserSummary payer) {
    }

    public record AuditLogResponse(Long id, UUID actorId, String actorName, String action, String targetType,
                                   String targetId, String details, Instant createdAt) {
    }
}
