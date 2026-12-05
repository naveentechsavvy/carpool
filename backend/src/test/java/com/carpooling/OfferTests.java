package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Offers: admin-created promo codes that passengers apply before paying; the platform covers the discount. */
class OfferTests extends IntegrationTestBase {

    private static String code(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    /** A flat ₹50 offer unless {@code fields} say otherwise. */
    private String createOffer(TestUser admin, String code, String fields) throws Exception {
        String body = fields != null && fields.contains("discountType") ? fields
                : "\"discountType\":\"FLAT\",\"discountValue\":50" + (fields == null ? "" : "," + fields);
        return perform(post("/api/v1/admin/offers"), "{\"code\":\"%s\",\"title\":\"Test offer\",%s}".formatted(code, body),
                200, admin.token()).path("id").asString();
    }

    private String trip(TestUser driver, UUID vehicle) throws Exception {
        return perform(post("/api/v1/trips"), """
                {"vehicleId":"%s","origin":{"address":"Madurai","lat":9.9252,"lng":78.1198},
                 "destination":{"address":"Tiruchirappalli","lat":10.7905,"lng":78.7047},
                 "departureAt":"%s","seats":3,"pricePerSeat":300}
                """.formatted(vehicle, Instant.now().plus(90, ChronoUnit.MINUTES)), 201, driver.token())
                .path("id").asString();
    }

    /** A ₹300 booking the driver has accepted. */
    private String acceptedBooking(String tripId, TestUser driver, TestUser passenger) throws Exception {
        String booking = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, passenger.token())
                .path("id").asString();
        perform(post("/api/v1/bookings/" + booking + "/accept"), null, 200, driver.token());
        return booking;
    }

