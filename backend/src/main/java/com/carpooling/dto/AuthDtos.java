package com.carpooling.dto;

import com.carpooling.validation.StrongPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public enum OtpPurpose { REGISTER, RESET_PASSWORD }

    public record SendOtpRequest(@NotBlank String phone, @NotNull OtpPurpose purpose) {
    }

    /** sendSms: false when no code should go out (a reset for a number with no account). */
    public record SendOtpResponse(String message, long resendAfterSeconds, boolean sendSms) {
    }

    /**
     * Phone ownership is proven either with {@code otpCode} (dev provider) or with
     * {@code firebaseIdToken} (Firebase provider).
     */
    public record RegisterRequest(
            @NotBlank String phone,
            @NotBlank @Size(min = 2, max = 100) String fullName,
            @Email @Size(max = 254) String email,
            @StrongPassword String password,
            @Size(max = 10) String otpCode,
            @Size(max = 4096) String firebaseIdToken,
            com.carpooling.entity.UserProfile.Gender gender,
            // Optional: a friend's "Refer friends" code.
            @Size(max = 16) String referralCode,
            // Must be true: the user accepted the Terms of Service and Privacy Policy.
            Boolean acceptTerms) {
    }

    /** Log in with the phone number OR a verified email, plus the password. */
    public record LoginRequest(@Size(max = 32) String phone, @Email @Size(max = 254) String email,
                               @NotBlank @Size(max = 200) String password) {
    }

    public record EmailCodeRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    public record EmailResetPasswordRequest(@NotBlank @Email @Size(max = 254) String email,
                                            @NotBlank @Size(max = 10) String code,
                                            @StrongPassword String newPassword) {
    }

    public record VerifyEmailRequest(@NotBlank @Size(max = 10) String code) {
    }

    public record RefreshRequest(@NotBlank @Size(max = 200) String refreshToken) {
    }

    public record ResetPasswordRequest(
            @NotBlank String phone,
            @StrongPassword String newPassword,
            @Size(max = 10) String otpCode,
            @Size(max = 4096) String firebaseIdToken) {
    }

    public record AuthResponse(String accessToken, String refreshToken, long expiresInSeconds, String tokenType,
                               UserDtos.MeResponse user) {
    }

    public record AppConfigResponse(String appName, String otpProvider, boolean paymentsEnabled,
                                    String razorpayKeyId, boolean pushEnabled, String currency,
                                    String termsVersion) {
    }
}
