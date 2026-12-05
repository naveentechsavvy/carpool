package com.carpooling;

import com.carpooling.security.TokenService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Email: verify with a code, then log in or reset the password with it. */
class EmailVerificationTests extends IntegrationTestBase {

    /** The dev provider logs the code; here we replace its stored hash with a known code. */
    private void knownCode(String purpose, String email, String code) {
        redis.opsForValue().set("carpool:emailcode:code:" + purpose + ":" + email.toLowerCase(),
                TokenService.sha256(code), Duration.ofMinutes(5));
    }

    private JsonNode login(String body, int expected) throws Exception {
        return perform(post("/api/v1/auth/login"), body, expected);
    }

    @Test
    void verifiedEmailCanLogInAndResetThePassword() throws Exception {
        TestUser u = register("Email User");
        String email = "rider" + u.phone().substring(5) + "@Example.com";
        perform(put("/api/v1/me"), "{\"fullName\":\"Email User\",\"email\":\"%s\"}".formatted(email), 200, u.token());
        assertThat(getJson("/api/v1/me", u.token(), 200).path("emailVerified").asBoolean()).isFalse();

        // Not verified yet: the email can't be used to log in (phone still works).
        JsonNode notYet = login("{\"email\":\"%s\",\"password\":\"Password123\"}".formatted(email), 401);
        assertThat(notYet.path("code").asString()).isEqualTo("EMAIL_NOT_VERIFIED");
        login("{\"phone\":\"%s\",\"password\":\"Password123\"}".formatted(u.phone()), 200);

        // Send and enter the code.
        perform(post("/api/v1/me/email/send-code"), null, 200, u.token());
        knownCode("VERIFY_EMAIL", email, "654321");
        JsonNode wrong = perform(post("/api/v1/me/email/verify"), "{\"code\":\"111111\"}", 400, u.token());
        assertThat(wrong.path("code").asString()).isEqualTo("EMAIL_CODE_INVALID");
        JsonNode me = perform(post("/api/v1/me/email/verify"), "{\"code\":\"654321\"}", 200, u.token());
        assertThat(me.path("emailVerified").asBoolean()).isTrue();

        // Log in with the email, in any letter case; a wrong password is still refused.
        login("{\"email\":\"%s\",\"password\":\"Password123\"}".formatted(email.toUpperCase()), 200);
        assertThat(login("{\"email\":\"%s\",\"password\":\"Wrong12345\"}".formatted(email), 401)
                .path("code").asString()).isEqualTo("INVALID_CREDENTIALS");

        // Forgot password by email.
        perform(post("/api/v1/auth/password/email-code"), "{\"email\":\"%s\"}".formatted(email), 200);
        knownCode("RESET_PASSWORD", email, "246810");
        perform(post("/api/v1/auth/password/reset-by-email"),
                "{\"email\":\"%s\",\"code\":\"246810\",\"newPassword\":\"NewPassword456\"}".formatted(email), 200);
        login("{\"email\":\"%s\",\"password\":\"NewPassword456\"}".formatted(email), 200);

        // Changing the email makes it unverified again; the old one no longer logs in.
        String other = "new" + email;
        JsonNode changed = perform(put("/api/v1/me"),
                "{\"fullName\":\"Email User\",\"email\":\"%s\"}".formatted(other), 200, u.token());
        assertThat(changed.path("emailVerified").asBoolean()).isFalse();
        login("{\"email\":\"%s\",\"password\":\"NewPassword456\"}".formatted(email), 401);
    }

    @Test
    void unknownEmailsGiveTheSameAnswer() throws Exception {
        // Forgot password never reveals whether an email is registered.
        JsonNode r = perform(post("/api/v1/auth/password/email-code"), "{\"email\":\"nobody@example.com\"}", 200);
        assertThat(r.path("message").asString()).contains("If this email is registered");
        assertThat(login("{\"email\":\"nobody@example.com\",\"password\":\"Password123\"}", 401)
                .path("code").asString()).isEqualTo("INVALID_CREDENTIALS");
        // Neither phone nor email given.
        login("{\"password\":\"Password123\"}", 400);
    }
}
