package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Repeat rides, saved routes with automatic requests, and live trip sharing. */
class CommuteFeaturesTests extends IntegrationTestBase {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    // Chennai Central -> Tambaram (a route no other test uses); passenger points at 25% and 75% of it.
    private static final String ROUTE = """
            "origin":{"address":"Chennai Central","lat":13.0827,"lng":80.2757},
            "destination":{"address":"Tambaram, Chennai","lat":12.9249,"lng":80.1000}""";
    // Gandhipuram -> Coimbatore Airport, used only by the saved-route test.
    private static final String ROUTE_CBE = """
            "origin":{"address":"Gandhipuram, Coimbatore","lat":11.0183,"lng":76.9661},
            "destination":{"address":"Coimbatore Airport","lat":11.0300,"lng":77.0434}""";

    private String tripBody(UUID vehicle, Instant departure, int seats) {
        return tripBody(vehicle, departure, seats, ROUTE);
    }

    private String tripBody(UUID vehicle, Instant departure, int seats, String route) {
        return "{\"vehicleId\":\"%s\",%s,\"departureAt\":\"%s\",\"seats\":%d,\"pricePerSeat\":150}"
                .formatted(vehicle, route, departure, seats);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void repeatRideCreatesEachDayAndCanBeStopped() throws Exception {
        TestUser driver = register("Repeat Driver");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        ZonedDateTime first = ZonedDateTime.now(IST).plusMinutes(90);
        int today = first.getDayOfWeek().getValue();
        int tomorrow = first.plusDays(1).getDayOfWeek().getValue();

        JsonNode s = perform(post("/api/v1/trip-series"), """
                {"trip":%s,"days":[%d,%d],"weeks":1,"timezone":"Asia/Kolkata"}
                """.formatted(tripBody(vehicle, first.toInstant(), 3), today, tomorrow), 201, driver.token());
        String seriesId = s.path("id").asString();
        assertThat(s.path("createdNow").asInt()).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM trips WHERE series_id = ?::uuid AND status = 'PUBLISHED'", seriesId)).isEqualTo(2);

        // Running the generator again never duplicates a day.
        perform(post("/api/v1/trip-series/" + seriesId + "/stop?cancelUnbooked=false"), null, 200, driver.token());
        assertThat(count("SELECT count(*) FROM trips WHERE series_id = ?::uuid", seriesId)).isEqualTo(2);

        // A second series, stopped with cancelUnbooked: its unbooked upcoming days are cancelled.
        JsonNode s2 = perform(post("/api/v1/trip-series"), """
                {"trip":%s,"days":[%d],"weeks":1}
                """.formatted(tripBody(vehicle, first.plusMinutes(30).toInstant(), 2), today), 201, driver.token());
        perform(post("/api/v1/trip-series/" + s2.path("id").asString() + "/stop"), null, 200, driver.token());
        assertThat(count("SELECT count(*) FROM trips WHERE series_id = ?::uuid AND status = 'CANCELLED'",
                s2.path("id").asString())).isEqualTo(1);
        assertThat(getJson("/api/v1/trip-series/mine", driver.token(), 200).size()).isEqualTo(2);
    }

    @Test
    void savedRouteRequestsASeatAutomatically() throws Exception {
        TestUser driver = register("Commute Driver");
        TestUser passenger = register("Commute Passenger");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        Instant tomorrow10 = ZonedDateTime.now(IST).plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0).toInstant();

        // Saved before any ride exists: nothing yet.
        JsonNode route = perform(post("/api/v1/saved-routes"), """
                {"origin":{"address":"RS Puram","lat":11.021225,"lng":76.985425},
                 "destination":{"address":"Peelamedu","lat":11.027075,"lng":77.023975},
                 "days":[1,2,3,4,5,6,7],"leaveFrom":"09:00","leaveUntil":"12:00","seats":1}
                """, 201, passenger.token());
        assertThat(route.path("matchesFoundNow").asInt()).isZero();
        assertThat(route.path("autoRequest").asBoolean()).isTrue();

        // The driver publishes a fitting ride: a seat is requested for the passenger automatically.
        String tripId = perform(post("/api/v1/trips"), tripBody(vehicle, tomorrow10, 3, ROUTE_CBE), 201, driver.token())
                .path("id").asString();
        assertThat(count("SELECT count(*) FROM bookings WHERE trip_id = ?::uuid AND passenger_id = ? AND status = 'PENDING'",
                tripId, passenger.id())).isEqualTo(1);
        assertThat(getJson("/api/v1/notifications", passenger.token(), 200).path("items").findValuesAsString("type"))
                .contains("AUTO_REQUESTED");
        assertThat(getJson("/api/v1/notifications", driver.token(), 200).path("items").findValuesAsString("type"))
                .contains("BOOKING_REQUESTED");
        assertThat(getJson("/api/v1/saved-routes/mine", passenger.token(), 200).get(0).path("requestsSent").asInt())
                .isEqualTo(1);

        // A ride outside the time window (6 PM) is not requested.
        Instant tomorrow18 = tomorrow10.plus(8, ChronoUnit.HOURS);
        String late = perform(post("/api/v1/trips"), tripBody(vehicle, tomorrow18, 3, ROUTE_CBE), 201, driver.token())
                .path("id").asString();
        assertThat(count("SELECT count(*) FROM bookings WHERE trip_id = ?::uuid", late)).isZero();

        // Switching auto request off: a second passenger's route only alerts.
        TestUser other = register("Alert Only");
        JsonNode alertRoute = perform(post("/api/v1/saved-routes"), """
                {"origin":{"address":"RS Puram","lat":11.021225,"lng":76.985425},
                 "destination":{"address":"Peelamedu","lat":11.027075,"lng":77.023975},
                 "days":[1,2,3,4,5,6,7],"leaveFrom":"09:00","leaveUntil":"12:00","seats":1,"autoRequest":false}
                """, 201, other.token());
        assertThat(alertRoute.path("matchesFoundNow").asInt()).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM bookings WHERE passenger_id = ?", other.id())).isZero();
        assertThat(getJson("/api/v1/notifications", other.token(), 200).path("items").findValuesAsString("type"))
                .contains("RIDE_MATCH");

        // Windows longer than 3 hours are refused.
        perform(post("/api/v1/saved-routes"), """
                {"origin":{"address":"A","lat":13.04325,"lng":80.231775},"destination":{"address":"B","lat":12.96435,"lng":80.143925},
                 "days":[1],"leaveFrom":"06:00","leaveUntil":"10:00","seats":1}
                """, 400, other.token());
    }

