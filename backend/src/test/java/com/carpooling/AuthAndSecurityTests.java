package com.carpooling;

import com.carpooling.config.AppProperties;
import com.carpooling.security.TokenService;
import com.carpooling.service.PhoneVerificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Registration, login, token rotation and role-based access control. */
class AuthAndSecurityTests extends IntegrationTestBase {

    @Autowired
    private AppProperties props;

    @Test
    void registerLoginAndProfile() throws Exception {
        TestUser u = register("Asha Kumar");
        JsonNode me = getJson("/api/v1/me", u.token(), 200);
        assertThat(me.path("fullName").asString()).isEqualTo("Asha Kumar");
        assertThat(me.path("role").asString()).isEqualTo("USER");
        assertThat(me.path("driver").path("canPublishTrips").asBoolean()).isFalse();

        // Passwords are stored as BCrypt hashes, never as plain text.
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, u.id());
        assertThat(hash).startsWith("$2").doesNotContain("Password123");

        perform(post("/api/v1/auth/login"), "{\"phone\":\"" + u.phone() + "\",\"password\":\"Password123\"}", 200);
        JsonNode bad = perform(post("/api/v1/auth/login"), "{\"phone\":\"" + u.phone() + "\",\"password\":\"wrong-pass1\"}", 401);
        assertThat(bad.path("code").asString()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void registrationNeedsTheTermsAccepted() throws Exception {
        String phone = uniquePhone();
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + phone + "\",\"purpose\":\"REGISTER\"}", 200);
        redis.opsForValue().set("carpool:otp:code:REGISTER:" + phone, TokenService.sha256("123456"), Duration.ofMinutes(5));
        String body = """
                {"phone":"%s","fullName":"Kavya","password":"Password123","otpCode":"123456"%s}
                """;
        JsonNode missing = perform(post("/api/v1/auth/register"), body.formatted(phone, ""), 400);
        assertThat(missing.path("code").asString()).isEqualTo("TERMS_NOT_ACCEPTED");
        JsonNode declined = perform(post("/api/v1/auth/register"), body.formatted(phone, ",\"acceptTerms\":false"), 400);
        assertThat(declined.path("code").asString()).isEqualTo("TERMS_NOT_ACCEPTED");

        // The refusal comes before the code is used, so the same code still works once the terms are accepted.
        JsonNode ok = perform(post("/api/v1/auth/register"), body.formatted(phone, ",\"acceptTerms\":true"), 201);
        assertThat(ok.path("user").path("termsAccepted").asBoolean()).isTrue();
        var row = jdbc.queryForMap("SELECT terms_version, terms_accepted_at FROM users WHERE phone = ?", phone);
        assertThat(row.get("terms_version")).isEqualTo(props.legal().termsVersion());
        assertThat(row.get("terms_accepted_at")).isNotNull();
    }

    @Test
    void earlierAccountsAcceptTheTermsLater() throws Exception {
        TestUser u = register("Old Account");
        jdbc.update("UPDATE users SET terms_version = NULL, terms_accepted_at = NULL WHERE id = ?", u.id());
        assertThat(getJson("/api/v1/me", u.token(), 200).path("termsAccepted").asBoolean()).isFalse();

        JsonNode me = perform(post("/api/v1/me/accept-terms"), null, 200, u.token());
        assertThat(me.path("termsAccepted").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject("SELECT terms_version FROM users WHERE id = ?", String.class, u.id()))
                .isEqualTo(props.legal().termsVersion());

        // An older version counts as not accepted (the terms changed since).
        jdbc.update("UPDATE users SET terms_version = 'old' WHERE id = ?", u.id());
        assertThat(getJson("/api/v1/me", u.token(), 200).path("termsAccepted").asBoolean()).isFalse();
        perform(post("/api/v1/me/accept-terms"), null, 401);
    }

