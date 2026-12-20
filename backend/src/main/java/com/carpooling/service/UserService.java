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
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class UserService {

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

    public UserService(UserRepository users, UserProfileRepository profiles,
                       DriverVerificationRepository driverVerifications, VehicleRepository vehicles,
                       TripRepository trips, BookingRepository bookings, ReviewRepository reviews,
                       RefreshTokenRepository refreshTokens, StorageService storage, PasswordEncoder passwordEncoder,
                       UserMapper userMapper, NotificationService notifications, WomenVerificationService women,
                       AppProperties props, EmailVerificationService emailVerification) {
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
        return UserMapper.me(user, getProfile(userId), driverStatus(userId), women.status(userId), props.legal().termsVersion());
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
        return UserMapper.me(user, profile, driverStatus(userId), women.status(userId), props.legal().termsVersion());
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
        return UserMapper.me(user, getProfile(userId), driverStatus(userId), women.status(userId), props.legal().termsVersion());
    }

    @Transactional
    public UserDtos.MeResponse uploadPhoto(UUID userId, MultipartFile file) {
        UserProfile profile = getProfile(userId);
        StorageService.StoredFile stored = storage.store("profile-photos/" + userId, file, FileValidator.IMAGES);
        String old = profile.getPhotoKey();
        profile.setPhotoKey(stored.key());
        storage.deleteQuietly(old);
        return UserMapper.me(getUser(userId), profile, driverStatus(userId), women.status(userId), props.legal().termsVersion());
    }

    /** Records that the user accepted the current Terms of Service and Privacy Policy. */
    @Transactional
    public UserDtos.MeResponse acceptTerms(UUID userId) {
        User user = getUser(userId);
        String current = props.legal().termsVersion();
        if (!current.equals(user.getTermsVersion())) {
            user.acceptTerms(current, Instant.now());
        }
        return UserMapper.me(user, getProfile(userId), driverStatus(userId), women.status(userId), current);
    }

    /** Removes the profile photo; the app then shows the user's initials. */
    @Transactional
    public UserDtos.MeResponse removePhoto(UUID userId) {
        UserProfile profile = getProfile(userId);
        String old = profile.getPhotoKey();
        profile.setPhotoKey(null);
        storage.deleteQuietly(old);
        return UserMapper.me(getUser(userId), profile, driverStatus(userId), women.status(userId), props.legal().termsVersion());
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
        if (!trips.findByDriverAndStatuses(userId, List.of(Trip.Status.PUBLISHED, Trip.Status.IN_PROGRESS)).isEmpty()) {
            throw ApiException.conflict("HAS_ACTIVE_TRIPS", "Cancel or complete your published trips first");
        }
        if (!bookings.findForPassenger(userId, List.of(Booking.Status.PENDING, Booking.Status.ACCEPTED),
                Instant.now(), Instant.now().plusSeconds(3650L * 86400)).isEmpty()) {
            throw ApiException.conflict("HAS_ACTIVE_BOOKINGS", "Cancel your upcoming bookings first");
        }
        user.setStatus(User.Status.DEACTIVATED);
        refreshTokens.revokeAllForUser(userId, Instant.now());
        notifications.removeAllDevices(userId);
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
