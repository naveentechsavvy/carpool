package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.AuthDtos;
import com.carpooling.dto.AuthDtos.OtpPurpose;
import com.carpooling.entity.RefreshToken;
import com.carpooling.entity.User;
import com.carpooling.entity.UserProfile;
import com.carpooling.exception.ApiException;
import com.carpooling.repository.RefreshTokenRepository;
import com.carpooling.repository.UserProfileRepository;
import com.carpooling.repository.UserRepository;
import com.carpooling.security.RateLimiter;
import com.carpooling.security.TokenService;
import com.carpooling.validation.PhoneNumbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final PhoneVerificationService phoneVerification;
    private final EmailVerificationService emailVerification;
    private final RateLimiter rateLimiter;
    private final UserService userService;
    private final AppProperties props;
    private final String dummyHash;
    private final org.springframework.beans.factory.ObjectProvider<ReferralService> referrals;

    public AuthService(UserRepository users, UserProfileRepository profiles, RefreshTokenRepository refreshTokens,
                       PasswordEncoder passwordEncoder, TokenService tokens, PhoneVerificationService phoneVerification,
                       RateLimiter rateLimiter, UserService userService, AppProperties props,
                       EmailVerificationService emailVerification,
                       org.springframework.beans.factory.ObjectProvider<ReferralService> referrals) {
        this.emailVerification = emailVerification;
        this.referrals = referrals;
        this.users = users;
        this.profiles = profiles;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.phoneVerification = phoneVerification;
        this.rateLimiter = rateLimiter;
        this.userService = userService;
        this.props = props;
        // Used so a login for an unknown phone takes as long as one with a wrong password.
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public AuthDtos.SendOtpResponse sendOtp(AuthDtos.SendOtpRequest req, String clientIp) {
        String phone = PhoneNumbers.normalize(req.phone());
        rateLimiter.hit("otp-ip:" + clientIp, props.rateLimit().otpSendPerIpPerHour(), Duration.ofHours(1));
        if (req.purpose() == OtpPurpose.REGISTER && users.existsByPhone(phone)) {
            throw ApiException.conflict("PHONE_TAKEN", "An account with this phone number already exists. Please log in.");
        }
        if (req.purpose() == OtpPurpose.RESET_PASSWORD && !users.existsByPhone(phone)) {
            // No code for a number without an account: with Firebase each SMS costs money. (Sign-up already
            // tells whether a number is registered, so sendSms reveals nothing new.)
            return new AuthDtos.SendOtpResponse("If this number is registered, a code has been sent.", 60, false);
        }
        long resendAfter = phoneVerification.sendCode(phone, req.purpose());
        return new AuthDtos.SendOtpResponse(req.purpose() == OtpPurpose.RESET_PASSWORD
                ? "If this number is registered, a code has been sent." : "Verification code sent.", resendAfter, true);
    }

    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest req, String clientIp) {
        rateLimiter.hit("register-ip:" + clientIp, props.rateLimit().registerPerIpPerHour(), Duration.ofHours(1));
        if (!Boolean.TRUE.equals(req.acceptTerms())) {
            throw ApiException.badRequest("TERMS_NOT_ACCEPTED",
                    "Please accept the Terms of Service and Privacy Policy to create an account");
        }
        String phone = PhoneNumbers.normalize(req.phone());
        if (users.existsByPhone(phone)) {
            throw ApiException.conflict("PHONE_TAKEN", "An account with this phone number already exists. Please log in.");
        }
        String email = blankToNull(req.email());
        if (email != null && users.emailTaken(email, null)) {
            throw ApiException.conflict("EMAIL_TAKEN", "This email is already used by another account");
        }
        String referralCode = blankToNull(req.referralCode());
        if (referralCode != null) {
            // Checked before the OTP is used up, so a typo doesn't cost a new code.
            referrals.getObject().checkCode(referralCode);
        }
        phoneVerification.verify(phone, OtpPurpose.REGISTER, req.otpCode(), req.firebaseIdToken());

        User user = new User();
        user.setPhone(phone);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setPhoneVerifiedAt(Instant.now());
        user.setLastLoginAt(Instant.now());
        user.acceptTerms(props.legal().termsVersion(), Instant.now());
        users.saveAndFlush(user);
        UserProfile profile = new UserProfile(user.getId(), req.fullName().trim());
        profile.setGender(req.gender());
        profiles.save(profile);
        if (referralCode != null) {
            referrals.getObject().attach(user.getId(), referralCode);
        }
        log.info("New user registered: {}", user.getId());
        return issueTokens(user);
    }

    @Transactional
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest req, String clientIp) {
        String email = blankToNull(req.email());
        if (email == null && blankToNull(req.phone()) == null) {
            throw ApiException.badRequest("LOGIN_ID_REQUIRED", "Enter your phone number or email");
        }
        rateLimiter.hit("login-ip:" + clientIp, props.rateLimit().loginPerIpPer15m(), LOGIN_WINDOW);
        String id = email != null ? EmailVerificationService.normalize(email) : PhoneNumbers.normalize(req.phone());
        String failKey = "login-fail:" + id;
        rateLimiter.checkNotBlocked(failKey, props.rateLimit().loginFailuresPerPhonePer15m());

        User user = (email != null ? users.findByEmailIgnoreCase(email) : users.findByPhone(id)).orElse(null);
        boolean ok = passwordEncoder.matches(req.password(), user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !ok) {
            rateLimiter.increment(failKey, LOGIN_WINDOW);
            throw ApiException.unauthorized("INVALID_CREDENTIALS",
                    email != null ? "Email or password is incorrect" : "Phone number or password is incorrect");
        }
        // Only a confirmed email can be used to log in (said only after the right password, so it
        // reveals nothing to someone guessing).
        if (email != null && !user.isEmailVerified()) {
            throw ApiException.unauthorized("EMAIL_NOT_VERIFIED",
                    "This email isn't verified yet. Log in with your phone number, then verify it in Profile.");
        }
        if (user.getStatus() == User.Status.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED",
                    "This account has been suspended. Please contact support.");
        }
        if (user.getStatus() == User.Status.DEACTIVATED) {
            // Logging in again reactivates a self-deactivated account.
            user.setStatus(User.Status.ACTIVE);
            log.info("User {} reactivated their account", user.getId());
        }
        rateLimiter.reset(failKey);
        user.setLastLoginAt(Instant.now());
        return issueTokens(user);
    }

    /** Forgot password, by email: sends a code only to a verified email; the answer is the same either way. */
    public AuthDtos.SendOtpResponse sendEmailResetCode(String email, String clientIp) {
        rateLimiter.hit("otp-ip:" + clientIp, props.rateLimit().otpSendPerIpPerHour(), Duration.ofHours(1));
        User user = users.findByEmailIgnoreCase(email).orElse(null);
        long resendAfter = 60;
        if (user != null && user.isEmailVerified()) {
            resendAfter = emailVerification.sendCode(user.getEmail(), EmailVerificationService.Purpose.RESET_PASSWORD);
        }
        return new AuthDtos.SendOtpResponse("If this email is registered and verified, a code has been sent.", resendAfter, false);
    }

    @Transactional
    public void resetPasswordByEmail(AuthDtos.EmailResetPasswordRequest req, String clientIp) {
        rateLimiter.hit("reset-ip:" + clientIp, props.rateLimit().otpSendPerIpPerHour(), Duration.ofHours(1));
        emailVerification.verify(req.email(), EmailVerificationService.Purpose.RESET_PASSWORD, req.code());
        User user = users.findByEmailIgnoreCase(req.email()).filter(User::isEmailVerified)
                .orElseThrow(() -> ApiException.badRequest("EMAIL_CODE_INVALID", "The code is incorrect"));
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        refreshTokens.revokeAllForUser(user.getId(), Instant.now());
        rateLimiter.reset("login-fail:" + EmailVerificationService.normalize(req.email()));
        rateLimiter.reset("login-fail:" + user.getPhone());
        log.info("Password reset by email for user {}", user.getId());
    }

    /** Rotates the refresh token. Re-using an already used token revokes every session of that user. */
    @Transactional(noRollbackFor = ApiException.class)
    public AuthDtos.AuthResponse refresh(String refreshToken) {
        RefreshToken stored = refreshTokens.findByTokenHash(TokenService.sha256(refreshToken))
                .orElseThrow(() -> ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Please log in again"));
        Instant now = Instant.now();
        if (stored.getRevokedAt() != null) {
            log.warn("Refresh token reuse detected for user {}; revoking all sessions", stored.getUserId());
            refreshTokens.revokeAllForUser(stored.getUserId(), now);
            throw ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Please log in again");
        }
        if (stored.getExpiresAt().isBefore(now)) {
            throw ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Please log in again");
        }
        User user = users.findById(stored.getUserId())
                .orElseThrow(() -> ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Please log in again"));
        if (user.getStatus() != User.Status.ACTIVE) {
            throw ApiException.unauthorized("ACCOUNT_INACTIVE", "This account is not active");
        }
        stored.setRevokedAt(now);
        return issueTokens(user);
    }

    @Transactional
    public void logout(String refreshToken) {
        refreshTokens.findByTokenHash(TokenService.sha256(refreshToken))
                .filter(t -> t.getRevokedAt() == null)
                .ifPresent(t -> t.setRevokedAt(Instant.now()));
    }

    @Transactional
    public void resetPassword(AuthDtos.ResetPasswordRequest req, String clientIp) {
        rateLimiter.hit("reset-ip:" + clientIp, props.rateLimit().otpSendPerIpPerHour(), Duration.ofHours(1));
        String phone = PhoneNumbers.normalize(req.phone());
        phoneVerification.verify(phone, OtpPurpose.RESET_PASSWORD, req.otpCode(), req.firebaseIdToken());
        User user = users.findByPhone(phone)
                .orElseThrow(() -> ApiException.badRequest("OTP_INVALID", "The code is incorrect"));
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        refreshTokens.revokeAllForUser(user.getId(), Instant.now());
        rateLimiter.reset("login-fail:" + phone);
        log.info("Password reset for user {}", user.getId());
    }

    private AuthDtos.AuthResponse issueTokens(User user) {
        String refresh = tokens.newRefreshToken();
        refreshTokens.save(new RefreshToken(user.getId(), TokenService.sha256(refresh),
                Instant.now().plus(props.jwt().refreshTokenTtl())));
        return new AuthDtos.AuthResponse(tokens.issueAccessToken(user), refresh, tokens.accessTokenTtlSeconds(),
                "Bearer", userService.me(user.getId()));
    }

    /** Housekeeping: delete refresh tokens that expired more than a day ago. */
    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void purgeExpiredRefreshTokens() {
        int n = refreshTokens.deleteExpiredBefore(Instant.now().minus(Duration.ofDays(1)));
        if (n > 0) {
            log.info("Deleted {} expired refresh tokens", n);
        }
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
