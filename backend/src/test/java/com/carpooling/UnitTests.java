package com.carpooling;

import com.carpooling.config.AppProperties;
import com.carpooling.exception.ApiException;
import com.carpooling.integration.RazorpayClient;
import com.carpooling.validation.FileValidator;
import com.carpooling.validation.PhoneNumbers;
import com.carpooling.validation.PlateMatcher;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Fast tests without Spring or containers. */
class UnitTests {

    @Nested
    class Phones {
        @Test
        void normalisesIndianAndInternationalNumbers() {
            assertThat(PhoneNumbers.normalize("98765 43210")).isEqualTo("+919876543210");
            assertThat(PhoneNumbers.normalize("+44 20-7946-0958")).isEqualTo("+442079460958");
            assertThatThrownBy(() -> PhoneNumbers.normalize("12345")).isInstanceOf(ApiException.class);
            assertThat(PhoneNumbers.mask("+919876543210")).isEqualTo("+91******3210");
        }
    }

    @Nested
    class NumberPlates {
        @Test
        void matchesIgnoringSpacingAndCommonOcrSlips() {
            assertThat(PlateMatcher.matches("KA01AB1234", "KA 01 AB 1234")).isTrue();
            assertThat(PlateMatcher.matches("KA01AB1234", "IND KA-01-AB-1234")).isTrue();   // HSRP "IND" mark
            assertThat(PlateMatcher.matches("KA01AB1234", "KAO1A81234")).isTrue();         // O for 0, 8 for B
            assertThat(PlateMatcher.matches("ka01ab1234", "KA01AB1234")).isTrue();
        }

        @Test
        void rejectsADifferentOrMissingNumber() {
            assertThat(PlateMatcher.matches("KA01AB1234", "KA01AB1235")).isFalse();
            assertThat(PlateMatcher.matches("KA01AB1234", "MH12XY9876")).isFalse();
            assertThat(PlateMatcher.matches("KA01AB1234", "")).isFalse();
            assertThat(PlateMatcher.matches("KA01AB1234", null)).isFalse();
        }
    }

    @Nested
    class Uploads {
        @Test
        void acceptsRealImagesAndPdfsOnly() {
            byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};
            byte[] pdf = "%PDF-1.7 rest".getBytes(StandardCharsets.US_ASCII);
            byte[] html = "<html><script>".getBytes(StandardCharsets.US_ASCII);
            assertThat(FileValidator.validate(new MockMultipartFile("f", "a.png", "image/png", png), FileValidator.IMAGES))
                    .isEqualTo(FileValidator.Kind.PNG);
            assertThat(FileValidator.validate(new MockMultipartFile("f", "a.pdf", "application/pdf", pdf), FileValidator.DOCUMENTS))
                    .isEqualTo(FileValidator.Kind.PDF);
            // A PDF is not allowed where only images are, and an HTML file renamed to .jpg is rejected.
            assertThatThrownBy(() -> FileValidator.validate(new MockMultipartFile("f", "a.pdf", "application/pdf", pdf), FileValidator.IMAGES))
                    .isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> FileValidator.validate(new MockMultipartFile("f", "x.jpg", "image/jpeg", html), FileValidator.DOCUMENTS))
                    .isInstanceOf(ApiException.class);
        }
    }

    @Nested
    class RazorpaySignatures {
        private RazorpayClient client(String keySecret, String webhookSecret) {
            AppProperties props = new AppProperties("Test", null, null, null, null, null, null, null, null, null, null,
                    new AppProperties.Payments(new AppProperties.Razorpay("rzp_test_abc", keySecret, webhookSecret, false,
                            "http://localhost")), null, null, null);
            return new RazorpayClient(props, JsonMapper.builder().build());
        }

        private static String hmac(String data, String secret) throws Exception {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        }

        @Test
        void verifiesCheckoutSignature() throws Exception {
            RazorpayClient c = client("key-secret", "hook-secret");
            String good = hmac("order_1|pay_1", "key-secret");
            assertThat(c.verifyPaymentSignature("order_1", "pay_1", good)).isTrue();
            assertThat(c.verifyPaymentSignature("order_1", "pay_2", good)).isFalse();
            assertThat(c.verifyPaymentSignature("order_1", "pay_1", "forged")).isFalse();
            assertThat(c.isEnabled()).isTrue();
        }

        @Test
        void verifiesWebhookSignature() throws Exception {
            RazorpayClient c = client("key-secret", "hook-secret");
            String body = "{\"event\":\"payment.captured\"}";
            assertThat(c.verifyWebhookSignature(body, hmac(body, "hook-secret"))).isTrue();
            assertThat(c.verifyWebhookSignature(body + " ", hmac(body, "hook-secret"))).isFalse();
            // Without a configured webhook secret, every webhook is refused.
            assertThat(client("key-secret", "").verifyWebhookSignature(body, hmac(body, "anything"))).isFalse();
        }

        @Test
        void liveKeysAreRefusedUnlessAllowed() {
            AppProperties props = new AppProperties("Test", null, null, null, null, null, null, null, null, null, null,
                    new AppProperties.Payments(new AppProperties.Razorpay("rzp_live_abc", "s", "w", false, "http://localhost")), null, null, null);
            RazorpayClient c = new RazorpayClient(props, JsonMapper.builder().build());
            assertThat(c.isEnabled()).isFalse();
            assertThatThrownBy(() -> c.createOrder(100, "INR", "r", java.util.Map.of()))
                    .isInstanceOf(ApiException.class).hasMessageContaining("Live payment keys are disabled");
        }
    }
}
