package com.carpooling;

import com.carpooling.service.AdminService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** An admin can approve a vehicle that has no photo yet, with a message; the photo is then due in 7 days. */
class VehicleApproveWithoutPhotoTests extends IntegrationTestBase {

    @Autowired
    private AdminService adminService;

    private UUID pendingVehicleWithRcOnly(TestUser driver) {
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        jdbc.update("UPDATE vehicles SET verification_status = 'PENDING' WHERE id = ?", vehicle);
        addDocument(vehicle, "REGISTRATION");
        return vehicle;
    }

    private void addDocument(UUID vehicleId, String type) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO vehicle_documents (id, vehicle_id, document_type, object_key, content_type, size_bytes)
                VALUES (?, ?, ?, ?, 'image/jpeg', 1000)
                """, id, vehicleId, type, "test/" + id + ".jpg");
    }

    private String status(UUID vehicleId) {
        return jdbc.queryForObject("SELECT verification_status FROM vehicles WHERE id = ?", String.class, vehicleId);
    }

    private boolean photoDue(UUID vehicleId) {
        return jdbc.queryForObject("SELECT photo_due_at IS NOT NULL FROM vehicles WHERE id = ?", Boolean.class, vehicleId);
    }

    @Test
    void approvingWithoutAPhotoNeedsAMessageAndSetsADeadline() throws Exception {
        TestUser driver = register("No Photo Driver");
        UUID vehicle = pendingVehicleWithRcOnly(driver);
        TestUser admin = admin();
        String url = "/api/v1/admin/vehicles/" + vehicle + "/approve";

        perform(post(url), null, 409, admin.token());
        perform(post(url), "{\"message\":\"  \"}", 409, admin.token());
        assertThat(status(vehicle)).isEqualTo("PENDING");

        perform(post(url), "{\"message\":\"Please upload a photo of your vehicle and start your rides.\"}",
                200, admin.token());
        assertThat(status(vehicle)).isEqualTo("APPROVED");
        assertThat(photoDue(vehicle)).isTrue();

        JsonNode note = getJson("/api/v1/notifications", driver.token(), 200).path("items").get(0);
        assertThat(note.path("title").asString()).contains("upload a photo");
        assertThat(note.path("body").asString()).contains("Please upload a photo of your vehicle");
        assertThat(note.path("data").asString()).contains("\"kind\":\"VEHICLE\"");

        JsonNode list = getJson("/api/v1/admin/vehicles?status=APPROVED&size=100", admin.token(), 200);
        boolean shown = false;
        for (JsonNode row : list.path("items")) {
            if (row.path("vehicle").path("id").asString().equals(vehicle.toString())) {
                shown = !row.path("vehicle").path("photoDueAt").isNull();
                // The admin queue shows how long a vehicle has been waiting, from this time.
                assertThat(row.path("submittedAt").asString()).isNotBlank();
            }
        }
        assertThat(shown).as("admin list shows photoDueAt").isTrue();
    }

    @Test
    void theRcIsStillRequired() throws Exception {
        TestUser driver = register("No Rc Driver");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        jdbc.update("UPDATE vehicles SET verification_status = 'PENDING' WHERE id = ?", vehicle);
        perform(post("/api/v1/admin/vehicles/" + vehicle + "/approve"), "{\"message\":\"Upload photo please\"}",
                409, admin().token());
        assertThat(status(vehicle)).isEqualTo("PENDING");
    }

    @Test
    void anOverdueVehicleGoesBackToPendingButOneWithAPhotoStaysApproved() throws Exception {
        TestUser admin = admin();
        TestUser late = register("Late Driver");
        UUID overdue = pendingVehicleWithRcOnly(late);
        perform(post("/api/v1/admin/vehicles/" + overdue + "/approve"), "{\"message\":\"Upload a photo\"}",
                200, admin.token());

        TestUser onTime = register("On Time Driver");
        UUID uploaded = pendingVehicleWithRcOnly(onTime);
        perform(post("/api/v1/admin/vehicles/" + uploaded + "/approve"), "{\"message\":\"Upload a photo\"}",
                200, admin.token());
        addDocument(uploaded, "PHOTO"); // inserted directly, so the deadline is still set

        jdbc.update("UPDATE vehicles SET photo_due_at = now() - interval '1 hour' WHERE id IN (?, ?)", overdue, uploaded);
        adminService.expireMissingPhotos();

        assertThat(status(overdue)).isEqualTo("PENDING");
        assertThat(photoDue(overdue)).isFalse();
        assertThat(status(uploaded)).isEqualTo("APPROVED");
        assertThat(photoDue(uploaded)).isFalse();

        JsonNode note = getJson("/api/v1/notifications", late.token(), 200).path("items").get(0);
        assertThat(note.path("title").asString()).contains("photo missing");
    }
}