    @Test
    void legalPagesArePublicAndFilledIn() throws Exception {
        for (String page : new String[] {"/legal/terms", "/legal/privacy"}) {
            String html = mvc.perform(get(page)).andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(html).startsWith("<!DOCTYPE html>").contains("Grievance Officer").doesNotContain("{{");
        }
        String terms = mvc.perform(get("/legal/terms")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        // Refund rules on the page come from the same settings the server uses for refunds.
        assertThat(terms).contains(props.booking().fullRefundHoursBefore() + " hours or more before departure");
        assertThat(getJson("/api/v1/app/config", null, 200).path("termsVersion").asString())
                .isEqualTo(props.legal().termsVersion());
    }

    @Test
    void wrongOtpIsRejectedAndDuplicatePhoneConflicts() throws Exception {
        TestUser u = register("Ravi");
        // Same phone again -> 409 before any code is sent.
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + u.phone() + "\",\"purpose\":\"REGISTER\"}", 409);

        String phone = uniquePhone();
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + phone + "\",\"purpose\":\"REGISTER\"}", 200);
        JsonNode res = perform(post("/api/v1/auth/register"), """
                {"phone":"%s","fullName":"Mallory","password":"Password123","otpCode":"000000","acceptTerms":true}
                """.formatted(phone), 400);
        assertThat(res.path("code").asString()).isEqualTo("OTP_INVALID");
    }

    @Test
    void codesStopAtTheDailyLimitAndUnknownNumbersGetNoSms() throws Exception {
        // A reset for a number with no account must not make the app send a (paid) SMS.
        JsonNode reset = perform(post("/api/v1/auth/otp/send"),
                "{\"phone\":\"" + uniquePhone() + "\",\"purpose\":\"RESET_PASSWORD\"}", 200);
        assertThat(reset.path("sendSms").asBoolean()).isFalse();

        JsonNode ok = perform(post("/api/v1/auth/otp/send"),
                "{\"phone\":\"" + uniquePhone() + "\",\"purpose\":\"REGISTER\"}", 200);
        assertThat(ok.path("sendSms").asBoolean()).isTrue();

        // When the whole service has used today's codes, nobody gets another one.
        String dailyKey = "carpool:rl:" + PhoneVerificationService.dailyLimitKey();
        String before = redis.opsForValue().get(dailyKey);
        redis.opsForValue().set(dailyKey, "100000", Duration.ofHours(25));
        try {
            JsonNode res = perform(post("/api/v1/auth/otp/send"),
                    "{\"phone\":\"" + uniquePhone() + "\",\"purpose\":\"REGISTER\"}", 429);
            assertThat(res.path("code").asString()).isEqualTo("DAILY_SMS_LIMIT");
        } finally {
            if (before == null) {
                redis.delete(dailyKey);
            } else {
                redis.opsForValue().set(dailyKey, before, Duration.ofHours(25));
            }
        }
    }

    @Test
    void weakPasswordFailsValidation() throws Exception {
        JsonNode res = perform(post("/api/v1/auth/register"), """
                {"phone":"%s","fullName":"Test","password":"short","otpCode":"123456"}
                """.formatted(uniquePhone()), 400);
        assertThat(res.path("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(res.path("fieldErrors").has("password")).isTrue();
    }

    @Test
    void refreshTokenRotatesAndReuseRevokesEverything() throws Exception {
        String phone = register("Neha").phone();
        JsonNode login = perform(post("/api/v1/auth/login"), "{\"phone\":\"" + phone + "\",\"password\":\"Password123\"}", 200);
        String first = login.path("refreshToken").asString();

        JsonNode rotated = perform(post("/api/v1/auth/refresh"), "{\"refreshToken\":\"" + first + "\"}", 200);
        String second = rotated.path("refreshToken").asString();
        assertThat(second).isNotEqualTo(first);

        // Re-using the old token is treated as theft: it fails and the new one is revoked too.
        perform(post("/api/v1/auth/refresh"), "{\"refreshToken\":\"" + first + "\"}", 401);
        perform(post("/api/v1/auth/refresh"), "{\"refreshToken\":\"" + second + "\"}", 401);
    }

    @Test
    void adminApisRequireAdminRole() throws Exception {
        perform(get("/api/v1/me"), null, 401);
        perform(get("/api/v1/admin/stats"), null, 401);

        TestUser user = register("Normal User");
        perform(get("/api/v1/admin/stats"), null, 403, user.token());
        perform(get("/api/v1/admin/users"), null, 403, user.token());

        TestUser admin = admin();
        JsonNode stats = getJson("/api/v1/admin/stats", admin.token(), 200);
        assertThat(stats.path("totalUsers").asLong()).isGreaterThanOrEqualTo(2);
        getJson("/api/v1/admin/analytics?days=7", admin.token(), 200);
    }

    @Test
    void suspendedUserIsLockedOutImmediately() throws Exception {
        TestUser user = register("Suspend Me");
        TestUser admin = admin();
        perform(post("/api/v1/admin/users/" + user.id() + "/suspend"), "{\"reason\":\"Fraud reports\"}", 200, admin.token());

        // The still-unexpired access token no longer works, and login is refused.
        JsonNode res = perform(get("/api/v1/me"), null, 401, user.token());
        assertThat(res.path("code").asString()).isEqualTo("ACCOUNT_INACTIVE");
        perform(post("/api/v1/auth/login"), "{\"phone\":\"" + user.phone() + "\",\"password\":\"Password123\"}", 403);

        // Admin action is in the audit log.
        Integer logged = jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'USER_SUSPENDED' AND target_id = ?",
                Integer.class, user.id().toString());
        assertThat(logged).isEqualTo(1);
    }
}
