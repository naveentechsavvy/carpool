package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.AuthDtos.OtpPurpose;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.FirebaseIdTokenVerifier;
import com.carpooling.security.RateLimiter;
import com.carpooling.security.TokenService;
import com.carpooling.validation.PhoneNumbers;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;

/**
 * Proves that a user owns a phone number.
 * <ul>
 *   <li><b>firebase</b> (production): the app signs in with Firebase Phone Auth and sends the Firebase
 *       ID token; we verify it with Google's public keys and compare the phone number.</li>
 *   <li><b>dev</b> (local development only): we generate a random 6-digit code, keep only its hash in
 *       Valkey for a few minutes, and write the code to the server log instead of sending an SMS.</li>
 * </ul>
 */
@Service
public class PhoneVerificationService {

    private static final Logger log = LoggerFactory.getLogger(PhoneVerificationService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final AppProperties.Otp props;
    private final AppProperties.RateLimit limits;
    private final StringRedisTemplate redis;
    private final RateLimiter rateLimiter;
    private final FirebaseIdTokenVerifier firebase;

    public PhoneVerificationService(AppProperties props, StringRedisTemplate redis, RateLimiter rateLimiter,
                                    FirebaseIdTokenVerifier firebase) {
        this.props = props.otp();
        this.limits = props.rateLimit();
        this.redis = redis;
        this.rateLimiter = rateLimiter;
        this.firebase = firebase;
    }

    @PostConstruct
    void checkConfig() {
        String p = provider();
        if (!p.equals("dev") && !p.equals("firebase")) {
            throw new IllegalStateException("CARPOOL_OTP_PROVIDER must be 'dev' or 'firebase'");
        }
        if (p.equals("dev")) {
            log.warn("OTP provider is 'dev': codes are written to this log and no SMS is sent. Never use this in production.");
        }
    }

    public String provider() {
        return props.provider() == null ? "dev" : props.provider().trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Checks the sending limits and counts one code. Every code costs money with Firebase SMS, so the app
     * asks here before Firebase sends anything: per phone (a resend wait, per hour, per day) and for the
     * whole service per day, so a script cannot run up the SMS bill.
     * <p>dev: also generates the code and writes it to the log. firebase: the app now sends the SMS.
     * Returns seconds until a resend is allowed.
     */
    public long sendCode(String phone, OtpPurpose purpose) {
        String cooldownKey = key("cooldown", purpose, phone);
        Long ttl = redis.getExpire(cooldownKey);
        if (ttl != null && ttl > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_COOLDOWN",
                    "Please wait " + ttl + " seconds before requesting a new code");
        }
        rateLimiter.hit("otp-send:" + phone, limits.otpSendPerPhonePerHour(), Duration.ofHours(1));
        rateLimiter.hit("otp-send-day:" + phone, limits.otpSendPerPhonePerDay(), Duration.ofDays(1));
        String dailyKey = dailyLimitKey();
        if (rateLimiter.increment(dailyKey, Duration.ofHours(25)) > props.dailySmsLimit()) {
            log.warn("Daily verification-code limit ({}) reached; phone sign-up is paused until midnight",
                    props.dailySmsLimit());
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DAILY_SMS_LIMIT",
                    "We can't send codes right now. Please try again tomorrow.");
        }
        redis.opsForValue().set(cooldownKey, "1", props.resendCooldown());
        if (provider().equals("firebase")) {
            return props.resendCooldown().toSeconds();
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        redis.opsForValue().set(key("code", purpose, phone), TokenService.sha256(code), props.ttl());
        redis.delete(key("attempts", purpose, phone));
        log.warn("[DEV OTP] {} code for {} is {} (valid {} min)", purpose, PhoneNumbers.mask(phone), code,
                props.ttl().toMinutes());
        return props.resendCooldown().toSeconds();
    }

    /** Throws if the proof is missing or wrong. On success the code can't be used again. */
    public void verify(String phone, OtpPurpose purpose, String otpCode, String firebaseIdToken) {
        if (provider().equals("firebase")) {
            if (firebaseIdToken == null || firebaseIdToken.isBlank()) {
                throw ApiException.badRequest("PHONE_PROOF_REQUIRED", "Verify your phone number first");
            }
            String verified = PhoneNumbers.normalize(firebase.verifiedPhone(firebaseIdToken));
            if (!verified.equals(phone)) {
                throw ApiException.unauthorized("PHONE_MISMATCH", "The verified phone number does not match");
            }
            return;
        }
        if (otpCode == null || !otpCode.matches("\\d{6}")) {
            throw ApiException.badRequest("OTP_REQUIRED", "Enter the 6-digit code");
        }
        String codeKey = key("code", purpose, phone);
        String attemptsKey = key("attempts", purpose, phone);
        String expected = redis.opsForValue().get(codeKey);
        if (expected == null) {
            throw ApiException.badRequest("OTP_EXPIRED", "The code has expired. Please request a new one.");
        }
        Long attempts = redis.opsForValue().increment(attemptsKey);
        redis.expire(attemptsKey, props.ttl());
        if (attempts != null && attempts > props.maxAttempts()) {
            redis.delete(codeKey);
            throw ApiException.tooManyRequests();
        }
        boolean ok = MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                TokenService.sha256(otpCode).getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            throw ApiException.badRequest("OTP_INVALID", "The code is incorrect");
        }
        redis.delete(codeKey);
        redis.delete(attemptsKey);
    }

    /** The rate-limit counter for today's codes; the day changes at midnight India time. */
    public static String dailyLimitKey() {
        return "otp-daily:" + LocalDate.now(INDIA);
    }

    private static String key(String kind, OtpPurpose purpose, String phone) {
        return "carpool:otp:" + kind + ":" + purpose.name() + ":" + phone;
    }
}
