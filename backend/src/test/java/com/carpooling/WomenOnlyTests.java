package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Women-only section: admin-verified women only; "accept only female passengers" forces women-only trips. */
class WomenOnlyTests extends IntegrationTestBase {

    private static final String SEARCH = "/api/v1/trips/search?pickupLat=12.9430&pickupLng=77.6188"
            + "&dropLat=12.8778&dropLng=77.6464&radiusM=1000";

    private void setGender(TestUser u, String name, String gender) throws Exception {
        perform(put("/api/v1/me"), "{\"fullName\":\"%s\",\"gender\":\"%s\"}".formatted(name, gender), 200, u.token());
    }

    /** Inserts a submitted ID directly (the upload itself needs MinIO) and returns its id. */
    private UUID submittedVerification(TestUser u, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO women_verifications (id, user_id, document_key, document_type, status) "
                + "VALUES (?, ?, 'test/id.jpg', 'image/jpeg', ?)", id, u.id(), status);
        return id;
    }

    @Test
    void onlyVerifiedWomenSeeAndBookWomenOnlyRides() throws Exception {
        TestUser admin = admin();
        TestUser driver = register("Driver Divya");
        setGender(driver, "Driver Divya", "FEMALE");

        // Not verified yet: can't turn on "accept only female passengers".
        perform(put("/api/v1/me/women-preferences"), "{\"femalePassengersOnly\":true}", 403, driver.token());
        assertThat(getJson("/api/v1/me", driver.token(), 200).path("women").path("verified").asBoolean()).isFalse();

        // Admin approves her ID through the queue.
        UUID verificationId = submittedVerification(driver, "PENDING");
        JsonNode queue = getJson("/api/v1/admin/women-verifications?status=PENDING", admin.token(), 200);
        assertThat(queue.path("items").findValuesAsString("id")).contains(verificationId.toString());
        assertThat(getJson("/api/v1/admin/stats", admin.token(), 200).path("pendingWomenVerifications").asLong())
                .isGreaterThanOrEqualTo(1);
        perform(post("/api/v1/admin/women-verifications/" + verificationId + "/approve"), null, 200, admin.token());
        assertThat(getJson("/api/v1/me", driver.token(), 200).path("women").path("verified").asBoolean()).isTrue();

        // Gender is locked once verified.
        JsonNode locked = perform(put("/api/v1/me"), "{\"fullName\":\"Driver Divya\",\"gender\":\"MALE\"}", 400,
                driver.token());
        assertThat(locked.path("code").asString()).isEqualTo("GENDER_LOCKED");

        // Female passengers only: a trip created without the women-only flag becomes women-only anyway.
        JsonNode prefs = perform(put("/api/v1/me/women-preferences"), "{\"femalePassengersOnly\":true}", 200,
                driver.token());
        assertThat(prefs.path("femalePassengersOnly").asBoolean()).isTrue();
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        JsonNode trip = perform(post("/api/v1/trips"), """
                {"vehicleId":"%s",
                 "origin":{"address":"MG Road","lat":12.9756,"lng":77.6050},
                 "destination":{"address":"Electronic City","lat":12.8452,"lng":77.6602},
                 "departureAt":"%s","seats":3,"pricePerSeat":100}
                """.formatted(vehicle, Instant.now().plus(90, ChronoUnit.MINUTES)), 201, driver.token());
        String tripId = trip.path("id").asString();
        assertThat(trip.path("preferences").path("womenOnly").asBoolean()).isTrue();

        // A man never sees it and can't book it or open the women-only tab.
        TestUser man = register("Ravi");
        setGender(man, "Ravi", "MALE");
        assertThat(getJson(SEARCH, man.token(), 200).path("items").findValuesAsString("id")).doesNotContain(tripId);
        perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(SEARCH + "&womenOnly=true"),
                null, 403, man.token());
        perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 403, man.token());

        // A woman who only declared her gender (not verified) is treated the same way.
        TestUser unverified = register("Anu");
        setGender(unverified, "Anu", "FEMALE");
        assertThat(getJson(SEARCH, unverified.token(), 200).path("items").findValuesAsString("id")).doesNotContain(tripId);
        perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 403, unverified.token());

        // A verified woman sees it in normal search and in the women-only tab, and can book it.
        TestUser verified = register("Meera");
        setGender(verified, "Meera", "FEMALE");
        submittedVerification(verified, "APPROVED");
        assertThat(getJson(SEARCH, verified.token(), 200).path("items").findValuesAsString("id")).contains(tripId);
        assertThat(getJson(SEARCH + "&womenOnly=true", verified.token(), 200).path("items").findValuesAsString("id"))
                .contains(tripId);
        perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, verified.token());
    }

    @Test
    void rejectedWomanCannotOfferWomenOnlyRides() throws Exception {
        TestUser admin = admin();
        TestUser driver = register("Kavya");
        setGender(driver, "Kavya", "FEMALE");
        UUID id = submittedVerification(driver, "PENDING");
        perform(post("/api/v1/admin/women-verifications/" + id + "/reject"), "{\"reason\":\"ID photo is blurry\"}",
                200, admin.token());
        JsonNode women = getJson("/api/v1/me", driver.token(), 200).path("women");
        assertThat(women.path("status").asString()).isEqualTo("REJECTED");
        assertThat(women.path("rejectionReason").asString()).isEqualTo("ID photo is blurry");

        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        JsonNode res = perform(post("/api/v1/trips"), """
                {"vehicleId":"%s","origin":{"address":"A","lat":12.97,"lng":77.6},
                 "destination":{"address":"B","lat":12.85,"lng":77.66},
                 "departureAt":"%s","seats":2,"pricePerSeat":100,"preferences":{"womenOnly":true}}
                """.formatted(vehicle, Instant.now().plus(2, ChronoUnit.HOURS)), 400, driver.token());
        assertThat(res.path("code").asString()).isEqualTo("WOMEN_ONLY_NOT_ALLOWED");
    }
}
