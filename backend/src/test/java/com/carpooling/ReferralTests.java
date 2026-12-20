package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Refer friends: both sides get extra free rides after the friend's first completed ride. */
class ReferralTests extends IntegrationTestBase {

    @Test
    void bothSidesGetBonusRidesAfterTheFriendsFirstRide() throws Exception {
        TestUser driver = register("Driver Referrer");
        JsonNode mine = getJson("/api/v1/me/referrals", driver.token(), 200);
        String code = mine.path("code").asString();
        assertThat(code).hasSize(6);
        // The same code every time.
        assertThat(getJson("/api/v1/me/referrals", driver.token(), 200).path("code").asString()).isEqualTo(code);
        int perFriend = mine.path("bonusRidesPerFriend").asInt();
        assertThat(perFriend).isPositive();

        // A wrong code is rejected before the account is made; a right one (any case) links the friend.
        String phone = uniquePhone();
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + phone + "\",\"purpose\":\"REGISTER\"}", 200);
        perform(post("/api/v1/auth/register"), """
                {"phone":"%s","fullName":"Typo","password":"Password123","otpCode":"123456","referralCode":"ZZZZZZ","acceptTerms":true}
                """.formatted(phone), 400);
        TestUser friend = register("Friend Referred", code.toLowerCase());

        JsonNode pending = getJson("/api/v1/me/referrals", driver.token(), 200);
        assertThat(pending.path("invited").asInt()).isEqualTo(1);
        assertThat(pending.path("rewarded").asInt()).isZero();
        int baseFree = getJson("/api/v1/driver/plan", driver.token(), 200).path("freeRides").asInt();

        // The friend's first ride: a Salem -> Erode trip with the referrer driving.
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        String tripId = perform(post("/api/v1/trips"), """
                {"vehicleId":"%s","origin":{"address":"Salem","lat":11.6643,"lng":78.1460},
                 "destination":{"address":"Erode","lat":11.3410,"lng":77.7172},
                 "departureAt":"%s","seats":3,"pricePerSeat":150}
                """.formatted(vehicle, Instant.now().plus(90, ChronoUnit.MINUTES)), 201, driver.token())
                .path("id").asString();
        String booking = perform(post("/api/v1/trips/" + tripId + "/bookings"), "{\"seats\":1}", 201, friend.token())
                .path("id").asString();
        perform(post("/api/v1/bookings/" + booking + "/accept"), null, 200, driver.token());
        perform(post("/api/v1/trips/" + tripId + "/start"), null, 200, driver.token());
        perform(post("/api/v1/trips/" + tripId + "/complete"), null, 200, driver.token());

        JsonNode rewarded = getJson("/api/v1/me/referrals", driver.token(), 200);
        assertThat(rewarded.path("rewarded").asInt()).isEqualTo(1);
        assertThat(rewarded.path("bonusRidesEarned").asInt()).isEqualTo(perFriend);
        JsonNode plan = getJson("/api/v1/driver/plan", driver.token(), 200);
        assertThat(plan.path("bonusRides").asInt()).isEqualTo(perFriend);
        assertThat(plan.path("freeRides").asInt()).isEqualTo(baseFree + perFriend);

        JsonNode friendView = getJson("/api/v1/me/referrals", friend.token(), 200);
        assertThat(friendView.path("referredBy").path("id").asString()).isEqualTo(driver.id().toString());
        assertThat(friendView.path("referredByStatus").asString()).isEqualTo("REWARDED");
        assertThat(friendView.path("bonusRidesEarned").asInt()).isEqualTo(perFriend);
        assertThat(friendView.path("canApplyCode").asBoolean()).isFalse();

        // Entering a code later: allowed once, before the first ride; never your own.
        TestUser late = register("Late Joiner");
        String lateCode = getJson("/api/v1/me/referrals", late.token(), 200).path("code").asString();
        perform(post("/api/v1/me/referrals/apply"), "{\"code\":\"%s\"}".formatted(lateCode), 400, late.token());
        perform(post("/api/v1/me/referrals/apply"), "{\"code\":\"%s\"}".formatted(code), 200, late.token());
        perform(post("/api/v1/me/referrals/apply"), "{\"code\":\"%s\"}".formatted(code), 409, late.token());
        // The friend already completed a ride, so it's too late for them.
        perform(post("/api/v1/me/referrals/apply"), "{\"code\":\"%s\"}".formatted(lateCode), 409, friend.token());
    }
}
