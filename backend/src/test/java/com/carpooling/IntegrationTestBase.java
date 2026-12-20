package com.carpooling;

import com.carpooling.security.TokenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Full application against real PostGIS + Valkey (Testcontainers). Routing is pointed at an
 * unreachable address so trips use the straight-line fallback and tests never call the internet.
 */
@SpringBootTest(properties = {
        "spring.data.redis.password=",
        "app.jwt.secret=test-secret-that-is-at-least-32-characters-long",
        "app.otp.provider=dev",
        "app.admin.bootstrap-phone=+919000000001",
        "app.admin.bootstrap-password=AdminPassword123",
        "app.maps.osrm-base-url=http://127.0.0.1:9",
        "app.payments.razorpay.key-id=",
        "app.payments.razorpay.key-secret=",
        "app.push.fcm-service-account-file=",
        "app.rate-limit.register-per-ip-per-hour=1000",
        "app.rate-limit.login-per-ip-per-15m=1000",
        "app.rate-limit.otp-send-per-phone-per-hour=1000",
        "app.rate-limit.otp-send-per-phone-per-day=1000",
        "app.otp.daily-sms-limit=100000",
        "app.rate-limit.otp-send-per-ip-per-hour=1000",
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTestBase {

    private static final AtomicInteger PHONE_SEQ = new AtomicInteger(10_000);

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JsonMapper json;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected StringRedisTemplate redis;

    protected record TestUser(UUID id, String phone, String token) {
    }

    protected static String uniquePhone() {
        return "+9198" + String.format("%08d", PHONE_SEQ.incrementAndGet() + (int) (System.nanoTime() % 1000) * 100_000);
    }

    /** Registers through the real OTP flow: send a code, then replace its stored hash with a known code. */
    protected TestUser register(String name) throws Exception {
        return register(name, null);
    }

    protected TestUser register(String name, String referralCode) throws Exception {
        String phone = uniquePhone();
        perform(post("/api/v1/auth/otp/send"), "{\"phone\":\"" + phone + "\",\"purpose\":\"REGISTER\"}", 200);
        redis.opsForValue().set("carpool:otp:code:REGISTER:" + phone, TokenService.sha256("123456"), Duration.ofMinutes(5));
        JsonNode res = perform(post("/api/v1/auth/register"), """
                {"phone":"%s","fullName":"%s","password":"Password123","otpCode":"123456","referralCode":%s,"acceptTerms":true}
                """.formatted(phone, name, referralCode == null ? "null" : "\"" + referralCode + "\""), 201);
        return new TestUser(UUID.fromString(res.path("user").path("id").asString()), phone,
                res.path("accessToken").asString());
    }

    protected TestUser admin() throws Exception {
        JsonNode res = perform(post("/api/v1/auth/login"), "{\"phone\":\"+919000000001\",\"password\":\"AdminPassword123\"}", 200);
        return new TestUser(UUID.fromString(res.path("user").path("id").asString()), "+919000000001",
                res.path("accessToken").asString());
    }

    /**
     * Makes a user a verified driver with an approved vehicle directly in the database (the admin
     * approval endpoints are covered separately; document upload needs MinIO).
     */
    protected UUID verifiedDriverWithVehicle(TestUser u, int seatCapacity) {
        jdbc.update("""
                INSERT INTO driver_verifications (id, user_id, licence_number, licence_expiry, document_key, document_type, status)
                VALUES (?, ?, 'KA0120200001234', current_date + 365, 'test/licence.jpg', 'image/jpeg', 'APPROVED')
                """, UUID.randomUUID(), u.id());
        UUID vehicleId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO vehicles (id, owner_id, vehicle_type, make, model, color, registration_number, seat_capacity, verification_status)
                VALUES (?, ?, 'SEDAN', 'Honda', 'City', 'White', ?, ?, 'APPROVED')
                """, vehicleId, u.id(), "KA" + (System.nanoTime() % 100000000L), seatCapacity);
        return vehicleId;
    }

    protected JsonNode perform(MockHttpServletRequestBuilder req, String body, int expectedStatus) throws Exception {
        return perform(req, body, expectedStatus, null);
    }

    protected JsonNode perform(MockHttpServletRequestBuilder req, String body, int expectedStatus, String token)
            throws Exception {
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        MvcResult result = mvc.perform(req).andReturn();
        int status = result.getResponse().getStatus();
        String content = result.getResponse().getContentAsString();
        if (status != expectedStatus) {
            throw new AssertionError("Expected HTTP " + expectedStatus + " but got " + status + ": " + content);
        }
        return content.isBlank() ? json.createObjectNode() : json.readTree(content);
    }

    protected JsonNode getJson(String url, String token, int expected) throws Exception {
        return perform(get(url), null, expected, token);
    }
}
