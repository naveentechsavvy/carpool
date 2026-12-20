package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Duration;

import com.carpooling.security.TokenService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class AccountDeletionTests extends IntegrationTestBase {

    @Test
    void adminDeleteErasesTheUserAndFreesThePhoneNumber() throws Exception {
        TestUser user = register("Delete Me");
        verifiedDriverWithVehicle(user, 3);
        TestUser admin = admin();

        perform(post("/api/v1/admin/users/" + user.id() + "/delete"), "{\"reason\":\"Test account\"}", 200, admin.token());

        // Logged out at once; the old phone and password no longer log in.
        perform(get("/api/v1/me"), null, 401, user.token());
        perform(post("/api/v1/auth/login"), "{\"phone\":\"" + user.phone() + "\",\"password\":\"Password123\"}", 401);

        // Personal data is gone; the row stays for past rides and payments.
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, user.id())).isEqualTo("DELETED");
        assertThat(jdbc.queryForObject("SELECT phone FROM users WHERE id = ?", String.class, user.id())).startsWith("DEL");
        assertThat(jdbc.queryForObject("SELECT full_name FROM user_profiles WHERE user_id = ?", String.class, user.id()))
                .isEqualTo("Deleted user");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM driver_verifications WHERE user_id = ?", Integer.class, user.id()))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM vehicles WHERE owner_id = ? AND active", Integer.class, user.id()))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'USER_DELETED' AND target_id = ?",
                Integer.class, user.id().toString())).isEqualTo(1);

        // The same number can sign up again as a new account (after the 1-minute resend wait).
        redis.delete("carpool:otp:cooldown:REGISTER:" + user.phone());
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + user.phone() + "\",\"purpose\":\"REGISTER\"}", 200);
        redis.opsForValue().set("carpool:otp:code:REGISTER:" + user.phone(), TokenService.sha256("123456"), Duration.ofMinutes(5));
        JsonNode again = perform(post("/api/v1/auth/register"), """
                {"phone":"%s","fullName":"New Me","password":"Password123","otpCode":"123456","acceptTerms":true}
                """.formatted(user.phone()), 201);
        assertThat(again.path("user").path("id").asString()).isNotEqualTo(user.id().toString());

        // A deleted account can't be deleted, suspended or reactivated again.
        perform(post("/api/v1/admin/users/" + user.id() + "/delete"), "{\"reason\":\"Again\"}", 409, admin.token());
        perform(post("/api/v1/admin/users/" + user.id() + "/activate"), null, 409, admin.token());
    }

    @Test
    void adminsCantBeDeletedAndOrdinaryUsersCantDelete() throws Exception {
        TestUser admin = admin();
        perform(post("/api/v1/admin/users/" + admin.id() + "/delete"), "{\"reason\":\"Oops\"}", 400, admin.token());

        TestUser a = register("Ordinary");
        TestUser b = register("Target");
        perform(post("/api/v1/admin/users/" + b.id() + "/delete"), "{\"reason\":\"Not allowed\"}", 403, a.token());
    }
}
