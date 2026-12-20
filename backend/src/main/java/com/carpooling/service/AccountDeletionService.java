package com.carpooling.service;

import com.carpooling.entity.Booking;
import com.carpooling.entity.Trip;
import com.carpooling.entity.TripSeries;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.entity.Vehicle;
import com.carpooling.entity.VehicleDocument;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.StorageService;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.DriverVerificationRepository;
import com.carpooling.repository.EmergencyContactRepository;
import com.carpooling.repository.RefreshTokenRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.TripSeriesRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.repository.VehicleDocumentRepository;
import com.carpooling.repository.VehicleRepository;
import com.carpooling.repository.WomenVerificationRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Deletes an account, either by its owner in the app (Google Play requires this) or by an admin.
 * The person's data is erased (name, phone, email, photo, ID and licence documents, vehicle documents
 * and number plates, emergency contacts, payout details, saved routes, ride requests, blocks,
 * notifications, devices) and the phone number is freed, so it can sign up again. The user row itself
 * stays, renamed "Deleted user", because past trips, bookings, payments, chats and reviews point to it,
 * and payment records must be kept.
 */
@Service
public class AccountDeletionService {

    public static final String DELETED_NAME = "Deleted user";

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final RefreshTokenRepository refreshTokens;
    private final EmergencyContactRepository emergencyContacts;
    private final DriverVerificationRepository driverVerifications;
    private final WomenVerificationRepository womenVerifications;
    private final VehicleRepository vehicles;
    private final VehicleDocumentRepository vehicleDocuments;
    private final TripSeriesRepository tripSeries;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final NotificationService notifications;
    private final StorageService storage;
    private final AuditService audit;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;

    public AccountDeletionService(UserRepository users, UserProfileRepository profiles,
                                  RefreshTokenRepository refreshTokens, EmergencyContactRepository emergencyContacts,
                                  DriverVerificationRepository driverVerifications,
                                  WomenVerificationRepository womenVerifications, VehicleRepository vehicles,
                                  VehicleDocumentRepository vehicleDocuments, TripSeriesRepository tripSeries,
                                  TripRepository trips, BookingRepository bookings, NotificationService notifications,
                                  StorageService storage, AuditService audit, PasswordEncoder passwordEncoder,
                                  JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.users = users;
        this.profiles = profiles;
        this.refreshTokens = refreshTokens;
        this.emergencyContacts = emergencyContacts;
        this.driverVerifications = driverVerifications;
        this.womenVerifications = womenVerifications;
        this.vehicles = vehicles;
        this.vehicleDocuments = vehicleDocuments;
        this.tripSeries = tripSeries;
        this.trips = trips;
        this.bookings = bookings;
        this.notifications = notifications;
        this.storage = storage;
        this.audit = audit;
        this.passwordEncoder = passwordEncoder;
    }

    /** An admin deletes a user's account. Upcoming trips and bookings must be cancelled first. */
    @Transactional
    public void deleteByAdmin(UUID adminId, UUID userId, String reason) {
        User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (user.getId().equals(adminId) || user.isAdmin()) {
            throw ApiException.badRequest("CANNOT_DELETE_ADMIN", "Admin accounts can't be deleted here");
        }
        if (user.getStatus() == User.Status.DELETED) {
            throw ApiException.conflict("ALREADY_DELETED", "This account is already deleted");
        }
        if (!trips.findByDriverAndStatuses(userId, List.of(Trip.Status.PUBLISHED, Trip.Status.IN_PROGRESS)).isEmpty()) {
            throw ApiException.conflict("HAS_ACTIVE_TRIPS",
                    "This user has published or running trips. Cancel them on the Trips page first.");
        }
        Instant now = Instant.now();
        if (!bookings.findForPassenger(userId, List.of(Booking.Status.PENDING, Booking.Status.ACCEPTED),
                now, now.plusSeconds(3650L * 86400)).isEmpty()) {
            throw ApiException.conflict("HAS_ACTIVE_BOOKINGS",
                    "This user has upcoming bookings. Cancel them on the Bookings page first.");
        }

        erase(user, now);
        audit.record(adminId, "USER_DELETED", "USER", userId, reason);
    }

