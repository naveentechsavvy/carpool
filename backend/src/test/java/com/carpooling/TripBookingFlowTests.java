package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Driver trip -> PostGIS search -> booking workflow -> completion -> reviews, plus overbooking safety. */
class TripBookingFlowTests extends IntegrationTestBase {

    // MG Road -> Electronic City, Bengaluru. Points at 25% and 75% of the way lie on the (straight) route.
    private static final double[] START = {12.9756, 77.6050};
    private static final double[] END = {12.8452, 77.6602};
    private static final double[] QUARTER = {12.9430, 77.6188};
    private static final double[] THREE_QUARTERS = {12.8778, 77.6464};

    private String createTrip(TestUser driver, UUID vehicleId, int seats) throws Exception {
        // 90 minutes ahead: bookable now, and inside the 2-hour window in which a driver may start the trip.
        String departure = Instant.now().plus(90, ChronoUnit.MINUTES).toString();
        JsonNode trip = perform(post("/api/v1/trips"), """
                {"vehicleId":"%s",
                 "origin":{"address":"MG Road, Bengaluru","lat":%s,"lng":%s},
                 "destination":{"address":"Electronic City, Bengaluru","lat":%s,"lng":%s},
                 "departureAt":"%s","seats":%d,"pricePerSeat":120.00,
                 "preferences":{"musicAllowed":true,"luggageAllowed":true}}
                """.formatted(vehicleId, START[0], START[1], END[0], END[1], departure, seats), 201, driver.token());
        assertThat(trip.path("status").asString()).isEqualTo("PUBLISHED");
        // No routing server in tests: the route falls back to a straight line, labelled as such.
        assertThat(trip.path("routeSource").asString()).isEqualTo("STRAIGHT_LINE");
        assertThat(trip.path("routeDistanceM").asInt()).isBetween(15_000, 17_000);
        assertThat(trip.path("routeDurationS").isMissingNode() || trip.path("routeDurationS").isNull()).isTrue();
        return trip.path("id").asString();
    }

    private String searchUrl(double[] pickup, double[] drop) {
        return "/api/v1/trips/search?pickupLat=%s&pickupLng=%s&dropLat=%s&dropLng=%s&radiusM=1000"
                .formatted(pickup[0], pickup[1], drop[0], drop[1]);
    }

    @Test
    void unverifiedDriverCannotPublish() throws Exception {
        TestUser driver = register("New Driver");
        JsonNode vehicle = perform(post("/api/v1/vehicles"), """
                {"vehicleType":"HATCHBACK","make":"Maruti","model":"Swift","color":"Red",
                 "registrationNumber":"KA05MN%04d","seatCapacity":5}
                """.formatted((int) (System.nanoTime() % 10000)), 201, driver.token());
        assertThat(vehicle.path("verified").asBoolean()).isFalse();
        perform(post("/api/v1/trips"), """
                {"vehicleId":"%s","origin":{"address":"A","lat":12.97,"lng":77.6},
                 "destination":{"address":"B","lat":12.85,"lng":77.66},
                 "departureAt":"%s","seats":2,"pricePerSeat":100}
                """.formatted(vehicle.path("id").asString(), Instant.now().plus(2, ChronoUnit.HOURS)), 403, driver.token());
    }

    @Test
    void fullBookingLifecycle() throws Exception {
        TestUser driver = register("Driver Dev");
        TestUser passenger = register("Passenger Priya");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        String tripId = createTrip(driver, vehicle, 3);

        // PostGIS matching: passenger points on the route in the driving direction -> found.
        JsonNode found = getJson(searchUrl(QUARTER, THREE_QUARTERS), passenger.token(), 200);
        assertThat(found.path("items").findValuesAsString("id")).contains(tripId);
        JsonNode match = found.path("items").get(0);
        assertThat(match.path("pickupDistanceFromRouteM").asDouble()).isLessThan(200);
        assertThat(match.path("estimatedSegmentDistanceM").asInt()).isBetween(7_000, 9_000);

        // Same points in the opposite direction -> not a match.
        JsonNode reversed = getJson(searchUrl(THREE_QUARTERS, QUARTER), passenger.token(), 200);
        assertThat(reversed.path("items").findValuesAsString("id")).doesNotContain(tripId);

        // The driver never sees their own trip in search.
        JsonNode own = getJson(searchUrl(QUARTER, THREE_QUARTERS), driver.token(), 200);
        assertThat(own.path("items").findValuesAsString("id")).doesNotContain(tripId);

        // Request 2 seats with a custom pickup/drop on the route.
        JsonNode booking = perform(post("/api/v1/trips/" + tripId + "/bookings"), """
                {"seats":2,"pickup":{"address":"Koramangala","lat":%s,"lng":%s},
                 "dropoff":{"address":"Bommanahalli","lat":%s,"lng":%s},"message":"Two of us"}
                """.formatted(QUARTER[0], QUARTER[1], THREE_QUARTERS[0], THREE_QUARTERS[1]), 201, passenger.token());
        String bookingId = booking.path("id").asString();
        assertThat(booking.path("status").asString()).isEqualTo("PENDING");
        assertThat(booking.path("totalAmount").decimalValue()).isEqualByComparingTo("240.00");

        // Duplicate active request -> 409.
        JsonNode dup = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 409, passenger.token());
        assertThat(dup.path("code").asString()).isEqualTo("DUPLICATE_BOOKING");

