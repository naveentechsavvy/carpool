package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Free rides, then commission; subscription keeps 100%; weekly payouts. Passengers never pay a plan. */
class DriverPlanTests extends IntegrationTestBase {

    /** Publishes a Madurai → Trichy trip, books one paid seat (₹300), and completes it. */
    private String paidCompletedTrip(TestUser driver, TestUser passenger, UUID vehicle) throws Exception {
        String tripId = perform(post("/api/v1/trips"), """
                {"vehicleId":"%s","origin":{"address":"Madurai","lat":9.9252,"lng":78.1198},
                 "destination":{"address":"Tiruchirappalli","lat":10.7905,"lng":78.7047},
                 "departureAt":"%s","seats":3,"pricePerSeat":300}
                """.formatted(vehicle, Instant.now().plus(90, ChronoUnit.MINUTES)), 201, driver.token())
                .path("id").asString();
        String booking = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, passenger.token())
                .path("id").asString();
        perform(post("/api/v1/bookings/" + booking + "/accept"), null, 200, driver.token());
        // The passenger paid online (Razorpay is not configured in tests, so record the paid payment directly).
        jdbc.update("""
                INSERT INTO payments (id, booking_id, payer_id, amount, provider_order_id, provider_payment_id, status, paid_at)
                VALUES (?, ?::uuid, ?, 300, ?, ?, 'PAID', now())
                """, UUID.randomUUID(), booking, passenger.id(), "order_" + UUID.randomUUID(), "pay_" + UUID.randomUUID());
        perform(post("/api/v1/trips/" + tripId + "/start"), null, 200, driver.token());
        perform(post("/api/v1/trips/" + tripId + "/complete"), null, 200, driver.token());
        return tripId;
    }

    private JsonNode plan(TestUser u) throws Exception {
        return getJson("/api/v1/driver/plan", u.token(), 200);
    }

    @Test
    void freeRidesThenCommissionThenSubscriptionAndPayout() throws Exception {
        TestUser admin = admin();
        JsonNode original = getJson("/api/v1/admin/plan-settings", admin.token(), 200);
        try {
            perform(put("/api/v1/admin/plan-settings"),
                    "{\"freeRides\":1,\"commissionPercent\":10,\"priceMonthly\":99,\"priceYearly\":999}", 200, admin.token());

            TestUser driver = register("Driver Plan");
            TestUser passenger = register("Passenger Plan");
            UUID vehicle = verifiedDriverWithVehicle(driver, 5);

            JsonNode fresh = plan(driver);
            assertThat(fresh.path("freeRidesLeft").asLong()).isEqualTo(1);
            assertThat(fresh.path("commissionPercentNow").decimalValue()).isZero();

            // Ride 1 is free: the driver keeps 100%.
            paidCompletedTrip(driver, passenger, vehicle);
            // Ride 2 is past the free rides and not subscribed: 10% commission.
            paidCompletedTrip(driver, passenger, vehicle);

            JsonNode afterTwo = plan(driver);
            assertThat(afterTwo.path("completedRides").asLong()).isEqualTo(2);
            assertThat(afterTwo.path("freeRidesLeft").asLong()).isZero();
            assertThat(afterTwo.path("commissionPercentNow").decimalValue()).isEqualByComparingTo("10");
            assertThat(afterTwo.path("pendingAmount").decimalValue()).isEqualByComparingTo("570"); // 300 + 270

            JsonNode earnings = getJson("/api/v1/driver/earnings", driver.token(), 200).path("items");
            assertThat(earnings.findValuesAsString("reason")).containsExactlyInAnyOrder("FREE_RIDE", "COMMISSION");

            // Subscribing (here: a gift from the admin) brings it back to 100%.
            perform(post("/api/v1/admin/drivers/" + driver.id() + "/gift-subscription"),
                    "{\"days\":30,\"note\":\"test\"}", 200, admin.token());
            JsonNode subscribed = plan(driver);
            assertThat(subscribed.path("subscribed").asBoolean()).isTrue();
            assertThat(subscribed.path("commissionPercentNow").decimalValue()).isZero();
            paidCompletedTrip(driver, passenger, vehicle);
            assertThat(plan(driver).path("pendingAmount").decimalValue()).isEqualByComparingTo("870");

            // Paying online needs Razorpay keys; without them the app gets a clear message.
            perform(post("/api/v1/driver/subscription/order"), "{\"plan\":\"MONTHLY\"}", 503, driver.token());

            // Payout details: UPI only, validated.
            perform(put("/api/v1/driver/payout-details"), "{\"upiId\":\"not a upi\",\"accountName\":\"Driver Plan\"}",
                    400, driver.token());
            perform(put("/api/v1/driver/payout-details"), "{\"upiId\":\"driverplan@okaxis\",\"accountName\":\"Driver Plan\"}",
                    200, driver.token());

            // The admin sees what's due and records the weekly UPI payout.
            JsonNode due = getJson("/api/v1/admin/payouts/due", admin.token(), 200);
            JsonNode mine = null;
            for (JsonNode d : due) {
                if (d.path("driver").path("id").asString().equals(driver.id().toString())) {
                    mine = d;
                }
            }
            assertThat(mine).isNotNull();
            assertThat(mine.path("amount").decimalValue()).isEqualByComparingTo("870");
            assertThat(mine.path("upiId").asString()).isEqualTo("driverplan@okaxis");

            perform(post("/api/v1/admin/payouts"),
                    "{\"driverId\":\"%s\",\"reference\":\"UTR123456\"}".formatted(driver.id()), 200, admin.token());
            JsonNode paid = plan(driver);
            assertThat(paid.path("pendingAmount").decimalValue()).isZero();
            assertThat(paid.path("paidOutAmount").decimalValue()).isEqualByComparingTo("870");
            // Nothing left to pay twice.
            perform(post("/api/v1/admin/payouts"),
                    "{\"driverId\":\"%s\",\"reference\":\"UTR999\"}".formatted(driver.id()), 409, admin.token());

            // Passengers and drivers can't touch admin settings.
            getJson("/api/v1/admin/plan-settings", driver.token(), 403);
        } finally {
            perform(put("/api/v1/admin/plan-settings"), json.writeValueAsString(original), 200, admin.token());
        }
    }
}
