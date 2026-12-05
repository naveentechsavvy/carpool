package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Registration, login, token rotation and role-based access control. */
class AuthAndSecurityTests extends IntegrationTestBase {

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
    void wrongOtpIsRejectedAndDuplicatePhoneConflicts() throws Exception {
        TestUser u = register("Ravi");
        // Same phone again -> 409 before any code is sent.
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + u.phone() + "\",\"purpose\":\"REGISTER\"}", 409);

        String phone = uniquePhone();
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + phone + "\",\"purpose\":\"REGISTER\"}", 200);
        JsonNode res = perform(post("/api/v1/auth/register"), """
                {"phone":"%s","fullName":"Mallory","password":"Password123","otpCode":"000000"}
                """.formatted(phone), 400);
        assertThat(res.path("code").asString()).isEqualTo("OTP_INVALID");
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
