package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Bike pooling: two-wheeler licence approval, bike rules, filters, pickup code and plate check, bike plan. */
class BikePoolingTests extends IntegrationTestBase {

    // Hitech City -> Ameerpet, Hyderabad (~8 km; a route no other test uses).
    private static final String ROUTE = """
            "origin":{"address":"Hitech City, Hyderabad","lat":17.4435,"lng":78.3772},
            "destination":{"address":"Ameerpet, Hyderabad","lat":17.4375,"lng":78.4482}""";

    /** A rider whose licence is approved for cars only, with an approved bike. */
    private UUID riderWithBike(TestUser u) {
        jdbc.update("""
                INSERT INTO driver_verifications (id, user_id, licence_number, licence_expiry, document_key, document_type,
                                                  status, covers_car, bike_status)
                VALUES (?, ?, 'TS0920200001234', current_date + 365, 'test/licence.jpg', 'image/jpeg', 'APPROVED', false, 'NONE')
                """, UUID.randomUUID(), u.id());
        UUID bike = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO vehicles (id, owner_id, vehicle_type, make, model, color, registration_number, seat_capacity, verification_status)
                VALUES (?, ?, 'BIKE', 'Honda', 'Activa', 'Grey', ?, 2, 'APPROVED')
                """, bike, u.id(), "TS" + (System.nanoTime() % 100000000L));
        return bike;
    }

    private String body(UUID vehicle, int seats, int price, boolean helmet, String route) {
        return """
                {"vehicleId":"%s",%s,"departureAt":"%s","seats":%d,"pricePerSeat":%d,
                 "preferences":{"spareHelmet":%s}}
                """.formatted(vehicle, route, Instant.now().plus(90, ChronoUnit.MINUTES), seats, price, helmet);
    }

    @Test
    void bikeRideFromApprovalToStart() throws Exception {
        TestUser rider = register("Bike Rider");
        TestUser passenger = register("Bike Passenger");
        TestUser admin = admin();
        UUID bike = riderWithBike(rider);

        // Licence not yet approved for two-wheelers: no bike rides.
        perform(post("/api/v1/trips"), body(bike, 1, 20, true, ROUTE), 403, rider.token());

        // The rider asks for bike approval; it appears in the admin's pending list; the admin approves.
        JsonNode lic = perform(post("/api/v1/driver/verification/bike"), null, 200, rider.token());
        assertThat(lic.path("bikeStatus").asString()).isEqualTo("PENDING");
        JsonNode pending = getJson("/api/v1/admin/driver-verifications?status=PENDING", admin.token(), 200);
        String verificationId = null;
        for (JsonNode v : pending.path("items")) {
            if (v.path("user").path("id").asString().equals(rider.id().toString())) {
                verificationId = v.path("id").asString();
                assertThat(v.path("bikeStatus").asString()).isEqualTo("PENDING");
            }
        }
        assertThat(verificationId).isNotNull();
        perform(post("/api/v1/admin/driver-verifications/" + verificationId + "/bike/approve"), null, 200, admin.token());
        JsonNode me = getJson("/api/v1/me", rider.token(), 200).path("driver");
        assertThat(me.path("canRideBike").asBoolean()).isTrue();
        assertThat(me.path("canDriveCar").asBoolean()).isFalse();

        // Bike rules: one seat, price near fuel cost, short rides only.
        perform(post("/api/v1/trips"), body(bike, 2, 20, true, ROUTE), 400, rider.token());
        perform(post("/api/v1/trips"), body(bike, 1, 500, true, ROUTE), 400, rider.token());
        perform(post("/api/v1/trips"), body(bike, 1, 20, true, """
                "origin":{"address":"Hyderabad","lat":17.3850,"lng":78.4867},
                "destination":{"address":"Vijayawada","lat":16.5062,"lng":80.6480}"""), 400, rider.token());
        JsonNode trip = perform(post("/api/v1/trips"), body(bike, 1, 20, true, ROUTE), 201, rider.token());
        String tripId = trip.path("id").asString();
        assertThat(trip.path("vehicle").path("vehicleType").asString()).isEqualTo("BIKE");
        assertThat(trip.path("preferences").path("spareHelmet").asBoolean()).isTrue();

        // Filters: Bike and "spare helmet" find it; Car does not.
        String search = "/api/v1/trips/search?pickupLat=17.4435&pickupLng=78.3772&dropLat=17.4375&dropLng=78.4482";
        assertThat(getJson(search + "&vehicle=BIKE&helmet=true", passenger.token(), 200).path("items")
                .findValuesAsString("id")).contains(tripId);
        assertThat(getJson(search + "&vehicle=CAR", passenger.token(), 200).path("items")
                .findValuesAsString("id")).doesNotContain(tripId);

        // Booking: the passenger (only) sees a 4-digit pickup code once accepted.
        String booking = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, passenger.token())
                .path("id").asString();
        perform(post("/api/v1/bookings/" + booking + "/accept"), null, 200, rider.token());
        JsonNode mine = getJson("/api/v1/bookings/" + booking, passenger.token(), 200);
        String code = mine.path("pickupCode").asString();
        assertThat(code).matches("\\d{4}");
        JsonNode riderView = getJson("/api/v1/bookings/" + booking, rider.token(), 200);
        assertThat(riderView.path("pickupCode").asString("")).isEmpty(); // never shown to the rider

        // Plate check, then the ride starts only with the right code.
        assertThat(perform(post("/api/v1/bookings/" + booking + "/plate-check"), null, 200, passenger.token())
                .path("plateConfirmed").asBoolean()).isTrue();
        String wrong = code.equals("0000") ? "1111" : "0000";
        perform(post("/api/v1/trips/" + tripId + "/start"), "{\"pickupCode\":\"" + wrong + "\"}", 400, rider.token());
        perform(post("/api/v1/trips/" + tripId + "/start"), "{\"pickupCode\":\"" + code + "\"}", 200, rider.token());

        // A bike-only rider sees the cheaper bike plan.
        JsonNode plan = getJson("/api/v1/driver/plan", rider.token(), 200);
        assertThat(plan.path("bikeRider").asBoolean()).isTrue();
        assertThat(plan.path("priceMonthly").decimalValue()).isEqualByComparingTo("49");
        assertThat(plan.path("priceYearly").decimalValue()).isEqualByComparingTo("499");
    }
}
