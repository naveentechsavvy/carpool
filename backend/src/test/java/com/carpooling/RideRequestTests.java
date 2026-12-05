package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Two-way matching: passenger posts a "ride needed", driver sees and invites, passenger accepts. */
class RideRequestTests extends IntegrationTestBase {

    // MG Road -> Electronic City; passenger points lie on the (straight-line) route at 25% and 75%.
    private static final double[] START = {12.9756, 77.6050};
    private static final double[] END = {12.8452, 77.6602};
    private static final double[] QUARTER = {12.9430, 77.6188};
    private static final double[] THREE_QUARTERS = {12.8778, 77.6464};

    private String postRequest(TestUser p, Instant from, Instant to, int seats, int expected) throws Exception {
        JsonNode res = perform(post("/api/v1/ride-requests"), """
                {"origin":{"address":"12, 5th Cross, Koramangala, Bengaluru, Karnataka, 560095, India","lat":%s,"lng":%s},
                 "destination":{"address":"Bommanahalli, Bengaluru","lat":%s,"lng":%s},
                 "earliestDeparture":"%s","latestDeparture":"%s","seats":%d,"note":"One small bag"}
                """.formatted(QUARTER[0], QUARTER[1], THREE_QUARTERS[0], THREE_QUARTERS[1], from, to, seats),
                expected, p.token());
        return res.path("id").asString();
    }

    private String createTrip(TestUser driver, int seats) throws Exception {
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        return perform(post("/api/v1/trips"), """
                {"vehicleId":"%s","origin":{"address":"MG Road","lat":%s,"lng":%s},
                 "destination":{"address":"Electronic City","lat":%s,"lng":%s},
                 "departureAt":"%s","seats":%d,"pricePerSeat":120}
                """.formatted(vehicle, START[0], START[1], END[0], END[1],
                Instant.now().plus(90, ChronoUnit.MINUTES), seats), 201, driver.token()).path("id").asString();
    }