        // The driver was notified.
        JsonNode notes = getJson("/api/v1/notifications", driver.token(), 200);
        assertThat(notes.path("items").findValuesAsString("type")).contains("BOOKING_REQUESTED");

        // Only the driver can accept; then seats drop from 3 to 1.
        perform(post("/api/v1/bookings/" + bookingId + "/accept"), null, 404, passenger.token());
        perform(post("/api/v1/bookings/" + bookingId + "/accept"), null, 200, driver.token());
        assertThat(seatsAvailable(tripId)).isEqualTo(1);

        // Chat works for participants only.
        perform(post("/api/v1/bookings/" + bookingId + "/messages"), "{\"body\":\"See you at 9\"}", 201, passenger.token());
        TestUser stranger = register("Stranger");
        perform(get("/api/v1/bookings/" + bookingId + "/messages"), null, 404, stranger.token());
        JsonNode history = getJson("/api/v1/bookings/" + bookingId + "/messages", driver.token(), 200);
        assertThat(history.get(0).path("body").asString()).isEqualTo("See you at 9");

        // Participants (with phone numbers) are visible to people on the trip only.
        getJson("/api/v1/trips/" + tripId + "/participants", passenger.token(), 200);
        perform(get("/api/v1/trips/" + tripId + "/participants"), null, 403, stranger.token());

        // Start and complete the trip; the booking becomes COMPLETED.
        perform(post("/api/v1/trips/" + tripId + "/start"), null, 200, driver.token());
        perform(post("/api/v1/trips/" + tripId + "/complete"), null, 200, driver.token());
        JsonNode done = getJson("/api/v1/bookings/" + bookingId, passenger.token(), 200);
        assertThat(done.path("booking").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.path("canReview").asBoolean()).isTrue();

