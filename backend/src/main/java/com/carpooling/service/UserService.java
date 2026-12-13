package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.CommonDtos;
import com.carpooling.dto.UserDtos;
import com.carpooling.entity.Booking;
import com.carpooling.entity.DriverVerification;
import com.carpooling.entity.Review;
import com.carpooling.entity.Trip;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.entity.VerificationStatus;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.StorageService;
import com.carpooling.mapper.UserMapper;
import com.carpooling.repository.BookingRepository;
import com.carpooling.repository.DriverVerificationRepository;
import com.carpooling.repository.RefreshTokenRepository;
import com.carpooling.repository.ReviewRepository;
import com.carpooling.repository.TripRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.repository.VehicleRepository;
import com.carpooling.validation.FileValidator;
import org.springframework.data.domain.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    static final String DELETED_NAME = "Deleted user";

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final DriverVerificationRepository driverVerifications;
    private final VehicleRepository vehicles;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final ReviewRepository reviews;
    private final RefreshTokenRepository refreshTokens;
    private final StorageService storage;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final NotificationService notifications;
    private final WomenVerificationService women;
    private final EmailVerificationService emailVerification;
    private final AppProperties props;
    private final JdbcTemplate jdbc;

    public UserService(UserRepository users, UserProfileRepository profiles,
                       DriverVerificationRepository driverVerifications, VehicleRepository vehicles,
                       TripRepository trips, BookingRepository bookings, ReviewRepository reviews,
                       RefreshTokenRepository refreshTokens, StorageService storage, PasswordEncoder passwordEncoder,
                       UserMapper userMapper, NotificationService notifications, WomenVerificationService women,
                       AppProperties props, EmailVerificationService emailVerification, JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.emailVerification = emailVerification;
        this.users = users;
        this.profiles = profiles;
        this.driverVerifications = driverVerifications;
        this.vehicles = vehicles;
        this.trips = trips;
        this.bookings = bookings;
        this.reviews = reviews;
        this.refreshTokens = refreshTokens;
        this.storage = storage;
        this.passwordEncoder = passwordEncoder;
        this.userMapper = userMapper;
        this.notifications = notifications;
        this.women = women;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public UserDtos.MeResponse me(UUID userId) {
        User user = getUser(userId);
        return UserMapper.me(user, getProfile(userId), driverStatus(userId), women.status(userId));
    }

    @Transactional(readOnly = true)
    public UserDtos.DriverStatus driverStatus(UUID userId) {
        DriverVerification dv = driverVerifications.findByUserId(userId).orElse(null);
        LocalDate today = LocalDate.now();
        boolean licenceOk = dv != null && dv.isApprovedAndValid(today);
        List<com.carpooling.entity.Vehicle> mine = vehicles.findByOwnerIdAndActiveTrueOrderByCreatedAtDesc(userId);
        boolean vehicleOk = mine.stream().anyMatch(v -> v.getVerificationStatus() == VerificationStatus.APPROVED);
        boolean carVehicle = mine.stream().anyMatch(v -> v.getVerificationStatus() == VerificationStatus.APPROVED
                && v.getVehicleType() != com.carpooling.entity.Vehicle.Type.BIKE);
        boolean bikeVehicle = mine.stream().anyMatch(v -> v.getVerificationStatus() == VerificationStatus.APPROVED
                && v.getVehicleType() == com.carpooling.entity.Vehicle.Type.BIKE);
        boolean strict = props.trips().requireVerifiedDriver();
        boolean car = strict ? dv != null && dv.carAllowed(today) && carVehicle
                : mine.stream().anyMatch(v -> v.getVehicleType() != com.carpooling.entity.Vehicle.Type.BIKE);
        boolean bike = strict ? dv != null && dv.bikeAllowed(today) && bikeVehicle
                : mine.stream().anyMatch(v -> v.getVehicleType() == com.carpooling.entity.Vehicle.Type.BIKE);
        return new UserDtos.DriverStatus(dv == null ? null : dv.getStatus(), dv == null ? null : dv.getRejectionReason(),
                licenceOk, vehicleOk, car || bike, car, bike, dv == null ? "NONE" : dv.getBikeStatus(),
                dv == null ? null : dv.getBikeRejectionReason());
    }

    @Transactional
    public UserDtos.MeResponse updateProfile(UUID userId, UserDtos.UpdateProfileRequest req) {
        User user = getUser(userId);
        String email = AuthService.blankToNull(req.email());
        if (email != null && users.emailTaken(email, userId)) {
            throw ApiException.conflict("EMAIL_TAKEN", "This email is already used by another account");
        }
        if (req.dateOfBirth() != null && req.dateOfBirth().isAfter(LocalDate.now().minusYears(18))) {
            throw ApiException.badRequest("TOO_YOUNG", "You must be at least 18 years old");
        }
        UserProfile profile = getProfile(userId);
        // A verified woman's gender is locked: changing it would bypass the women-only checks.
        if (req.gender() != profile.getGender() && women.isVerifiedWoman(userId)) {
            throw ApiException.badRequest("GENDER_LOCKED",
                    "Your gender is verified for the women-only section and can't be changed here. Contact support.");
        }
        // A new or different email has to be confirmed again before it can be used to log in.
        if (!EmailVerificationService.normalize(email).equals(EmailVerificationService.normalize(user.getEmail()))) {
            user.setEmailVerifiedAt(null);
        }
        user.setEmail(email);
        profile.setFullName(req.fullName().trim());
        profile.setGender(req.gender());
        profile.setDateOfBirth(req.dateOfBirth());
        profile.setBio(AuthService.blankToNull(req.bio()));
        return UserMapper.me(user, profile, driverStatus(userId), women.status(userId));
    }

    /** Sends a 6-digit code to the user's email. Returns seconds until a resend is allowed. */
    @Transactional(readOnly = true)
    public long sendEmailCode(UUID userId) {
        User user = getUser(userId);
        if (user.getEmail() == null) {
            throw ApiException.badRequest("NO_EMAIL", "Add an email in Edit profile first");
        }
        if (user.isEmailVerified()) {
            throw ApiException.conflict("EMAIL_ALREADY_VERIFIED", "Your email is already verified");
        }
        return emailVerification.sendCode(user.getEmail(), EmailVerificationService.Purpose.VERIFY_EMAIL);
    }

    @Transactional
    public UserDtos.MeResponse verifyEmail(UUID userId, String code) {
        User user = getUser(userId);
        if (user.getEmail() == null) {
            throw ApiException.badRequest("NO_EMAIL", "Add an email in Edit profile first");
        }
        if (!user.isEmailVerified()) {
            emailVerification.verify(user.getEmail(), EmailVerificationService.Purpose.VERIFY_EMAIL, code);
            user.setEmailVerifiedAt(Instant.now());
        }
        return UserMapper.me(user, getProfile(userId), driverStatus(userId), women.status(userId));
    }

    @Transactional
    public UserDtos.MeResponse uploadPhoto(UUID userId, MultipartFile file) {
        UserProfile profile = getProfile(userId);
        StorageService.StoredFile stored = storage.store("profile-photos/" + userId, file, FileValidator.IMAGES);
        String old = profile.getPhotoKey();
        profile.setPhotoKey(stored.key());
        storage.deleteQuietly(old);
        return UserMapper.me(getUser(userId), profile, driverStatus(userId), women.status(userId));
    }

    /** Removes the profile photo; the app then shows the user's initials. */
    @Transactional
    public UserDtos.MeResponse removePhoto(UUID userId) {
        UserProfile profile = getProfile(userId);
        String old = profile.getPhotoKey();
        profile.setPhotoKey(null);
        storage.deleteQuietly(old);
        return UserMapper.me(getUser(userId), profile, driverStatus(userId), women.status(userId));
    }

    @Transactional(readOnly = true)
    public StorageService.FileContent photo(UUID userId) {
        UserProfile profile = getProfile(userId);
        if (profile.getPhotoKey() == null) {
            throw ApiException.notFound("Photo");
        }
        return storage.read(profile.getPhotoKey());
    }

    @Transactional
    public void changePassword(UUID userId, UserDtos.ChangePasswordRequest req) {
        User user = getUser(userId);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        refreshTokens.revokeAllForUser(userId, Instant.now());
    }

    /** Self-deactivation: hides the user and ends all sessions. Logging in again reactivates. */
    @Transactional
    public void deactivate(UUID userId, UserDtos.DeactivateRequest req) {
        User user = getUser(userId);
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Password is incorrect");
        }
        ensureNoActiveRides(userId);
        user.setStatus(User.Status.DEACTIVATED);
        refreshTokens.revokeAllForUser(userId, Instant.now());
        notifications.removeAllDevices(userId);
    }

    private void ensureNoActiveRides(UUID userId) {
        if (!trips.findByDriverAndStatuses(userId, List.of(Trip.Status.PUBLISHED, Trip.Status.IN_PROGRESS)).isEmpty()) {
            throw ApiException.conflict("HAS_ACTIVE_TRIPS", "Cancel or complete your published trips first");
        }
        if (!bookings.findForPassenger(userId, List.of(Booking.Status.PENDING, Booking.Status.ACCEPTED),
                Instant.now(), Instant.now().plusSeconds(3650L * 86400)).isEmpty()) {
            throw ApiException.conflict("HAS_ACTIVE_BOOKINGS", "Cancel your upcoming bookings first");
        }
    }

    /**
     * Permanently deletes the account (Google Play requires this in the app). Personal data is erased:
     * phone, email, name, photo, date of birth, bio, licence/ID/vehicle documents and their files,
     * emergency contacts, payout (UPI) details, saved routes, ride requests, blocks, notifications,
     * devices and sessions. An anonymous "Deleted user" row remains so other people's trips, bookings,
     * payments, reviews and chats stay consistent, and the phone number is free to register again.
     */
    @Transactional
    public void deleteAccount(UUID userId, UserDtos.DeleteAccountRequest req) {
        User user = getUser(userId);
        if (!"DELETE".equals(req.confirm().trim().toUpperCase(Locale.ROOT))) {
            throw ApiException.badRequest("CONFIRMATION_REQUIRED", "Type DELETE to confirm");
        }
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Password is incorrect");
        }
        if (user.getRole() == User.Role.ADMIN) {
            throw ApiException.conflict("ADMIN_ACCOUNT", "Admin accounts can't be deleted from the app");
        }
        ensureNoActiveRides(userId);
        Integer unpaid = jdbc.queryForObject(
                "SELECT count(*) FROM driver_earnings WHERE driver_id = ? AND status = 'PENDING'", Integer.class, userId);
        if (unpaid != null && unpaid > 0) {
            throw ApiException.conflict("UNPAID_EARNINGS",
                    "You have earnings that haven't been paid out yet. Wait for your payout, or contact support, "
                            + "before deleting your account.");
        }

        // Stored files are removed only once the database changes are committed.
        UserProfile profile = getProfile(userId);
        List<String> files = new ArrayList<>();
        if (profile.getPhotoKey() != null) {
            files.add(profile.getPhotoKey());
        }
        files.addAll(jdbc.queryForList("SELECT document_key FROM driver_verifications WHERE user_id = ?", String.class, userId));
        files.addAll(jdbc.queryForList("SELECT document_key FROM women_verifications WHERE user_id = ?", String.class, userId));
        files.addAll(jdbc.queryForList("SELECT d.object_key FROM vehicle_documents d JOIN vehicles v ON v.id = d.vehicle_id"
                + " WHERE v.owner_id = ?", String.class, userId));

        jdbc.update("DELETE FROM vehicle_documents WHERE vehicle_id IN (SELECT id FROM vehicles WHERE owner_id = ?)", userId);
        // Vehicles stay (past trips point at them) but lose their number plate, so a next owner can register it.
        jdbc.update("UPDATE vehicles SET active = FALSE, photo_due_at = NULL,"
                + " registration_number = 'DEL-' || substr(md5(id::text), 1, 12) WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM driver_verifications WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM women_verifications WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM emergency_contacts WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM driver_payout_details WHERE driver_id = ?", userId);
        jdbc.update("DELETE FROM saved_routes WHERE passenger_id = ?", userId);
        jdbc.update("DELETE FROM ride_requests WHERE passenger_id = ?", userId);
        jdbc.update("DELETE FROM trip_series WHERE driver_id = ?", userId);
        jdbc.update("DELETE FROM trip_shares WHERE created_by = ?", userId);
        jdbc.update("DELETE FROM user_blocks WHERE blocker_id = ? OR blocked_id = ?", userId, userId);
        jdbc.update("DELETE FROM notifications WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM referral_codes WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM refresh_tokens WHERE user_id = ?", userId);
        notifications.removeAllDevices(userId);

        profile.setFullName(DELETED_NAME);
        profile.setPhotoKey(null);
        profile.setGender(null);
        profile.setDateOfBirth(null);
        profile.setBio(null);
        profile.setFemalePassengersOnly(false);

        // The phone column is unique and required: a random placeholder frees the real number.
        byte[] random = new byte[7];
        RANDOM.nextBytes(random);
        user.setPhone("del" + HexFormat.of().formatHex(random).substring(0, 13));
        user.setPhoneVerifiedAt(null);
        user.setEmail(null);
        user.setEmailVerifiedAt(null);
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setStatus(User.Status.DELETED);
        user.setDeletedAt(Instant.now());

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                files.forEach(storage::deleteQuietly);
            }
        });
        log.info("User {} deleted their account ({} stored files removed)", userId, files.size());
    }

    @Transactional(readOnly = true)
    public UserDtos.PublicProfileResponse publicProfile(UUID userId) {
        User user = getUser(userId);
        if (user.getStatus() != User.Status.ACTIVE) {
            throw ApiException.notFound("User");
        }
        UserProfile p = getProfile(userId);
        CommonDtos.UserSummary s = userMapper.summary(userId);
        return new UserDtos.PublicProfileResponse(userId, p.getFullName(), s.photoUrl(), p.getBio(), p.getRatingAvg(),
                p.getRatingCount(), user.getCreatedAt(), s.verifiedDriver(),
                trips.countByDriverIdAndStatus(userId, Trip.Status.COMPLETED),
                bookings.countByPassengerIdAndStatus(userId, Booking.Status.COMPLETED));
    }

    @Transactional(readOnly = true)
    public CommonDtos.PageResponse<UserDtos.ReviewResponse> reviews(UUID userId, int page, int size) {
        Page<Review> result = reviews.findByRevieweeIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
        Map<UUID, CommonDtos.UserSummary> reviewers = userMapper.summaries(
                result.getContent().stream().map(Review::getReviewerId).toList());
        return CommonDtos.PageResponse.of(result, r -> new UserDtos.ReviewResponse(r.getId(), r.getTripId(),
                reviewers.get(r.getReviewerId()), r.getRating(), r.getComment(), r.getCreatedAt()));
    }

    public User getUser(UUID userId) {
        return users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
    }

    public UserProfile getProfile(UUID userId) {
        return profiles.findById(userId).orElseThrow(() -> ApiException.notFound("Profile"));
    }
}
