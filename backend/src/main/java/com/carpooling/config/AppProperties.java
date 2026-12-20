package com.carpooling.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/** All application settings under {@code app.*} in application.yml (values come from environment variables). */
@ConfigurationProperties("app")
public record AppProperties(
        String name,
        Cors cors,
        Jwt jwt,
        Admin admin,
        Otp otp,
        RateLimit rateLimit,
        Trips trips,
        Search search,
        Booking booking,
        Storage storage,
        Push push,
        Payments payments,
        Maps maps,
        Email email,
        Legal legal) {

    /**
     * Terms of Service and Privacy Policy. {@code termsVersion} is the version users accept; changing it asks
     * every user to accept again. The other values are filled into the pages at /legal/terms and /legal/privacy.
     */
    public record Legal(String termsVersion, String effectiveDate, String companyName, String address,
                        String supportEmail, String grievanceOfficer, String grievanceEmail, String jurisdictionCity) {
    }

    /** How email codes are delivered. Only "dev" (written to the server log) exists so far; an SMTP
     *  provider is added once the email service is chosen. */
    public record Email(String provider) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Jwt(String secret, String issuer, Duration accessTokenTtl, Duration refreshTokenTtl) {
    }

    public record Admin(String bootstrapPhone, String bootstrapPassword) {
    }

    public record Otp(String provider, String firebaseProjectId, Duration ttl, int maxAttempts, Duration resendCooldown,
                      int dailySmsLimit) {
    }

    public record RateLimit(int loginPerIpPer15m, int loginFailuresPerPhonePer15m,
                            int otpSendPerPhonePerHour, int otpSendPerPhonePerDay, int otpSendPerIpPerHour,
                            int registerPerIpPerHour) {
    }

    public record Trips(boolean requireVerifiedDriver, int maxStops, int reminderMinutesBefore, int autoCloseHoursAfter) {
    }

    public record Search(int defaultRadiusM, int maxRadiusM, int timeWindowHours) {
    }

    public record Booking(int fullRefundHoursBefore, int partialRefundHoursBefore, int partialRefundPercent) {
    }

    public record Storage(String endpoint, String region, String accessKey, String secretKey, String bucket) {
    }

    public record Push(String fcmServiceAccountFile) {
    }

    public record Payments(Razorpay razorpay) {
    }

    public record Razorpay(String keyId, String keySecret, String webhookSecret, boolean allowLive, String baseUrl) {
        public boolean configured() {
            return notBlank(keyId) && notBlank(keySecret);
        }

        private static boolean notBlank(String s) {
            return s != null && !s.isBlank();
        }
    }

    public record Maps(String osrmBaseUrl, String nominatimBaseUrl, String photonBaseUrl, String userAgent) {
    }
}
