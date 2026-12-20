package com.carpooling.service;

import com.carpooling.dto.AdminDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.PaymentDtos;
import com.carpooling.dto.SafetyDtos;
import com.carpooling.dto.TripDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.DriverVerification;
import com.carpooling.entity.Payment;
import com.carpooling.entity.Report;
import com.carpooling.entity.SosEvent;
import com.carpooling.entity.Trip;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.entity.Vehicle;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.StorageService;
import com.carpooling.mapper.BookingMapper;
import com.carpooling.mapper.TripMapper;
import com.carpooling.mapper.UserMapper;
import com.carpooling.mapper.VehicleMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.DriverVerificationRepository;
import com.carpooling.repository.EmergencyContactRepository;
import com.carpooling.repository.PaymentRepository;
import com.carpooling.repository.RefreshTokenRepository;
import com.carpooling.repository.ReportRepository;
import com.carpooling.repository.SosEventRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.repository.VehicleDocumentRepository;
import com.carpooling.repository.VehicleRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Admin moderation: users, driver/vehicle verification, trips, bookings, reports, payments, SOS.
 * Every state-changing action is written to the audit log.
 */
@Service
public class AdminService {

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final RefreshTokenRepository refreshTokens;
    private final DriverVerificationRepository driverVerifications;
    private final VehicleRepository vehicles;
    private final VehicleDocumentRepository vehicleDocuments;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final ReportRepository reports;
    private final SosEventRepository sos;
    private final EmergencyContactRepository emergencyContacts;
    private final StorageService storage;
    private final TripService tripService;
    private final PaymentService paymentService;
    private final SafetyService safetyService;
    private final NotificationService notifications;
    private final AuditService audit;
    private final UserMapper userMapper;
    private final TripMapper tripMapper;
    private final BookingMapper bookingMapper;

    public AdminService(UserRepository users, UserProfileRepository profiles, RefreshTokenRepository refreshTokens,
                        DriverVerificationRepository driverVerifications, VehicleRepository vehicles,
                        VehicleDocumentRepository vehicleDocuments, TripRepository trips, BookingRepository bookings,
                        PaymentRepository payments, ReportRepository reports, SosEventRepository sos,
                        EmergencyContactRepository emergencyContacts, StorageService storage, TripService tripService,
                        PaymentService paymentService, SafetyService safetyService, NotificationService notifications,
                        AuditService audit, UserMapper userMapper, TripMapper tripMapper, BookingMapper bookingMapper) {
        this.users = users;
        this.profiles = profiles;
        this.refreshTokens = refreshTokens;
        this.driverVerifications = driverVerifications;
        this.vehicles = vehicles;
        this.vehicleDocuments = vehicleDocuments;
        this.trips = trips;
        this.bookings = bookings;
        this.payments = payments;
        this.reports = reports;
        this.sos = sos;
        this.emergencyContacts = emergencyContacts;
        this.storage = storage;
        this.tripService = tripService;
        this.paymentService = paymentService;
        this.safetyService = safetyService;
        this.notifications = notifications;
        this.audit = audit;
        this.userMapper = userMapper;
        this.tripMapper = tripMapper;
        this.bookingMapper = bookingMapper;
    }

    // ------------------------------------------------------------------ users

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<AdminDtos.AdminUserResponse> users(String q, User.Status status, User.Role role,
                                                                      int page, int size) {
        Page<User> result = users.search(q == null ? "" : q.trim(), status, role, PageRequest.of(page, size));
        List<UUID> ids = result.getContent().stream().map(User::getId).toList();
        Map<UUID, UserProfile> profileById = profiles.findByUserIdIn(ids).stream()
                .collect(Collectors.toMap(UserProfile::getUserId, Function.identity()));
        Map<UUID, DriverVerification> dvById = driverVerifications.findByUserIdIn(ids).stream()
                .collect(Collectors.toMap(DriverVerification::getUserId, Function.identity()));
        return CommonDtos.PageResponse.of(result, u -> adminUser(u, profileById.get(u.getId()), dvById.get(u.getId())));
    }

