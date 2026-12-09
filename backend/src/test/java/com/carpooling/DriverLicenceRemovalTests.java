package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Admin removes a wrongly uploaded driving licence; the user is asked to upload it again. */
class DriverLicenceRemovalTests extends IntegrationTestBase {

    @Test
    void removingALicenceUnverifiesTheDriverAndNotifiesThem() throws Exception {
        TestUser driver = register("Licence Driver");
        verifiedDriverWithVehicle(driver, 5);
        UUID licence = jdbc.queryForObject("SELECT id FROM driver_verifications WHERE user_id = ?", UUID.class, driver.id());
        TestUser admin = admin();
        String url = "/api/v1/admin/driver-verifications/" + licence + "/remove";

        perform(post(url), "{\"reason\":\"x\"}", 403, driver.token());
        perform(post(url), "{\"reason\":\"\"}", 400, admin.token());
        perform(post(url), "{\"reason\":\"This is not your driving licence. Please upload your own.\"}", 200, admin.token());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM driver_verifications WHERE user_id = ?", Integer.class,
                driver.id())).isZero();
        getJson("/api/v1/driver/verification", driver.token(), 404);

        JsonNode note = getJson("/api/v1/notifications", driver.token(), 200).path("items").get(0);
        assertThat(note.path("title").asString()).isEqualTo("Please upload your driving licence again");
        assertThat(note.path("body").asString()).contains("not your driving licence");

        perform(post(url), "{\"reason\":\"again\"}", 404, admin.token());
    }
}