    @Test
    void returnTripIsSavedPausedAndDeletedTogether() throws Exception {
        TestUser driver = register("Return Driver");
        TestUser passenger = register("Return Passenger");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        ZonedDateTime tomorrow = ZonedDateTime.now(IST).plusDays(1).withMinute(0).withSecond(0).withNano(0);
        // Katpadi -> CMC Vellore (a route no other test uses).
        String toWork = """
                "origin":{"address":"Katpadi, Vellore","lat":12.9718,"lng":79.1376},
                "destination":{"address":"CMC Hospital, Vellore","lat":12.9249,"lng":79.1353}""";
        String toHome = """
                "origin":{"address":"CMC Hospital, Vellore","lat":12.9249,"lng":79.1353},
                "destination":{"address":"Katpadi, Vellore","lat":12.9718,"lng":79.1376}""";

        JsonNode going = perform(post("/api/v1/saved-routes"), """
                {%s,"days":[1,2,3,4,5,6,7],"leaveFrom":"09:00","leaveUntil":"12:00","seats":1,
                 "returnTrip":{"leaveFrom":"17:00","leaveUntil":"20:00"}}
                """.formatted(toWork), 201, passenger.token());
        String pairId = going.path("pairId").asString();
        assertThat(pairId).isNotBlank();

        JsonNode mine = getJson("/api/v1/saved-routes/mine", passenger.token(), 200);
        assertThat(mine.size()).isEqualTo(2);
        assertThat(mine.findValuesAsString("pairId")).containsOnly(pairId);
        JsonNode back = mine.get(0).path("id").asString().equals(going.path("id").asString()) ? mine.get(1) : mine.get(0);
        assertThat(back.path("origin").path("address").asString()).isEqualTo("CMC Hospital, Vellore");
        assertThat(back.path("leaveFrom").asString()).isEqualTo("17:00");

        // An evening ride home is requested automatically, just like the morning one.
        String evening = perform(post("/api/v1/trips"), tripBody(vehicle, tomorrow.withHour(18).toInstant(), 3, toHome),
                201, driver.token()).path("id").asString();
        assertThat(count("SELECT count(*) FROM bookings WHERE trip_id = ?::uuid AND passenger_id = ? AND status = 'PENDING'",
                evening, passenger.id())).isEqualTo(1);
        String morning = perform(post("/api/v1/trips"), tripBody(vehicle, tomorrow.withHour(10).toInstant(), 3, toWork),
                201, driver.token()).path("id").asString();
        assertThat(count("SELECT count(*) FROM bookings WHERE trip_id = ?::uuid AND passenger_id = ?",
                morning, passenger.id())).isEqualTo(1);

        // Pausing one direction pauses the commute; deleting removes both.
        perform(patch("/api/v1/saved-routes/" + going.path("id").asString()), "{\"active\":false}", 200, passenger.token());
        assertThat(count("SELECT count(*) FROM saved_routes WHERE pair_id = ?::uuid AND active", pairId)).isZero();
        perform(delete("/api/v1/saved-routes/" + back.path("id").asString()), null, 200, passenger.token());
        assertThat(count("SELECT count(*) FROM saved_routes WHERE pair_id = ?::uuid", pairId)).isZero();

        // A return window longer than 3 hours is refused.
        perform(post("/api/v1/saved-routes"), """
                {%s,"days":[1],"leaveFrom":"09:00","leaveUntil":"10:00","seats":1,
                 "returnTrip":{"leaveFrom":"16:00","leaveUntil":"20:00"}}
                """.formatted(toWork), 400, passenger.token());
    }

