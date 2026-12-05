package com.carpooling;

import com.carpooling.service.TripScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Trips the driver never started or completed are closed automatically after departure. */
class StaleTripTests extends IntegrationTestBase {

    @Autowired
    TripScheduler scheduler;

    private String trip(TestUser driver, UUID vehicle) throws Exception {
        return perform(post("/api/v1/trips"), """
                {"vehicleId":"%s","origin":{"address":"Vaniyambadi","lat":12.6826,"lng":78.6201},
                 "destination":{"address":"Bengaluru","lat":12.9716,"lng":77.5946},
                 "departureAt":"%s","seats":3,"pricePerSeat":300}
                """.formatted(vehicle, Instant.now().plus(90, ChronoUnit.MINUTES)), 201, driver.token())
                .path("id").asString();
    }

    private void departedHoursAgo(String tripId, int hours) {
        jdbc.update("UPDATE trips SET departure_at = now() - make_interval(hours => ?) WHERE id = ?::uuid", hours, tripId);
    }

    private String status(String table, String id) {
        return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id = ?::uuid", String.class, id);
    }

    @Test
    void searchingAPlaceNameFindsRidesThatMentionIt() throws Exception {
        TestUser driver = register("Driver Names");
        TestUser passenger = register("Passenger Names");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        String tripId = perform(post("/api/v1/trips"), """
                {"vehicleId":"%s",
                 "origin":{"address":"Vaniyambadi Bus Station, Krishnagiri - Ranipet Road, Vaniyambadi","lat":12.6826,"lng":78.6201},
                 "destination":{"address":"KSR Bengaluru City Railway Station, Bengaluru","lat":12.9781,"lng":77.5697},
                 "departureAt":"%s","seats":3,"pricePerSeat":300}
                """.formatted(vehicle, Instant.now().plus(90, ChronoUnit.MINUTES)), 201, driver.token())
                .path("id").asString();

        // The passenger's pin is ~9 km east of the route's start, outside a 1 km pickup distance.
        String base = "/api/v1/trips/search?pickupLat=12.70&pickupLng=78.70&dropLat=12.9716&dropLng=77.5946&radiusM=1000";
        assertThat(getJson(base, passenger.token(), 200).path("items").findValuesAsString("id")).doesNotContain(tripId);
        // Searching by name finds it anyway ("Bangalore" also matches "Bengaluru").
        String named = base + "&pickupAddress=Vaniyambadi, Tirupattur, Tamil Nadu&dropAddress=Bangalore, Karnataka";
        assertThat(getJson(named, passenger.token(), 200).path("items").findValuesAsString("id")).contains(tripId);
        // Wrong direction is still excluded.
        String reverse = "/api/v1/trips/search?pickupLat=12.9716&pickupLng=77.5946&dropLat=12.70&dropLng=78.70&radiusM=1000"
                + "&pickupAddress=Bangalore&dropAddress=Vaniyambadi";
        assertThat(getJson(reverse, passenger.token(), 200).path("items").findValuesAsString("id")).doesNotContain(tripId);
    }

    @Test
    void neverStartedTripsAreClosed() throws Exception {
        TestUser driver = register("Driver Stale");
        TestUser passenger = register("Passenger Stale");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);

        // With a confirmed passenger: completed, so both can rate.
        String withPassenger = trip(driver, vehicle);
        String booking = perform(post("/api/v1/trips/" + withPassenger + "/bookings"), "{\"seats\":1}", 201,
                passenger.token()).path("id").asString();
        perform(post("/api/v1/bookings/" + booking + "/accept"), null, 200, driver.token());

        // Nobody booked: expired.
        String empty = trip(driver, vehicle);

        // Departed only 2 hours ago: still waiting for the driver (default grace is 6 hours).
        departedHoursAgo(withPassenger, 2);
        departedHoursAgo(empty, 2);
        scheduler.closeStaleTrips(Instant.now());
        assertThat(status("trips", withPassenger)).isEqualTo("PUBLISHED");

        departedHoursAgo(withPassenger, 7);
        departedHoursAgo(empty, 7);
        scheduler.closeStaleTrips(Instant.now());
        assertThat(status("trips", withPassenger)).isEqualTo("COMPLETED");
        assertThat(status("bookings", booking)).isEqualTo("COMPLETED");
        assertThat(status("trips", empty)).isEqualTo("CANCELLED");

        // The passenger's ride moved out of "upcoming" and can now be rated.
        assertThat(getJson("/api/v1/bookings/mine?scope=upcoming", passenger.token(), 200).findValuesAsString("id"))
                .doesNotContain(booking);
        assertThat(getJson("/api/v1/notifications", passenger.token(), 200).path("items").findValuesAsString("type"))
                .contains("TRIP_COMPLETED");
    }
}