    /** What a successful Razorpay payment does (Razorpay is not configured in tests). */
    private void pay(String booking, TestUser passenger, int amount, int discount) {
        UUID paymentId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payments (id, booking_id, payer_id, amount, discount_amount, provider_order_id,
                                      provider_payment_id, status, paid_at)
                VALUES (?, ?::uuid, ?, ?, ?, ?, ?, 'PAID', now())
                """, paymentId, booking, passenger.id(), amount, discount, "order_" + UUID.randomUUID(),
                "pay_" + UUID.randomUUID());
        jdbc.update("UPDATE promo_redemptions SET status = 'USED', payment_id = ?, used_at = now() WHERE booking_id = ?::uuid",
                paymentId, booking);
    }

    @Test
    void applyRemoveAndLimits() throws Exception {
        TestUser admin = admin();
        TestUser driver = register("Offer Driver");
        TestUser passenger = register("Offer Passenger");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        String flat = code("FLAT");
        String pct = code("PCT");
        createOffer(admin, flat, null);
        createOffer(admin, pct, "\"discountType\":\"PERCENT\",\"discountValue\":20,\"maxDiscount\":40");

        // Listed on the Offers screen and usable.
        JsonNode list = getJson("/api/v1/offers", passenger.token(), 200);
        assertThat(list.path("offers").findValuesAsString("code")).contains(flat, pct);

        String tripId = trip(driver, vehicle);
        String booking = acceptedBooking(tripId, driver, passenger);

        // Flat ₹50 off ₹300; lower-case input works.
        JsonNode applied = perform(post("/api/v1/bookings/" + booking + "/offer"),
                "{\"code\":\"" + flat.toLowerCase() + "\"}", 200, passenger.token());
        assertThat(applied.path("discount").decimalValue()).isEqualByComparingTo("50");
        assertThat(applied.path("payable").decimalValue()).isEqualByComparingTo("250");

        // Switching to 20% (capped at ₹40) replaces it.
        applied = perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"" + pct + "\"}", 200, passenger.token());
        assertThat(applied.path("discount").decimalValue()).isEqualByComparingTo("40");
        assertThat(getJson("/api/v1/bookings/" + booking + "/offer", passenger.token(), 200).path("code").asString())
                .isEqualTo(pct);

        // Only the passenger can see or change it.
        perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"" + flat + "\"}", 404, driver.token());

        perform(delete("/api/v1/bookings/" + booking + "/offer"), null, 200, passenger.token());
        perform(get("/api/v1/bookings/" + booking + "/offer"), null, 204, passenger.token());

        // Use the flat code once; the default limit is one use per person.
        perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"" + flat + "\"}", 200, passenger.token());
        pay(booking, passenger, 250, 50);
        perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"" + pct + "\"}", 409, passenger.token());

        String second = acceptedBooking(trip(driver, vehicle), driver, passenger);
        JsonNode error = perform(post("/api/v1/bookings/" + second + "/offer"), "{\"code\":\"" + flat + "\"}", 400,
                passenger.token());
        assertThat(error.path("message").asString()).contains("already used");

        JsonNode after = getJson("/api/v1/offers", passenger.token(), 200);
        assertThat(after.path("offers").findValuesAsString("code")).doesNotContain(flat);
        assertThat(after.path("totalSaved").decimalValue()).isEqualByComparingTo("50");
        assertThat(after.path("offersUsed").asInt()).isEqualTo(1);

        // Admin sees the usage.
        JsonNode rows = getJson("/api/v1/admin/offers", admin.token(), 200);
        for (JsonNode r : rows) {
            if (r.path("code").asString().equals(flat)) {
                assertThat(r.path("used").asInt()).isEqualTo(1);
                assertThat(r.path("totalDiscount").decimalValue()).isEqualByComparingTo("50");
            }
        }
    }

    @Test
    void rulesFirstRideVehicleMinFareHiddenAndPaused() throws Exception {
        TestUser admin = admin();
        TestUser driver = register("Rules Driver");
        TestUser passenger = register("Rules Passenger");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        String first = code("FIRST");
        String bike = code("BIKE");
        String big = code("BIG");
        String hidden = code("SECRET");
        createOffer(admin, first, "\"firstRideOnly\":true");
        createOffer(admin, bike, "\"vehicleKind\":\"BIKE\"");
        createOffer(admin, big, "\"minFare\":500");
        String hiddenId = createOffer(admin, hidden, "\"showInApp\":false");

        String booking = acceptedBooking(trip(driver, vehicle), driver, passenger);
        perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"" + bike + "\"}", 400, passenger.token());
        perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"" + big + "\"}", 400, passenger.token());
        perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"NOSUCHCODE1\"}", 400, passenger.token());

        // Hidden codes are not listed but work for people who know them.
        assertThat(getJson("/api/v1/offers", passenger.token(), 200).path("offers").findValuesAsString("code"))
                .doesNotContain(hidden);
        assertThat(perform(post("/api/v1/offers/check"), "{\"code\":\"" + hidden + "\"}", 200, passenger.token())
                .path("available").asBoolean()).isTrue();

        // Paused codes stop working.
        perform(post("/api/v1/admin/offers/" + hiddenId + "/active"), "{\"active\":false}", 200, admin.token());
        perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"" + hidden + "\"}", 400, passenger.token());

        // First-ride code works now, not after a paid ride.
        perform(post("/api/v1/bookings/" + booking + "/offer"), "{\"code\":\"" + first + "\"}", 200, passenger.token());
        perform(delete("/api/v1/bookings/" + booking + "/offer"), null, 200, passenger.token());
        pay(booking, passenger, 300, 0);
        String later = acceptedBooking(trip(driver, vehicle), driver, passenger);
        JsonNode error = perform(post("/api/v1/bookings/" + later + "/offer"), "{\"code\":\"" + first + "\"}", 400,
                passenger.token());
        assertThat(error.path("message").asString()).contains("first ride");

        // Only admins manage offers.
        perform(post("/api/v1/admin/offers"), """
                {"code":"%s","title":"x","discountType":"FLAT","discountValue":10,"active":true}
                """.formatted(code("NO")), 403, passenger.token());
    }

    @Test
    void driverEarnsOnTheFullFare() throws Exception {
        TestUser driver = register("Full Fare Driver");
        TestUser passenger = register("Full Fare Passenger");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        String tripId = trip(driver, vehicle);
        String booking = acceptedBooking(tripId, driver, passenger);
        pay(booking, passenger, 250, 50); // the passenger paid ₹250 with ₹50 off
        perform(post("/api/v1/trips/" + tripId + "/start"), null, 200, driver.token());
        perform(post("/api/v1/trips/" + tripId + "/complete"), null, 200, driver.token());

        JsonNode earning = getJson("/api/v1/driver/earnings", driver.token(), 200).path("items").get(0);
        assertThat(earning.path("gross").decimalValue()).isEqualByComparingTo("300");
    }
}