    @Test
    void liveLocationAndShareLink() throws Exception {
        TestUser driver = register("Live Driver");
        TestUser passenger = register("Live Passenger");
        TestUser stranger = register("Stranger Live");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        String tripId = perform(post("/api/v1/trips"), tripBody(vehicle, Instant.now().plus(90, ChronoUnit.MINUTES), 3),
                201, driver.token()).path("id").asString();
        String booking = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, passenger.token())
                .path("id").asString();
        perform(post("/api/v1/bookings/" + booking + "/accept"), null, 200, driver.token());

        // Before the trip starts the driver can't send a location.
        perform(post("/api/v1/trips/" + tripId + "/location"), "{\"lat\":12.96,\"lng\":77.61}", 409, driver.token());

        // The passenger shares the trip; the public page works without logging in.
        String url = perform(post("/api/v1/trips/" + tripId + "/share"), null, 200, passenger.token()).path("url").asString();
        String token = url.substring(url.lastIndexOf('/') + 1);
        assertThat(url).contains("/share/");
        assertThat(perform(get("/api/v1/public/share/" + token), null, 200).path("status").asString()).isEqualTo("UPCOMING");
        assertThat(mvc.perform(get("/share/" + token)).andReturn().getResponse().getContentAsString()).contains("Live trip");

        // Trip starts; the driver's position reaches passengers and the shared page.
        perform(post("/api/v1/trips/" + tripId + "/start"), null, 200, driver.token());
        perform(post("/api/v1/trips/" + tripId + "/location"), "{\"lat\":12.96,\"lng\":77.61}", 200, driver.token());
        JsonNode loc = getJson("/api/v1/trips/" + tripId + "/location", passenger.token(), 200);
        assertThat(loc.path("lat").asDouble()).isEqualTo(12.96);
        perform(get("/api/v1/trips/" + tripId + "/location"), null, 403, stranger.token());
        perform(post("/api/v1/trips/" + tripId + "/share"), null, 403, stranger.token());

        JsonNode view = perform(get("/api/v1/public/share/" + token), null, 200);
        assertThat(view.path("status").asString()).isEqualTo("ON_THE_WAY");
        assertThat(view.path("location").path("lng").asDouble()).isEqualTo(77.61);
        assertThat(view.path("driverName").asString()).isEqualTo("Live");
        assertThat(view.toString()).doesNotContain(driver.phone()).doesNotContain(passenger.phone());

        // A wrong link reveals nothing; a stopped link stops working.
        perform(get("/api/v1/public/share/not-a-real-token"), null, 404);
        perform(delete("/api/v1/trips/" + tripId + "/share"), null, 200, passenger.token());
        perform(get("/api/v1/public/share/" + token), null, 404);

        // After the trip, a link shows only that it ended.
        String url2 = perform(post("/api/v1/trips/" + tripId + "/share"), null, 200, driver.token()).path("url").asString();
        perform(post("/api/v1/trips/" + tripId + "/complete"), null, 200, driver.token());
        JsonNode ended = perform(get("/api/v1/public/share/" + url2.substring(url2.lastIndexOf('/') + 1)), null, 200);
        assertThat(ended.path("status").asString()).isEqualTo("ENDED");
        assertThat(ended.path("location").isMissingNode() || ended.path("location").isNull()).isTrue();
    }
}