    /**
     * The user deletes their own account in the app, confirming with their password and the word DELETE.
     * Published trips, upcoming bookings and unpaid driver earnings must be settled first.
     */
    @Transactional
    public void deleteBySelf(UUID userId, String password, String confirm) {
        User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (!"DELETE".equals(confirm == null ? "" : confirm.trim().toUpperCase(Locale.ROOT))) {
            throw ApiException.badRequest("CONFIRMATION_REQUIRED", "Type DELETE to confirm");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Password is incorrect");
        }
        if (user.isAdmin()) {
            throw ApiException.conflict("ADMIN_ACCOUNT", "Admin accounts can't be deleted from the app");
        }
        if (!trips.findByDriverAndStatuses(userId, List.of(Trip.Status.PUBLISHED, Trip.Status.IN_PROGRESS)).isEmpty()) {
            throw ApiException.conflict("HAS_ACTIVE_TRIPS", "Cancel or complete your published trips first");
        }
        Instant now = Instant.now();
        if (!bookings.findForPassenger(userId, List.of(Booking.Status.PENDING, Booking.Status.ACCEPTED),
                now, now.plusSeconds(3650L * 86400)).isEmpty()) {
            throw ApiException.conflict("HAS_ACTIVE_BOOKINGS", "Cancel your upcoming bookings first");
        }
        Integer unpaid = jdbc.queryForObject(
                "SELECT count(*) FROM driver_earnings WHERE driver_id = ? AND status = 'PENDING'", Integer.class, userId);
        if (unpaid != null && unpaid > 0) {
            throw ApiException.conflict("UNPAID_EARNINGS",
                    "You have earnings that haven't been paid out yet. Wait for your payout, or contact support, "
                            + "before deleting your account.");
        }

        erase(user, now);
        audit.record(userId, "USER_DELETED_SELF", "USER", userId, "Deleted by the user in the app");
    }

    private void erase(User user, Instant now) {
        UUID userId = user.getId();

        // Sessions and devices first, so the person is logged out everywhere.
        refreshTokens.revokeAllForUser(userId, now);
        notifications.removeAllDevices(userId);

        UserProfile profile = profiles.findById(userId).orElse(null);
        if (profile != null) {
            storage.deleteQuietly(profile.getPhotoKey());
            profile.setPhotoKey(null);
            profile.setFullName(DELETED_NAME);
            profile.setBio(null);
            profile.setDateOfBirth(null);
            profile.setGender(null);
            profile.setFemalePassengersOnly(false);
        }

        emergencyContacts.deleteAll(emergencyContacts.findForUser(userId));

        driverVerifications.findByUserId(userId).ifPresent(d -> {
            storage.deleteQuietly(d.getDocumentKey());
            driverVerifications.delete(d);
        });
        womenVerifications.findByUserId(userId).ifPresent(w -> {
            storage.deleteQuietly(w.getDocumentKey());
            womenVerifications.delete(w);
        });

        // Vehicles stay (past trips point to them) but are taken out of use and lose their documents.
        for (Vehicle v : vehicles.findByOwnerIdOrderByCreatedAtDesc(userId)) {
            List<VehicleDocument> docs = vehicleDocuments.findByVehicleIdOrderByCreatedAtDesc(v.getId());
            docs.forEach(doc -> storage.deleteQuietly(doc.getObjectKey()));
            vehicleDocuments.deleteAll(docs);
            v.setActive(false);
        }
        vehicles.flush();
        // The number plate is released too, so the vehicle's next owner can register it.
        jdbc.update("UPDATE vehicles SET photo_due_at = NULL, registration_number = 'DEL-' || substr(md5(id::text), 1, 12)"
                + " WHERE owner_id = ?", userId);

        for (TripSeries s : tripSeries.findByDriverIdOrderByCreatedAtDesc(userId)) {
            s.setActive(false);
        }

        // Saved routes and ride requests hold home/work locations: delete them rather than just switch them off.
        // Also payout (UPI) details, live-trip share links, blocks, notifications and the referral code.
        jdbc.update("DELETE FROM saved_routes WHERE passenger_id = ?", userId);
        jdbc.update("DELETE FROM ride_requests WHERE passenger_id = ?", userId);
        jdbc.update("DELETE FROM driver_payout_details WHERE driver_id = ?", userId);
        jdbc.update("DELETE FROM trip_shares WHERE created_by = ?", userId);
        jdbc.update("DELETE FROM user_blocks WHERE blocker_id = ? OR blocked_id = ?", userId, userId);
        jdbc.update("DELETE FROM notifications WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM referral_codes WHERE user_id = ?", userId);

        // A placeholder that fits the 16-character phone column and can never be a real number.
        String placeholder = "DEL" + userId.toString().replace("-", "").substring(0, 13);
        user.markDeleted(placeholder, passwordEncoder.encode(UUID.randomUUID().toString()), now);
    }
}