    @Test
    void passengerPostsDriverInvitesPassengerAccepts() throws Exception {
        TestUser passenger = register("Priya Sharma");
        TestUser driver = register("Dev Kumar");
        Instant now = Instant.now();

        // Posted before any trip exists: nothing matches yet.
        String requestId = postRequest(passenger, now.plus(60, ChronoUnit.MINUTES), now.plus(180, ChronoUnit.MINUTES), 2, 201);
        assertThat(getJson("/api/v1/ride-requests/mine", passenger.token(), 200).get(0).path("matchingTrips").asInt())
                .isZero();

        // The driver publishes a trip that passes both points inside her window: she is alerted.
        String tripId = createTrip(driver, 3);
        JsonNode notes = getJson("/api/v1/notifications", passenger.token(), 200);
        assertThat(notes.path("items").findValuesAsString("type")).contains("RIDE_MATCH");
        assertThat(getJson("/api/v1/ride-requests/" + requestId + "/matching-trips", passenger.token(), 200)
                .findValuesAsString("id")).contains(tripId);

        // The driver sees her on "people going your way": first name and area only, no exact address.
        JsonNode matches = getJson("/api/v1/trips/" + tripId + "/matching-passengers", driver.token(), 200);
        JsonNode m = matches.get(0);
        assertThat(m.path("requestId").asString()).isEqualTo(requestId);
        assertThat(m.path("passenger").path("fullName").asString()).isEqualTo("Priya");
        assertThat(m.path("pickupArea").asString()).isEqualTo("Koramangala, Bengaluru");
        assertThat(m.toString()).doesNotContain("5th Cross").doesNotContain("560095");
        // Only the trip's own driver can list them.
        perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                "/api/v1/trips/" + tripId + "/matching-passengers"), null, 404, passenger.token());

        // Invite once; a second invite for the same pair is refused.
        perform(post("/api/v1/trips/" + tripId + "/invites"), "{\"rideRequestId\":\"" + requestId + "\",\"message\":\"Hop in!\"}",
                201, driver.token());
        JsonNode dup = perform(post("/api/v1/trips/" + tripId + "/invites"), "{\"rideRequestId\":\"" + requestId + "\"}",
                409, driver.token());
        assertThat(dup.path("code").asString()).isEqualTo("ALREADY_INVITED");

        JsonNode mine = getJson("/api/v1/ride-requests/mine", passenger.token(), 200).get(0);
        JsonNode invite = mine.path("invites").get(0);
        assertThat(invite.path("status").asString()).isEqualTo("PENDING");
        assertThat(invite.path("trip").path("id").asString()).isEqualTo(tripId);

        // Accepting books 2 seats immediately (3 -> 1) and marks the request matched.
        JsonNode accepted = perform(post("/api/v1/invites/" + invite.path("id").asString() + "/accept"), null, 200,
                passenger.token());
        String bookingId = accepted.path("bookingId").asString();
        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?::uuid", String.class, bookingId))
                .isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("SELECT seats_available FROM trips WHERE id = ?::uuid", Integer.class, tripId))
                .isEqualTo(1);
        assertThat(getJson("/api/v1/ride-requests/mine", passenger.token(), 200).get(0).path("status").asString())
                .isEqualTo("MATCHED");
        assertThat(getJson("/api/v1/notifications", driver.token(), 200).path("items").findValuesAsString("type"))
                .contains("INVITE_ACCEPTED");
        perform(post("/api/v1/invites/" + invite.path("id").asString() + "/accept"), null, 409, passenger.token());

        // Matched requests no longer show up for drivers.
        assertThat(getJson("/api/v1/trips/" + tripId + "/matching-passengers", driver.token(), 200)
                .findValuesAsString("requestId")).doesNotContain(requestId);
    }

    @Test
    void windowRulesAndDecline() throws Exception {
        TestUser passenger = register("Anu");
        TestUser driver = register("Ravi");
        Instant now = Instant.now();

        // Windows longer than 3 hours, or in the past, are refused.
        postRequest(passenger, now.plus(1, ChronoUnit.HOURS), now.plus(5, ChronoUnit.HOURS), 1, 400);
        postRequest(passenger, now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), 1, 400);
        // Women-only requests need a verified woman.
        perform(post("/api/v1/ride-requests"), """
                {"origin":{"address":"A","lat":%s,"lng":%s},"destination":{"address":"B","lat":%s,"lng":%s},
                 "earliestDeparture":"%s","latestDeparture":"%s","seats":1,"womenOnly":true}
                """.formatted(QUARTER[0], QUARTER[1], THREE_QUARTERS[0], THREE_QUARTERS[1],
                now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS)), 403, passenger.token());

        // Same route, but she leaves 6-8 hours from now: the 90-minute trip does not match.
        String late = postRequest(passenger, now.plus(6, ChronoUnit.HOURS), now.plus(8, ChronoUnit.HOURS), 1, 201);
        String tripId = createTrip(driver, 3);
        assertThat(getJson("/api/v1/trips/" + tripId + "/matching-passengers", driver.token(), 200)
                .findValuesAsString("requestId")).doesNotContain(late);
        perform(post("/api/v1/trips/" + tripId + "/invites"), "{\"rideRequestId\":\"" + late + "\"}", 409, driver.token());
        perform(delete("/api/v1/ride-requests/" + late), null, 200, passenger.token());

        // A request that fits; she declines the invite and the driver is told.
        String fits = postRequest(passenger, now.plus(60, ChronoUnit.MINUTES), now.plus(150, ChronoUnit.MINUTES), 1, 201);
        perform(post("/api/v1/trips/" + tripId + "/invites"), "{\"rideRequestId\":\"" + fits + "\"}", 201, driver.token());
        String inviteId = getJson("/api/v1/ride-requests/mine", passenger.token(), 200).get(0)
                .path("invites").get(0).path("id").asString();
        perform(post("/api/v1/invites/" + inviteId + "/decline"), null, 200, passenger.token());
        assertThat(getJson("/api/v1/notifications", driver.token(), 200).path("items").findValuesAsString("type"))
                .contains("INVITE_DECLINED");
        assertThat(jdbc.queryForObject("SELECT seats_available FROM trips WHERE id = ?::uuid", Integer.class, tripId))
                .isEqualTo(3);
    }
}
