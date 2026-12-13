package com.carpooling;

import com.carpooling.security.TokenService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Self-service account deletion (Google Play): personal data is erased, shared history is kept anonymously. */
class AccountDeletionTests extends IntegrationTestBase {

    private static final String DELETE = "/api/v1/me/delete";

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void deletingErasesPersonalDataAndFreesThePhoneNumber() throws Exception {
        TestUser user = register("Delete Me");
        UUID vehicle = verifiedDriverWithVehicle(user, 4);
        jdbc.update("""
                INSERT INTO vehicle_documents (id, vehicle_id, document_type, object_key, content_type, size_bytes)
                VALUES (?, ?, 'PHOTO', 'test/photo.jpg', 'image/jpeg', 1000)
                """, UUID.randomUUID(), vehicle);
        jdbc.update("INSERT INTO emergency_contacts (id, user_id, name, phone) VALUES (?, ?, 'Amma', '+919811111111')",
                UUID.randomUUID(), user.id());
        jdbc.update("INSERT INTO driver_payout_details (driver_id, upi_id, account_name) VALUES (?, 'me@upi', 'Delete Me')",
                user.id());

        perform(post(DELETE), "{\"password\":\"Password123\",\"confirm\":\"DELETE\"}", 200, user.token());

        Map<String, Object> row = jdbc.queryForMap("SELECT phone, email, status, deleted_at FROM users WHERE id = ?", user.id());
        assertThat(row.get("status")).isEqualTo("DELETED");
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("email")).isNull();
        assertThat((String) row.get("phone")).startsWith("del").isNotEqualTo(user.phone());
        assertThat(jdbc.queryForObject("SELECT full_name FROM user_profiles WHERE user_id = ?", String.class, user.id()))
                .isEqualTo("Deleted user");

        assertThat(count("SELECT count(*) FROM driver_verifications WHERE user_id = ?", user.id())).isZero();
        assertThat(count("SELECT count(*) FROM vehicle_documents WHERE vehicle_id = ?", vehicle)).isZero();
        assertThat(count("SELECT count(*) FROM emergency_contacts WHERE user_id = ?", user.id())).isZero();
        assertThat(count("SELECT count(*) FROM driver_payout_details WHERE driver_id = ?", user.id())).isZero();
        assertThat(count("SELECT count(*) FROM refresh_tokens WHERE user_id = ?", user.id())).isZero();
        // The vehicle row stays for past trips but no longer holds the number plate.
        assertThat(jdbc.queryForObject("SELECT registration_number FROM vehicles WHERE id = ?", String.class, vehicle))
                .startsWith("DEL-");

        // The old token stops working at once, and the old password no longer logs in.
        perform(get("/api/v1/me"), null, 401, user.token());
        perform(post("/api/v1/auth/login"), "{\"phone\":\"" + user.phone() + "\",\"password\":\"Password123\"}", 401);
        perform(get("/api/v1/users/" + user.id()), null, 404, admin().token());

        // The same phone number can sign up again as a brand-new account (skipping the resend cooldown
        // left over from the first sign-up a moment ago).
        redis.delete("carpool:otp:cooldown:REGISTER:" + user.phone());
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + user.phone() + "\",\"purpose\":\"REGISTER\"}", 200);
        redis.opsForValue().set("carpool:otp:code:REGISTER:" + user.phone(), TokenService.sha256("123456"),
                java.time.Duration.ofMinutes(5));
        JsonNode again = perform(post("/api/v1/auth/register"), """
                {"phone":"%s","fullName":"Fresh Start","password":"Password123","otpCode":"123456"}
                """.formatted(user.phone()), 201);
        assertThat(again.path("user").path("id").asString()).isNotEqualTo(user.id().toString());
    }

    @Test
    void deletionNeedsThePasswordAndTheWordDelete() throws Exception {
        TestUser user = register("Careful User");

        JsonNode wrong = perform(post(DELETE), "{\"password\":\"wrong-pass1\",\"confirm\":\"DELETE\"}", 400, user.token());
        assertThat(wrong.path("code").asString()).isEqualTo("WRONG_PASSWORD");
        JsonNode unconfirmed = perform(post(DELETE), "{\"password\":\"Password123\",\"confirm\":\"yes\"}", 400, user.token());
        assertThat(unconfirmed.path("code").asString()).isEqualTo("CONFIRMATION_REQUIRED");

        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, user.id())).isEqualTo("ACTIVE");
    }

    @Test
    void unpaidEarningsBlockDeletion() throws Exception {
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

        JsonNode res = perform(post(DELETE), "{\"password\":\"Password123\",\"confirm\":\"DELETE\"}", 409, driver.token());
        assertThat(res.path("code").asString()).isEqualTo("UNPAID_EARNINGS");
    }
}