    @Transactional(readOnly = true)
    public AdminDtos.AdminUserDetailResponse user(UUID userId) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        DriverVerification dv = driverVerifications.findByUserId(userId).orElse(null);
        UserProfile p = profiles.findById(userId).orElse(null);
        return new AdminDtos.AdminUserDetailResponse(adminUser(u, p, dv), VehicleMapper.verification(dv),
                vehicles.findByOwnerIdOrderByCreatedAtDesc(userId).stream()
                        .map(v -> VehicleMapper.toResponse(v, vehicleDocuments.findByVehicleIdOrderByCreatedAtDesc(v.getId())))
                        .toList(),
                trips.findByDriverIdOrderByDepartureAtDesc(userId, PageRequest.of(0, 1)).getTotalElements(),
                bookings.countByPassengerIdAndStatus(userId, Booking.Status.COMPLETED),
                reports.countByReportedUserId(userId),
                emergencyContacts.findForUser(userId).stream().map(UserMapper::contact).toList());
    }

    @Transactional
    public void suspend(UUID adminId, UUID userId, String reason) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (u.getId().equals(adminId) || u.isAdmin()) {
            throw ApiException.badRequest("CANNOT_SUSPEND_ADMIN", "Admin accounts can't be suspended here");
        }
        if (u.getStatus() == User.Status.DELETED) {
            throw ApiException.conflict("ALREADY_DELETED", "This account is deleted");
        }
        u.setStatus(User.Status.SUSPENDED);
        refreshTokens.revokeAllForUser(userId, Instant.now());
        audit.record(adminId, "USER_SUSPENDED", "USER", userId, reason);
    }

    @Transactional
    public void activate(UUID adminId, UUID userId) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (u.getStatus() == User.Status.DELETED) {
            throw ApiException.conflict("ALREADY_DELETED", "This account is deleted");
        }
        u.setStatus(User.Status.ACTIVE);
        audit.record(adminId, "USER_ACTIVATED", "USER", userId, null);
        notifications.notify(userId, NotificationService.ACCOUNT_UPDATE, "Account active",
                "Your account is active again.", Map.of());
    }

    private AdminDtos.AdminUserResponse adminUser(User u, UserProfile p, DriverVerification dv) {
        return new AdminDtos.AdminUserResponse(u.getId(), u.getPhone(), u.getEmail(),
                p == null ? null : p.getFullName(), u.getRole().name(), u.getStatus().name(),
                p == null ? java.math.BigDecimal.ZERO : p.getRatingAvg(), p == null ? 0 : p.getRatingCount(),
                dv == null ? null : dv.getStatus().name(), u.getCreatedAt(), u.getLastLoginAt());
    }

    // ------------------------------------------------------------------ driver licences

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<AdminDtos.AdminDriverVerificationResponse> driverVerifications(
            VerificationStatus status, int page, int size) {
        Page<DriverVerification> result = driverVerifications.adminList(status, PageRequest.of(page, size));
        List<UUID> ids = result.getContent().stream().map(DriverVerification::getUserId).toList();
        Map<UUID, CommonDtos.UserSummary> s = userMapper.summaries(ids);
        Map<UUID, String> phones = users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, User::getPhone));
        return CommonDtos.PageResponse.of(result, d -> new AdminDtos.AdminDriverVerificationResponse(d.getId(),
                s.get(d.getUserId()), phones.get(d.getUserId()), d.getLicenceNumber(), d.getLicenceExpiry(),
                d.getStatus().name(), d.getRejectionReason(), d.getUpdatedAt(), d.getReviewedAt(),
                "/api/v1/admin/driver-verifications/" + d.getId() + "/document", d.isCoversCar(), d.getBikeStatus()));
    }

    @Transactional(readOnly = true)
    public StorageService.FileContent driverDocument(UUID verificationId) {
        DriverVerification d = driverVerifications.findById(verificationId)
                .orElseThrow(() -> ApiException.notFound("Driver verification"));
        return storage.read(d.getDocumentKey());
    }

    @Transactional
    public void reviewDriver(UUID adminId, UUID verificationId, boolean approve, String reason) {
        DriverVerification d = driverVerifications.findById(verificationId)
                .orElseThrow(() -> ApiException.notFound("Driver verification"));
        if (approve && d.getLicenceExpiry().isBefore(java.time.LocalDate.now())) {
            throw ApiException.conflict("LICENCE_EXPIRED", "This licence has expired and can't be approved");
        }
        d.setStatus(approve ? VerificationStatus.APPROVED : VerificationStatus.REJECTED);
        d.setRejectionReason(approve ? null : reason);
        // Approving the licence approves what the driver declared it covers (the admin checked the photo).
        if ("PENDING".equals(d.getBikeStatus())) {
            d.setBikeStatus(approve ? "APPROVED" : "REJECTED");
            d.setBikeRejectionReason(approve ? null : reason);
        }
        d.setReviewedBy(adminId);
        d.setReviewedAt(Instant.now());
        audit.record(adminId, approve ? "DRIVER_APPROVED" : "DRIVER_REJECTED", "DRIVER_VERIFICATION", verificationId, reason);
        notifications.notify(d.getUserId(), NotificationService.VERIFICATION_UPDATE,
                approve ? "Driving licence verified" : "Driving licence not approved",
                approve ? "Your driving licence has been verified." : "Your licence was not approved: " + reason,
                Map.of("kind", "DRIVER"));
    }

    /** Two-wheeler (bike) approval on its own, for a driver whose licence is already approved for cars. */
    @Transactional
    public void reviewBike(UUID adminId, UUID verificationId, boolean approve, String reason) {
        DriverVerification d = driverVerifications.findById(verificationId)
                .orElseThrow(() -> ApiException.notFound("Driver verification"));
        if (!"PENDING".equals(d.getBikeStatus())) {
            throw ApiException.conflict("NOT_PENDING", "There is no bike approval waiting for this licence");
        }
        d.setBikeStatus(approve ? "APPROVED" : "REJECTED");
        d.setBikeRejectionReason(approve ? null : reason);
        audit.record(adminId, approve ? "BIKE_LICENCE_APPROVED" : "BIKE_LICENCE_REJECTED", "DRIVER_VERIFICATION",
                verificationId, reason);
        notifications.notify(d.getUserId(), NotificationService.VERIFICATION_UPDATE,
                approve ? "Bike riding approved" : "Bike riding not approved",
                approve ? "Your licence is approved for bikes. You can now offer bike rides."
                        : "Bikes were not approved on your licence: " + reason,
                Map.of("kind", "DRIVER"));
    }

    /**
     * Removes a wrongly uploaded licence (for example someone else's, or a photo of the wrong thing) and asks
     * the user, with the reason, to upload it again. The user is no longer a verified driver until a new
     * licence is submitted and approved.
     */
    @Transactional
    public void removeDriverLicence(UUID adminId, UUID verificationId, String reason) {
        DriverVerification d = driverVerifications.findById(verificationId)
                .orElseThrow(() -> ApiException.notFound("Driver verification"));
        String key = d.getDocumentKey();
        driverVerifications.delete(d);
        audit.record(adminId, "DRIVER_LICENCE_REMOVED", "DRIVER_VERIFICATION", verificationId,
                d.getLicenceNumber() + ": " + reason);
        notifications.notify(d.getUserId(), NotificationService.VERIFICATION_UPDATE,
                "Please upload your driving licence again", reason, Map.of("kind", "DRIVER"));
        // The file goes only after the database change has committed, so a rollback never loses it.
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        storage.deleteQuietly(key);
                    }
                });
    }

    // ------------------------------------------------------------------ vehicles

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<AdminDtos.AdminVehicleResponse> vehicles(VerificationStatus status, int page, int size) {
        Page<Vehicle> result = vehicles.adminList(status, PageRequest.of(page, size));
        Map<UUID, CommonDtos.UserSummary> owners = userMapper.summaries(
                result.getContent().stream().map(Vehicle::getOwnerId).toList());
        return CommonDtos.PageResponse.of(result, v -> new AdminDtos.AdminVehicleResponse(
                VehicleMapper.toResponse(v, vehicleDocuments.findByVehicleIdOrderByCreatedAtDesc(v.getId())),
                owners.get(v.getOwnerId()), v.getUpdatedAt()));
    }

    /** How long an owner has to upload the vehicle photo after an approval without one. */
    public static final java.time.Duration PHOTO_GRACE = java.time.Duration.ofDays(7);

    /**
     * Approves or rejects a vehicle. When approving, {@code reason} is an optional message to the owner.
     * The RC is always required. A vehicle without a photo can still be approved, but only with a message
     * (for example "Please upload a photo of your vehicle"): the owner then has {@link #PHOTO_GRACE} to
     * upload it, or {@link #expireMissingPhotos()} puts the vehicle back to PENDING.
     */
    @Transactional
    public void reviewVehicle(UUID adminId, UUID vehicleId, boolean approve, String reason) {
        Vehicle v = vehicles.findById(vehicleId).orElseThrow(() -> ApiException.notFound("Vehicle"));
        String message = reason == null || reason.isBlank() ? null : reason.trim();
        boolean photoMissing = false;
        if (approve) {
            if (!vehicleDocuments.existsByVehicleIdAndDocumentType(vehicleId,
                    com.carpooling.entity.VehicleDocument.Type.REGISTRATION)) {
                throw ApiException.conflict("REGISTRATION_DOCUMENT_MISSING",
                        "A vehicle registration document must be uploaded before approval");
            }
            photoMissing = !vehicleDocuments.existsByVehicleIdAndDocumentType(vehicleId,
                    com.carpooling.entity.VehicleDocument.Type.PHOTO);
            if (photoMissing && message == null) {
                throw ApiException.conflict("VEHICLE_PHOTO_MISSING",
                        "This vehicle has no photo. To approve it anyway, add a message asking the driver to upload one");
            }
        }
        Instant now = Instant.now();
        v.setVerificationStatus(approve ? VerificationStatus.APPROVED : VerificationStatus.REJECTED);
        v.setRejectionReason(approve ? null : reason);
        v.setReviewedBy(adminId);
        v.setReviewedAt(now);
        v.setPhotoDueAt(approve && photoMissing ? now.plus(PHOTO_GRACE) : null);
        String auditDetail = approve && photoMissing ? "Approved without photo: " + message : reason;
        audit.record(adminId, approve ? "VEHICLE_APPROVED" : "VEHICLE_REJECTED", "VEHICLE", vehicleId, auditDetail);
        String name = v.getMake() + " " + v.getModel();
        String title;
        String body;
        if (!approve) {
            title = "Vehicle not approved";
            body = name + " was not approved: " + reason;
        } else if (photoMissing) {
            String due = java.time.format.DateTimeFormatter.ofPattern("d MMM")
                    .withZone(java.time.ZoneId.of("Asia/Kolkata")).format(v.getPhotoDueAt());
            title = "Vehicle verified: please upload a photo";
            body = name + " has been verified. " + message
                    + " Upload a photo showing the number plate by " + due + " to keep it verified.";
        } else {
            title = "Vehicle verified";
            body = name + " has been verified." + (message == null ? "" : " " + message);
        }
        notifications.notify(v.getOwnerId(), NotificationService.VERIFICATION_UPDATE, title, body,
                Map.of("kind", "VEHICLE", "vehicleId", vehicleId.toString()));
    }

    /**
     * Vehicles approved without a photo whose deadline has passed go back to PENDING, and the owner is told.
     * Run hourly by {@link VehiclePhotoScheduler}. Returns how many were reverted.
     */
    @Transactional
    public int expireMissingPhotos() {
        List<Vehicle> overdue = vehicles.findByVerificationStatusAndPhotoDueAtBefore(
                VerificationStatus.APPROVED, Instant.now());
        for (Vehicle v : overdue) {
            v.setPhotoDueAt(null);
            if (vehicleDocuments.existsByVehicleIdAndDocumentType(v.getId(),
                    com.carpooling.entity.VehicleDocument.Type.PHOTO)) {
                continue; // a photo arrived; nothing owed
            }
            v.setVerificationStatus(VerificationStatus.PENDING);
            audit.record(null, "VEHICLE_PHOTO_OVERDUE", "VEHICLE", v.getId(), "No photo within the deadline");
            notifications.notify(v.getOwnerId(), NotificationService.VERIFICATION_UPDATE,
                    "Vehicle back to review: photo missing",
                    v.getMake() + " " + v.getModel() + " needs a photo showing the number plate. "
                            + "Upload it and we will verify the vehicle again.",
                    Map.of("kind", "VEHICLE", "vehicleId", v.getId().toString()));
        }
        return overdue.size();
    }

    /**
     * Removes a wrongly uploaded vehicle document (for example a licence uploaded as the vehicle photo)
     * and asks the owner to upload it again. Removing a document that approval needs (photo or RC) puts an
     * approved vehicle back to PENDING, so an admin reviews it again once the new one arrives.
     */
    @Transactional
    public void removeVehicleDocument(UUID adminId, UUID vehicleId, UUID documentId, String reason) {
        Vehicle v = vehicles.findById(vehicleId).orElseThrow(() -> ApiException.notFound("Vehicle"));
        com.carpooling.entity.VehicleDocument doc = vehicleDocuments.findByIdAndVehicleId(documentId, vehicleId)
                .orElseThrow(() -> ApiException.notFound("Document"));
        com.carpooling.entity.VehicleDocument.Type type = doc.getDocumentType();
        vehicleDocuments.delete(doc);
        boolean required = type == com.carpooling.entity.VehicleDocument.Type.PHOTO
                || type == com.carpooling.entity.VehicleDocument.Type.REGISTRATION;
        if (required && v.getVerificationStatus() == VerificationStatus.APPROVED) {
            v.setVerificationStatus(VerificationStatus.PENDING);
            v.setPhotoDueAt(null);
            v.setReviewedBy(adminId);
            v.setReviewedAt(Instant.now());
        }
        audit.record(adminId, "VEHICLE_DOCUMENT_REMOVED", "VEHICLE", vehicleId, type + ": " + reason);
        String what = switch (type) {
            case PHOTO -> "vehicle photo (showing the number plate)";
            case REGISTRATION -> "registration certificate (RC)";
            case INSURANCE -> "insurance document";
            case POLLUTION -> "pollution certificate";
        };
        notifications.notify(v.getOwnerId(), NotificationService.VERIFICATION_UPDATE,
                "Please upload your " + what + " again",
                v.getMake() + " " + v.getModel() + ": " + reason,
                Map.of("kind", "VEHICLE", "vehicleId", vehicleId.toString()));
        // The file goes only after the database change has committed, so a rollback never loses it.
        String key = doc.getObjectKey();
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        storage.deleteQuietly(key);
                    }
                });
    }

    // ------------------------------------------------------------------ trips & bookings

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<TripDtos.TripResponse> trips(Trip.Status status, int page, int size) {
        Page<Trip> result = trips.adminList(status, PageRequest.of(page, size));
        return CommonDtos.PageResponse.of(tripMapper.toResponses(result.getContent(), null), page, size,
                result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public TripDtos.TripResponse trip(UUID tripId) {
        return tripMapper.toResponse(trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip")), null);
    }

    @Transactional
    public void cancelTrip(UUID adminId, UUID tripId, String reason) {
        Trip t = trips.findByIdForUpdate(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        tripService.cancelTrip(t, adminId, reason, true);
    }

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<AdminDtos.AdminBookingResponse> bookings(Booking.Status status, UUID tripId,
                                                                            int page, int size) {
        Page<Booking> result = bookings.adminList(status, tripId, PageRequest.of(page, size));
        Map<UUID, Trip> tripById = trips.findAllById(result.getContent().stream().map(Booking::getTripId).distinct().toList())
                .stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
        Map<UUID, UUID> driverByTrip = tripById.values().stream().collect(Collectors.toMap(Trip::getId, Trip::getDriverId));
        var mapped = bookingMapper.toResponses(result.getContent(), driverByTrip);
        List<AdminDtos.AdminBookingResponse> items = new java.util.ArrayList<>();
        for (int i = 0; i < mapped.size(); i++) {
            Trip t = tripById.get(result.getContent().get(i).getTripId());
            items.add(new AdminDtos.AdminBookingResponse(mapped.get(i), t.getDriverId(), TripMapper.title(t),
                    t.getDepartureAt()));
        }
        return CommonDtos.PageResponse.of(items, page, size, result.getTotalElements());
    }

    // ------------------------------------------------------------------ reports

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<SafetyDtos.ReportResponse> reports(Report.Status status, int page, int size) {
        return CommonDtos.PageResponse.of(reports.adminList(status, PageRequest.of(page, size)), safetyService::toResponse);
    }

    @Transactional
    public SafetyDtos.ReportResponse updateReport(UUID adminId, UUID reportId, AdminDtos.ReportUpdateRequest req) {
        Report r = reports.findById(reportId).orElseThrow(() -> ApiException.notFound("Report"));
        r.setStatus(req.status());
        r.setAdminNotes(AuthService.blankToNull(req.adminNotes()));
        if (req.status() == Report.Status.RESOLVED || req.status() == Report.Status.DISMISSED) {
            r.setResolvedBy(adminId);
            r.setResolvedAt(Instant.now());
        }
        audit.record(adminId, "REPORT_" + req.status().name(), "REPORT", reportId, req.adminNotes());
        return safetyService.toResponse(r);
    }

    // ------------------------------------------------------------------ payments

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<AdminDtos.AdminPaymentResponse> payments(Payment.Status status, int page, int size) {
        Page<Payment> result = payments.adminList(status, PageRequest.of(page, size));
        Map<UUID, CommonDtos.UserSummary> payers = userMapper.summaries(
                result.getContent().stream().map(Payment::getPayerId).toList());
        return CommonDtos.PageResponse.of(result, p -> new AdminDtos.AdminPaymentResponse(
                paymentService.toResponse(p), payers.get(p.getPayerId())));
    }

    public void retryRefund(UUID adminId, UUID paymentId) {
        paymentService.retryRefund(adminId, paymentId);
    }

    // ------------------------------------------------------------------ SOS

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<SafetyDtos.SosEventResponse> sosEvents(SosEvent.Status status, int page, int size) {
        return CommonDtos.PageResponse.of(sos.adminList(status, PageRequest.of(page, size)), safetyService::toResponse);
    }

    @Transactional
    public void resolveSos(UUID adminId, UUID sosId) {
        SosEvent e = sos.findById(sosId).orElseThrow(() -> ApiException.notFound("SOS alert"));
        if (e.getStatus() == SosEvent.Status.RESOLVED) {
            return;
        }
        e.setStatus(SosEvent.Status.RESOLVED);
        e.setResolvedBy(adminId);
        e.setResolvedAt(Instant.now());
        audit.record(adminId, "SOS_RESOLVED", "SOS", sosId, null);
    }

    public PaymentDtos.PaymentResponse payment(UUID paymentId) {
        return paymentService.toResponse(payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment")));
    }
}
