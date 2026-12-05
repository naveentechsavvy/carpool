package com.carpooling.service;

import com.carpooling.config.AppProperties;
import com.carpooling.exception.ApiException;
import com.carpooling.security.RateLimiter;
import com.carpooling.security.TokenService;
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
import java.util.Locale;

/**
 * Proves that a user owns an email address with a 6-digit code, the same way phone codes work:
 * only a hash of the code is kept in Valkey for a few minutes, with a resend cooldown and a limit on
 * wrong attempts.
 *
 * <p>Delivery: the {@code dev} provider writes the code to the server log ({@code [DEV EMAIL]}) and
 * sends nothing. A real email provider (SMTP) has not been chosen yet; until then only {@code dev}
 * is accepted, so production can't silently "send" codes nobody receives.
 */
@Service
public class EmailVerificationService {

    public enum Purpose { VERIFY_EMAIL, RESET_PASSWORD }

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppProperties.Otp otp;
    private final AppProperties.RateLimit limits;
    private final String provider;
    private final StringRedisTemplate redis;
    private final RateLimiter rateLimiter;

    public EmailVerificationService(AppProperties props, StringRedisTemplate redis, RateLimiter rateLimiter) {
        this.otp = props.otp();
        this.limits = props.rateLimit();
        this.provider = props.email() == null || props.email().provider() == null ? "dev"
                : props.email().provider().trim().toLowerCase(Locale.ROOT);
        this.redis = redis;
        this.rateLimiter = rateLimiter;
    }

    @PostConstruct
    void checkConfig() {
        if (!provider.equals("dev")) {
            throw new IllegalStateException("CARPOOL_EMAIL_PROVIDER: only 'dev' is available until an email service is set up");
        }
        log.warn("Email provider is 'dev': email codes are written to this log and no email is sent.");
    }

    /** Generates and delivers a code. Returns seconds until a resend is allowed. */
    public long sendCode(String email, Purpose purpose) {
        String to = normalize(email);
        String cooldownKey = key("cooldown", purpose, to);
        Long ttl = redis.getExpire(cooldownKey);
        if (ttl != null && ttl > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "EMAIL_CODE_COOLDOWN",
                    "Please wait " + ttl + " seconds before requesting a new code");
        }
        rateLimiter.hit("email-send:" + to, limits.otpSendPerPhonePerHour(), Duration.ofHours(1));

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        redis.opsForValue().set(key("code", purpose, to), TokenService.sha256(code), otp.ttl());
        redis.delete(key("attempts", purpose, to));
        redis.opsForValue().set(cooldownKey, "1", otp.resendCooldown());
        log.warn("[DEV EMAIL] {} code for {} is {} (valid {} min)", purpose, mask(to), code, otp.ttl().toMinutes());
        return otp.resendCooldown().toSeconds();
    }

    /** Throws if the code is missing, expired or wrong. On success it can't be used again. */
    public void verify(String email, Purpose purpose, String code) {
        String to = normalize(email);
        if (code == null || !code.matches("\\d{6}")) {
            throw ApiException.badRequest("EMAIL_CODE_REQUIRED", "Enter the 6-digit code from the email");
        }
        String codeKey = key("code", purpose, to);
        String attemptsKey = key("attempts", purpose, to);
        String expected = redis.opsForValue().get(codeKey);
        if (expected == null) {
            throw ApiException.badRequest("EMAIL_CODE_EXPIRED", "The code has expired. Please request a new one.");
        }
        Long attempts = redis.opsForValue().increment(attemptsKey);
        redis.expire(attemptsKey, otp.ttl());
        if (attempts != null && attempts > otp.maxAttempts()) {
            redis.delete(codeKey);
            throw ApiException.tooManyRequests();
        }
        boolean ok = MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                TokenService.sha256(code).getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            throw ApiException.badRequest("EMAIL_CODE_INVALID", "The code is incorrect");
        }
        redis.delete(codeKey);
        redis.delete(attemptsKey);
    }

    static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** "gowtham@example.com" -> "g*****m@example.com" for logs. */
    static String mask(String email) {
        int at = email.indexOf('@');
        if (at <= 2) {
            return "***" + email.substring(Math.max(at, 0));
        }
        return email.charAt(0) + "*".repeat(at - 2) + email.charAt(at - 1) + email.substring(at);
    }

    private static String key(String kind, Purpose purpose, String email) {
        return "carpool:emailcode:" + kind + ":" + purpose.name() + ":" + email;
    }
}
