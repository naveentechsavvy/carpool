package com.carpooling;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Admin removes a wrongly uploaded vehicle document and the owner is asked to upload it again. */
class VehicleDocumentRemovalTests extends IntegrationTestBase {

    private UUID addDocument(UUID vehicleId, String type) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO vehicle_documents (id, vehicle_id, document_type, object_key, content_type, size_bytes)
                VALUES (?, ?, ?, ?, 'image/jpeg', 1000)
                """, id, vehicleId, type, "test/" + id + ".jpg");
        return id;
    }

    private String status(UUID vehicleId) {
        return jdbc.queryForObject("SELECT verification_status FROM vehicles WHERE id = ?", String.class, vehicleId);
    }

    private int documents(UUID vehicleId) {
        return jdbc.queryForObject("SELECT count(*) FROM vehicle_documents WHERE vehicle_id = ?", Integer.class, vehicleId);
    }

    @Test
    void removingTheWrongPhotoSendsAnApprovedVehicleBackToPendingAndNotifiesTheOwner() throws Exception {
        TestUser driver = register("Photo Driver");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        UUID photo = addDocument(vehicle, "PHOTO");
        addDocument(vehicle, "REGISTRATION");
        TestUser admin = admin();

        // Only admins can remove documents.
        perform(post("/api/v1/admin/vehicles/" + vehicle + "/documents/" + photo + "/remove"),
                "{\"reason\":\"x\"}", 403, driver.token());
        // A reason is required.
        perform(post("/api/v1/admin/vehicles/" + vehicle + "/documents/" + photo + "/remove"),
                "{\"reason\":\"\"}", 400, admin.token());

        perform(post("/api/v1/admin/vehicles/" + vehicle + "/documents/" + photo + "/remove"),
                "{\"reason\":\"This is a licence, not a photo of the car. Please photograph the number plate.\"}",
                200, admin.token());

        assertThat(documents(vehicle)).isEqualTo(1);
        assertThat(status(vehicle)).isEqualTo("PENDING");

        JsonNode notes = getJson("/api/v1/notifications", driver.token(), 200);
        JsonNode note = notes.path("items").get(0);
        assertThat(note.path("type").asString()).isEqualTo("VERIFICATION_UPDATE");
        assertThat(note.path("title").asString()).contains("vehicle photo");
        assertThat(note.path("body").asString()).contains("This is a licence");
        assertThat(note.path("data").asString()).contains("\"kind\":\"VEHICLE\"");

        // The vehicle can't be approved again until a new photo arrives.
        perform(post("/api/v1/admin/vehicles/" + vehicle + "/approve"), null, 409, admin.token());

        // Removing it twice, or from another vehicle, finds nothing.
        perform(post("/api/v1/admin/vehicles/" + vehicle + "/documents/" + photo + "/remove"),
                "{\"reason\":\"again\"}", 404, admin.token());
    }

    @Test
    void removingAnOptionalDocumentKeepsTheVehicleApproved() throws Exception {
        TestUser driver = register("Insurance Driver");
        UUID vehicle = verifiedDriverWithVehicle(driver, 5);
        addDocument(vehicle, "PHOTO");
        addDocument(vehicle, "REGISTRATION");
        UUID insurance = addDocument(vehicle, "INSURANCE");

        perform(post("/api/v1/admin/vehicles/" + vehicle + "/documents/" + insurance + "/remove"),
                "{\"reason\":\"The insurance has expired\"}", 200, admin().token());

        assertThat(status(vehicle)).isEqualTo("APPROVED");
        assertThat(documents(vehicle)).isEqualTo(2);
    }
}
