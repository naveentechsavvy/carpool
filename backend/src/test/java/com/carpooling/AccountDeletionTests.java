package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import com.carpooling.security.TokenService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class AccountDeletionTests extends IntegrationTestBase {

    private static final String SELF_DELETE = "/api/v1/me/delete";

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void userDeletesTheirOwnAccountAndPersonalDataIsErased() throws Exception {
        TestUser user = register("Delete Me Myself");
        UUID vehicle = verifiedDriverWithVehicle(user, 4);
        jdbc.update("""
                INSERT INTO vehicle_documents (id, vehicle_id, document_type, object_key, content_type, size_bytes)
                VALUES (?, ?, 'PHOTO', 'test/photo.jpg', 'image/jpeg', 1000)
                """, UUID.randomUUID(), vehicle);
        jdbc.update("INSERT INTO emergency_contacts (id, user_id, name, phone) VALUES (?, ?, 'Amma', '+919811111111')",
                UUID.randomUUID(), user.id());
        jdbc.update("INSERT INTO driver_payout_details (driver_id, upi_id, account_name) VALUES (?, 'me@upi', 'Delete Me')",
                user.id());

        perform(post(SELF_DELETE), "{\"password\":\"Password123\",\"confirm\":\"DELETE\"}", 200, user.token());

        Map<String, Object> row = jdbc.queryForMap("SELECT phone, email, status, deleted_at FROM users WHERE id = ?", user.id());
        assertThat(row.get("status")).isEqualTo("DELETED");
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("email")).isNull();
        assertThat((String) row.get("phone")).startsWith("DEL").isNotEqualTo(user.phone());
        assertThat(jdbc.queryForObject("SELECT full_name FROM user_profiles WHERE user_id = ?", String.class, user.id()))
                .isEqualTo("Deleted user");
        assertThat(count("SELECT count(*) FROM driver_verifications WHERE user_id = ?", user.id())).isZero();
        assertThat(count("SELECT count(*) FROM vehicle_documents WHERE vehicle_id = ?", vehicle)).isZero();
        assertThat(count("SELECT count(*) FROM emergency_contacts WHERE user_id = ?", user.id())).isZero();
        assertThat(count("SELECT count(*) FROM driver_payout_details WHERE driver_id = ?", user.id())).isZero();
        // The vehicle row stays for past trips but no longer holds the number plate.
        assertThat(jdbc.queryForObject("SELECT registration_number FROM vehicles WHERE id = ?", String.class, vehicle))
                .startsWith("DEL-");
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'USER_DELETED_SELF' AND target_id = ?",
                user.id().toString())).isEqualTo(1);

        // Logged out at once, and the old phone and password no longer log in.
        perform(get("/api/v1/me"), null, 401, user.token());
        perform(post("/api/v1/auth/login"), "{\"phone\":\"" + user.phone() + "\",\"password\":\"Password123\"}", 401);
    }

    @Test
    void selfDeletionNeedsThePasswordAndTheWordDelete() throws Exception {
        TestUser user = register("Careful User");

        JsonNode wrong = perform(post(SELF_DELETE), "{\"password\":\"wrong-pass1\",\"confirm\":\"DELETE\"}", 400, user.token());
        assertThat(wrong.path("code").asString()).isEqualTo("WRONG_PASSWORD");
        JsonNode unconfirmed = perform(post(SELF_DELETE), "{\"password\":\"Password123\",\"confirm\":\"yes\"}", 400, user.token());
        assertThat(unconfirmed.path("code").asString()).isEqualTo("CONFIRMATION_REQUIRED");

        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, user.id())).isEqualTo("ACTIVE");
    }

    @Test
    void unpaidEarningsBlockSelfDeletion() throws Exception {
        TestUser driver = register("Unpaid Driver");
        UUID vehicle = verifiedDriverWithVehicle(driver, 4);
        UUID trip = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO trips (id, driver_id, vehicle_id, origin_address, origin_lat, origin_lng, destination_address,
                                   destination_lat, destination_lng, departure_at, seats_total, seats_available,
                                   price_per_seat, status)
                VALUES (?, ?, ?, 'A', 12.9, 77.5, 'B', 13.0, 77.6, now() - interval '1 day', 3, 3, 100, 'COMPLETED')
                """, trip, driver.id(), vehicle);
        TestUser passenger = register("Paying Passenger");
        UUID booking = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO bookings (id, trip_id, passenger_id, seats, pickup_address, pickup_lat, pickup_lng,
                                      dropoff_address, dropoff_lat, dropoff_lng, price_per_seat, total_amount, status)
                VALUES (?, ?, ?, 1, 'A', 12.9, 77.5, 'B', 13.0, 77.6, 100, 100, 'COMPLETED')
                """, booking, trip, passenger.id());
        jdbc.update("""
                INSERT INTO driver_earnings (id, booking_id, trip_id, driver_id, gross, commission_percent, commission, net, reason)
                VALUES (?, ?, ?, ?, 100, 0, 0, 100, 'FREE_RIDE')
                """, UUID.randomUUID(), booking, trip, driver.id());

        JsonNode res = perform(post(SELF_DELETE), "{\"password\":\"Password123\",\"confirm\":\"DELETE\"}", 409, driver.token());
        assertThat(res.path("code").asString()).isEqualTo("UNPAID_EARNINGS");
    }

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
