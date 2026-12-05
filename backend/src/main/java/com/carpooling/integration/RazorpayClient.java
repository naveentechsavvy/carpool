package com.carpooling.integration;

import com.carpooling.config.AppProperties;
import com.carpooling.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

/**
 * Minimal Razorpay REST client (orders, refunds) plus signature checks.
 * Only TEST keys are accepted unless RAZORPAY_ALLOW_LIVE=true is set deliberately.
 */
@Component
public class RazorpayClient {

    private static final Logger log = LoggerFactory.getLogger(RazorpayClient.class);

    public record Order(String id, long amountPaise, String currency) {
    }

    public record Refund(String id, String status) {
    }

    private final AppProperties.Razorpay props;
    private final JsonMapper json;
    private final RestClient http;

    public RazorpayClient(AppProperties props, JsonMapper json) {
        this.props = props.payments().razorpay();
        this.json = json;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(15000);
        RestClient.Builder builder = RestClient.builder().baseUrl(this.props.baseUrl()).requestFactory(factory);
        if (this.props.configured()) {
            String basic = Base64.getEncoder().encodeToString(
                    (this.props.keyId() + ":" + this.props.keySecret()).getBytes(StandardCharsets.UTF_8));
            builder.defaultHeader("Authorization", "Basic " + basic);
        }
        this.http = builder.build();
    }

    public boolean isEnabled() {
        return props.configured() && (props.keyId().startsWith("rzp_test_") || props.allowLive());
    }

    public String keyId() {
        return props.keyId();
    }

    public Order createOrder(long amountPaise, String currency, String receipt, Map<String, String> notes) {
        requireEnabled();
        try {
            String body = http.post().uri("/orders")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(Map.of(
                            "amount", amountPaise, "currency", currency, "receipt", receipt, "notes", notes)))
                    .retrieve()
                    .body(String.class);
            JsonNode n = json.readTree(body);
            return new Order(n.path("id").asString(), n.path("amount").asLong(), n.path("currency").asString());
        } catch (RestClientException e) {
            log.error("Razorpay order creation failed: {}", e.getMessage());
            throw ApiException.unavailable("PAYMENT_PROVIDER_ERROR", "Payment could not be started. Please try again.");
        }
    }

    public Refund refund(String paymentId, long amountPaise, String receipt) {
        requireEnabled();
        try {
            String body = http.post().uri("/payments/{id}/refund", paymentId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(Map.of("amount", amountPaise, "receipt", receipt)))
                    .retrieve()
                    .body(String.class);
            JsonNode n = json.readTree(body);
            return new Refund(n.path("id").asString(), n.path("status").asString());
        } catch (RestClientException e) {
            log.error("Razorpay refund failed for {}: {}", paymentId, e.getMessage());
            throw ApiException.unavailable("PAYMENT_PROVIDER_ERROR", "Refund could not be processed right now.");
        }
    }

    /** Checkout callback signature: HMAC_SHA256(order_id + "|" + payment_id, key_secret). */
    public boolean verifyPaymentSignature(String orderId, String paymentId, String signature) {
        if (!props.configured() || signature == null) {
            return false;
        }
        return constantTimeEquals(hmacHex(orderId + "|" + paymentId, props.keySecret()), signature);
    }

    /** Webhook signature: HMAC_SHA256(raw request body, webhook_secret). */
    public boolean verifyWebhookSignature(String rawBody, String signature) {
        String secret = props.webhookSecret();
        if (secret == null || secret.isBlank() || signature == null) {
            return false;
        }
        return constantTimeEquals(hmacHex(rawBody, secret), signature);
    }

    static String hmacHex(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private void requireEnabled() {
        if (!props.configured()) {
            throw ApiException.unavailable("PAYMENTS_NOT_CONFIGURED", "Online payments are not configured yet.");
        }
        if (!props.keyId().startsWith("rzp_test_") && !props.allowLive()) {
            throw ApiException.unavailable("LIVE_PAYMENTS_DISABLED",
                    "Live payment keys are disabled. Use Razorpay test keys or set RAZORPAY_ALLOW_LIVE=true.");
        }
    }
}
