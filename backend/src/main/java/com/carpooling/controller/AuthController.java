package com.carpooling.controller;

import com.carpooling.config.AppProperties;
import com.carpooling.dto.AuthDtos;
import com.carpooling.dto.CommonDtos;
import com.carpooling.integration.FcmClient;
import com.carpooling.service.AuthService;
import com.carpooling.service.PaymentService;
import com.carpooling.service.PhoneVerificationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;

@RestController
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService auth;
    private final PhoneVerificationService phoneVerification;
    private final PaymentService payments;
    private final FcmClient fcm;
    private final AppProperties props;

    public AuthController(AuthService auth, PhoneVerificationService phoneVerification, PaymentService payments,
                          FcmClient fcm, AppProperties props) {
        this.auth = auth;
        this.phoneVerification = phoneVerification;
        this.payments = payments;
        this.fcm = fcm;
        this.props = props;
    }

    /** Public settings the apps need before login (which OTP flow to use, whether payments are on). */
    @GetMapping("/api/v1/app/config")
    public AuthDtos.AppConfigResponse config() {
        return new AuthDtos.AppConfigResponse(props.name(), phoneVerification.provider(), payments.enabled(),
                payments.enabled() ? props.payments().razorpay().keyId() : null, fcm.isEnabled(), "INR",
                props.legal().termsVersion());
    }

    @PostMapping("/api/v1/auth/otp/send")
    public AuthDtos.SendOtpResponse sendOtp(@Valid @RequestBody AuthDtos.SendOtpRequest req, HttpServletRequest http) {
        return auth.sendOtp(req, http.getRemoteAddr());
    }

    @PostMapping("/api/v1/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthDtos.AuthResponse register(@Valid @RequestBody AuthDtos.RegisterRequest req, HttpServletRequest http) {
        return auth.register(req, http.getRemoteAddr());
    }

    @PostMapping("/api/v1/auth/login")
    public AuthDtos.AuthResponse login(@Valid @RequestBody AuthDtos.LoginRequest req, HttpServletRequest http) {
        return auth.login(req, http.getRemoteAddr());
    }

    @PostMapping("/api/v1/auth/refresh")
    public AuthDtos.AuthResponse refresh(@Valid @RequestBody AuthDtos.RefreshRequest req) {
        return auth.refresh(req.refreshToken());
    }

    @PostMapping("/api/v1/auth/logout")
    public CommonDtos.MessageResponse logout(@Valid @RequestBody AuthDtos.RefreshRequest req) {
        auth.logout(req.refreshToken());
        return new CommonDtos.MessageResponse("Logged out");
    }

    @PostMapping("/api/v1/auth/password/reset")
    public CommonDtos.MessageResponse resetPassword(@Valid @RequestBody AuthDtos.ResetPasswordRequest req,
                                                    HttpServletRequest http) {
        auth.resetPassword(req, http.getRemoteAddr());
        return new CommonDtos.MessageResponse("Password updated. Please log in with your new password.");
    }

    @PostMapping("/api/v1/auth/password/email-code")
    public AuthDtos.SendOtpResponse emailResetCode(@Valid @RequestBody AuthDtos.EmailCodeRequest req,
                                                   HttpServletRequest http) {
        return auth.sendEmailResetCode(req.email(), http.getRemoteAddr());
    }

    @PostMapping("/api/v1/auth/password/reset-by-email")
    public CommonDtos.MessageResponse resetPasswordByEmail(@Valid @RequestBody AuthDtos.EmailResetPasswordRequest req,
                                                           HttpServletRequest http) {
        auth.resetPasswordByEmail(req, http.getRemoteAddr());
        return new CommonDtos.MessageResponse("Password updated. Please log in with your new password.");
    }
}
