package com.carpooling.controller.admin;

import com.carpooling.dto.AdminDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.SafetyDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.Payment;
import com.carpooling.entity.Report;
import com.carpooling.entity.SosEvent;
import com.carpooling.entity.Trip;
import com.carpooling.entity.User;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.integration.StorageService;
import com.carpooling.security.CurrentUserId;
import com.carpooling.service.AdminDashboardService;
import com.carpooling.service.AdminService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Admin dashboard API. Protected twice: the security filter chain requires ROLE_ADMIN for
 * /api/v1/admin/**, and this class is annotated with @PreAuthorize as well.
 */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminController {

    private final AdminService admin;
    private final AdminDashboardService dashboard;
    private final com.carpooling.service.AdminWomenService womenAdmin;
    private final com.carpooling.service.AccountDeletionService accountDeletion;

    public AdminController(AdminService admin, AdminDashboardService dashboard,
                           com.carpooling.service.AdminWomenService womenAdmin,
                           com.carpooling.service.AccountDeletionService accountDeletion) {
        this.admin = admin;
        this.dashboard = dashboard;
        this.womenAdmin = womenAdmin;
        this.accountDeletion = accountDeletion;
    }

    // ---- dashboard

    @GetMapping("/stats")
    public AdminDtos.StatsResponse stats() {
        return dashboard.stats();
    }

    @GetMapping("/analytics")
    public AdminDtos.AnalyticsResponse analytics(@RequestParam(defaultValue = "30") @Min(1) @Max(90) int days) {
        return dashboard.analytics(days);
    }

    @GetMapping("/activity")
    public CommonDtos.PageResponse<AdminDtos.AuditLogResponse> activity(@RequestParam(defaultValue = "0") @Min(0) int page,
                                                                       @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return dashboard.activity(page, size);
    }

    // ---- users

    @GetMapping("/users")
    public CommonDtos.PageResponse<AdminDtos.AdminUserResponse> users(@RequestParam(required = false) String q,
                                                                     @RequestParam(required = false) User.Status status,
                                                                     @RequestParam(required = false) User.Role role,
                                                                     @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                     @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return admin.users(q, status, role, page, size);
    }

    @GetMapping("/users/{userId}")
    public AdminDtos.AdminUserDetailResponse user(@PathVariable UUID userId) {
        return admin.user(userId);
    }

    @PostMapping("/users/{userId}/suspend")
    public CommonDtos.MessageResponse suspend(@CurrentUserId UUID me, @PathVariable UUID userId,
                                              @Valid @RequestBody AdminDtos.SuspendRequest req) {
        admin.suspend(me, userId, req.reason());
        return new CommonDtos.MessageResponse("User suspended");
    }

    /** Erases the person's data and frees the phone number; past rides and payments stay as "Deleted user". */
    @PostMapping("/users/{userId}/delete")
    public CommonDtos.MessageResponse delete(@CurrentUserId UUID me, @PathVariable UUID userId,
                                             @Valid @RequestBody AdminDtos.SuspendRequest req) {
        accountDeletion.deleteByAdmin(me, userId, req.reason());
        return new CommonDtos.MessageResponse("User deleted");
    }

    @PostMapping("/users/{userId}/activate")
    public CommonDtos.MessageResponse activate(@CurrentUserId UUID me, @PathVariable UUID userId) {
        admin.activate(me, userId);
        return new CommonDtos.MessageResponse("User activated");
    }

    // ---- driver licence verification

    @GetMapping("/driver-verifications")
    public CommonDtos.PageResponse<AdminDtos.AdminDriverVerificationResponse> driverVerifications(
            @RequestParam(required = false) VerificationStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return admin.driverVerifications(status, page, size);
    }

    @GetMapping("/driver-verifications/{id}/document")
    public ResponseEntity<byte[]> driverDocument(@PathVariable UUID id) {
        return file(admin.driverDocument(id));
    }

    @PostMapping("/driver-verifications/{id}/approve")
    public CommonDtos.MessageResponse approveDriver(@CurrentUserId UUID me, @PathVariable UUID id) {
        admin.reviewDriver(me, id, true, null);
        return new CommonDtos.MessageResponse("Driver licence approved");
    }

    @PostMapping("/driver-verifications/{id}/reject")
    public CommonDtos.MessageResponse rejectDriver(@CurrentUserId UUID me, @PathVariable UUID id,
                                                   @Valid @RequestBody AdminDtos.RejectRequest req) {
        admin.reviewDriver(me, id, false, req.reason());
        return new CommonDtos.MessageResponse("Driver licence rejected");
    }

    /** Removes a wrongly uploaded licence and asks the user, with the reason, to upload it again. */
    @PostMapping("/driver-verifications/{id}/remove")
    public CommonDtos.MessageResponse removeDriverLicence(@CurrentUserId UUID me, @PathVariable UUID id,
                                                         @Valid @RequestBody AdminDtos.RejectRequest req) {
        admin.removeDriverLicence(me, id, req.reason());
        return new CommonDtos.MessageResponse("Licence removed and the user was asked to upload it again");
    }

    @PostMapping("/driver-verifications/{id}/bike/approve")
    public CommonDtos.MessageResponse approveBike(@CurrentUserId UUID me, @PathVariable UUID id) {
        admin.reviewBike(me, id, true, null);
        return new CommonDtos.MessageResponse("Bike riding approved");
    }

    @PostMapping("/driver-verifications/{id}/bike/reject")
    public CommonDtos.MessageResponse rejectBike(@CurrentUserId UUID me, @PathVariable UUID id,
                                                 @Valid @RequestBody AdminDtos.RejectRequest req) {
        admin.reviewBike(me, id, false, req.reason());
        return new CommonDtos.MessageResponse("Bike riding not approved");
    }

    // ---- women-only section verification

    @GetMapping("/women-verifications")
    public CommonDtos.PageResponse<AdminDtos.AdminWomenVerificationResponse> womenVerifications(
            @RequestParam(required = false) VerificationStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return womenAdmin.list(status, page, size);
    }

    @GetMapping("/women-verifications/{id}/document")
    public ResponseEntity<byte[]> womenDocument(@PathVariable UUID id) {
        return file(womenAdmin.document(id));
    }

    @PostMapping("/women-verifications/{id}/approve")
    public CommonDtos.MessageResponse approveWoman(@CurrentUserId UUID me, @PathVariable UUID id) {
        womenAdmin.review(me, id, true, null);
        return new CommonDtos.MessageResponse("Verified for the women-only section");
    }

    @PostMapping("/women-verifications/{id}/reject")
    public CommonDtos.MessageResponse rejectWoman(@CurrentUserId UUID me, @PathVariable UUID id,
                                                  @Valid @RequestBody AdminDtos.RejectRequest req) {
        womenAdmin.review(me, id, false, req.reason());
        return new CommonDtos.MessageResponse("Women-only verification rejected");
    }

    // ---- vehicles (documents are served by /api/v1/vehicles/{id}/documents/{docId}/content for admins too)

    @GetMapping("/vehicles")
    public CommonDtos.PageResponse<AdminDtos.AdminVehicleResponse> vehicles(@RequestParam(required = false) VerificationStatus status,
                                                                           @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return admin.vehicles(status, page, size);
    }

    @PostMapping("/vehicles/{vehicleId}/approve")
    public CommonDtos.MessageResponse approveVehicle(@CurrentUserId UUID me, @PathVariable UUID vehicleId,
                                                     @Valid @RequestBody(required = false) AdminDtos.ApproveRequest req) {
        admin.reviewVehicle(me, vehicleId, true, req == null ? null : req.message());
        return new CommonDtos.MessageResponse("Vehicle approved");
    }

    @PostMapping("/vehicles/{vehicleId}/reject")
    public CommonDtos.MessageResponse rejectVehicle(@CurrentUserId UUID me, @PathVariable UUID vehicleId,
                                                    @Valid @RequestBody AdminDtos.RejectRequest req) {
        admin.reviewVehicle(me, vehicleId, false, req.reason());
        return new CommonDtos.MessageResponse("Vehicle rejected");
    }

    /** Removes a wrongly uploaded document and asks the owner, with the reason, to upload it again. */
    @PostMapping("/vehicles/{vehicleId}/documents/{documentId}/remove")
    public CommonDtos.MessageResponse removeVehicleDocument(@CurrentUserId UUID me, @PathVariable UUID vehicleId,
                                                            @PathVariable UUID documentId,
                                                            @Valid @RequestBody AdminDtos.RejectRequest req) {
        admin.removeVehicleDocument(me, vehicleId, documentId, req.reason());
        return new CommonDtos.MessageResponse("Document removed and the driver was asked to upload it again");
    }

    // ---- trips & bookings

    @GetMapping("/trips")
    public CommonDtos.PageResponse<TripDtos.TripResponse> trips(@RequestParam(required = false) Trip.Status status,
                                                               @RequestParam(defaultValue = "0") @Min(0) int page,
                                                               @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return admin.trips(status, page, size);
    }

    @GetMapping("/trips/{tripId}")
    public TripDtos.TripResponse trip(@PathVariable UUID tripId) {
        return admin.trip(tripId);
    }

    @PostMapping("/trips/{tripId}/cancel")
    public CommonDtos.MessageResponse cancelTrip(@CurrentUserId UUID me, @PathVariable UUID tripId,
                                                 @Valid @RequestBody AdminDtos.RejectRequest req) {
        admin.cancelTrip(me, tripId, req.reason());
        return new CommonDtos.MessageResponse("Trip cancelled");
    }

    @GetMapping("/bookings")
    public CommonDtos.PageResponse<AdminDtos.AdminBookingResponse> bookings(@RequestParam(required = false) Booking.Status status,
                                                                           @RequestParam(required = false) UUID tripId,
                                                                           @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return admin.bookings(status, tripId, page, size);
    }

    // ---- reports

    @GetMapping("/reports")
    public CommonDtos.PageResponse<SafetyDtos.ReportResponse> reports(@RequestParam(required = false) Report.Status status,
                                                                     @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                     @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return admin.reports(status, page, size);
    }

    @PatchMapping("/reports/{reportId}")
    public SafetyDtos.ReportResponse updateReport(@CurrentUserId UUID me, @PathVariable UUID reportId,
                                                  @Valid @RequestBody AdminDtos.ReportUpdateRequest req) {
        return admin.updateReport(me, reportId, req);
    }

    // ---- payments

    @GetMapping("/payments")
    public CommonDtos.PageResponse<AdminDtos.AdminPaymentResponse> payments(@RequestParam(required = false) Payment.Status status,
                                                                           @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return admin.payments(status, page, size);
    }

    @PostMapping("/payments/{paymentId}/retry-refund")
    public CommonDtos.MessageResponse retryRefund(@CurrentUserId UUID me, @PathVariable UUID paymentId) {
        admin.retryRefund(me, paymentId);
        return new CommonDtos.MessageResponse("Refund retry started");
    }

    // ---- SOS

    @GetMapping("/sos")
    public CommonDtos.PageResponse<SafetyDtos.SosEventResponse> sos(@RequestParam(required = false) SosEvent.Status status,
                                                                   @RequestParam(defaultValue = "0") @Min(0) int page,
                                                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return admin.sosEvents(status, page, size);
    }

    @PostMapping("/sos/{sosId}/resolve")
    public CommonDtos.MessageResponse resolveSos(@CurrentUserId UUID me, @PathVariable UUID sosId) {
        admin.resolveSos(me, sosId);
        return new CommonDtos.MessageResponse("SOS alert resolved");
    }

    private static ResponseEntity<byte[]> file(StorageService.FileContent f) {
        return ResponseEntity.ok()
                .contentType(f.contentType() == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(f.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Disposition", "inline")
                .body(f.bytes());
    }
}