        // Both sides review once; the driver's rating is updated.
        perform(post("/api/v1/bookings/" + bookingId + "/reviews"), "{\"rating\":5,\"comment\":\"Great ride\"}", 201, passenger.token());
        perform(post("/api/v1/bookings/" + bookingId + "/reviews"), "{\"rating\":4}", 409, passenger.token());
        perform(post("/api/v1/bookings/" + bookingId + "/reviews"), "{\"rating\":4}", 201, driver.token());
        JsonNode profile = getJson("/api/v1/users/" + driver.id(), passenger.token(), 200);
        assertThat(profile.path("ratingAvg").asDouble()).isEqualTo(5.0);
        assertThat(profile.path("ratingCount").asInt()).isEqualTo(1);
    }

    @Test
    void cancellingAnAcceptedBookingReleasesSeats() throws Exception {
        TestUser driver = register("Driver Two");
        TestUser passenger = register("Passenger Two");
        String tripId = createTrip(driver, verifiedDriverWithVehicle(driver, 5), 2);
        String bookingId = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":2}", 201, passenger.token())
                .path("id").asString();
        perform(post("/api/v1/bookings/" + bookingId + "/accept"), null, 200, driver.token());
        assertThat(seatsAvailable(tripId)).isZero();

        JsonNode cancelled = perform(post("/api/v1/bookings/" + bookingId + "/cancel"), "{\"reason\":\"Plans changed\"}",
                200, passenger.token());
        assertThat(cancelled.path("booking").path("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.path("refundStatus").asString()).isEqualTo("NOT_PAID");
        assertThat(seatsAvailable(tripId)).isEqualTo(2);

        // A new request is allowed after cancellation (the duplicate rule only covers active requests).
        perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, passenger.token());
    }

    /** Two accepts racing for the last seat: exactly one wins and seats never go negative. */
    @Test
    void concurrentAcceptsCannotOverbook() throws Exception {
        TestUser driver = register("Busy Driver");
        String tripId = createTrip(driver, verifiedDriverWithVehicle(driver, 5), 1);
        String[] bookingIds = new String[4];
        for (int i = 0; i < bookingIds.length; i++) {
            TestUser p = register("Racer " + i);
            bookingIds[i] = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, p.token())
                    .path("id").asString();
        }

        ExecutorService pool = Executors.newFixedThreadPool(bookingIds.length);
        CountDownLatch start = new CountDownLatch(1);
        try {
            java.util.List<Future<Integer>> results = new java.util.ArrayList<>();
            for (String id : bookingIds) {
                Callable<Integer> accept = () -> {
                    start.await();
                    return mvc.perform(post("/api/v1/bookings/" + id + "/accept")
                            .header("Authorization", "Bearer " + driver.token())).andReturn().getResponse().getStatus();
                };
                results.add(pool.submit(accept));
            }
            start.countDown();
            long ok = 0;
            long conflict = 0;
            for (Future<Integer> f : results) {
                int status = f.get();
                if (status == 200) ok++;
                if (status == 409) conflict++;
            }
            assertThat(ok).isEqualTo(1);
            assertThat(conflict).isEqualTo(bookingIds.length - 1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(seatsAvailable(tripId)).isZero();
        Integer accepted = jdbc.queryForObject("SELECT count(*) FROM bookings WHERE trip_id = ?::uuid AND status = 'ACCEPTED'",
                Integer.class, tripId);
        assertThat(accepted).isEqualTo(1);
    }

    @Test
    void driverCancellingTripCancelsBookingsAndNotifies() throws Exception {
        TestUser driver = register("Cancelling Driver");
        TestUser passenger = register("Affected Passenger");
        String tripId = createTrip(driver, verifiedDriverWithVehicle(driver, 5), 3);
        String bookingId = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, passenger.token())
                .path("id").asString();
        perform(post("/api/v1/bookings/" + bookingId + "/accept"), null, 200, driver.token());

        perform(post("/api/v1/trips/" + tripId + "/cancel"), "{\"reason\":\"Car breakdown\"}", 200, driver.token());
        JsonNode b = getJson("/api/v1/bookings/" + bookingId, passenger.token(), 200);
        assertThat(b.path("booking").path("status").asString()).isEqualTo("CANCELLED");
        assertThat(b.path("booking").path("cancelledByDriver").asBoolean()).isTrue();
        JsonNode notes = getJson("/api/v1/notifications", passenger.token(), 200);
        assertThat(notes.path("items").findValuesAsString("type")).contains("TRIP_CANCELLED");

        // Cancelled trips no longer appear in search.
        JsonNode found = getJson(searchUrl(QUARTER, THREE_QUARTERS), passenger.token(), 200);
        assertThat(found.path("items").findValuesAsString("id")).doesNotContain(tripId);
    }

    @Test
    void blockedUsersDoNotSeeEachOther() throws Exception {
        TestUser driver = register("Blocked Driver");
        TestUser passenger = register("Blocking Passenger");
        String tripId = createTrip(driver, verifiedDriverWithVehicle(driver, 5), 2);
        perform(post("/api/v1/blocks/" + driver.id()), null, 200, passenger.token());

        JsonNode found = getJson(searchUrl(QUARTER, THREE_QUARTERS), passenger.token(), 200);
        assertThat(found.path("items").findValuesAsString("id")).doesNotContain(tripId);
        perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 404, passenger.token());
    }

    @Test
    void sosNotifiesAdmins() throws Exception {
        TestUser user = register("Needs Help");
        TestUser admin = admin();
        JsonNode sos = perform(post("/api/v1/sos"), "{\"lat\":12.97,\"lng\":77.59,\"message\":\"Unsafe\"}", 201, user.token());
        assertThat(sos.path("emergencyNumber").asString()).isEqualTo("112");
        assertThat(sos.path("shareText").asString()).contains("openstreetmap.org");

        JsonNode alerts = getJson("/api/v1/admin/sos?status=ACTIVE", admin.token(), 200);
        assertThat(alerts.path("items").findValuesAsString("id")).contains(sos.path("sosId").asString());
        JsonNode notes = getJson("/api/v1/notifications", admin.token(), 200);
        assertThat(notes.path("items").findValuesAsString("type")).contains("SOS_ALERT");
    }

    private int seatsAvailable(String tripId) {
        return jdbc.queryForObject("SELECT seats_available FROM trips WHERE id = ?::uuid", Integer.class, tripId);
    }
}
