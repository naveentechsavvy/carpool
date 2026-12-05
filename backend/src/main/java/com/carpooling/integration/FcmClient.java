package com.carpooling.integration;

import com.carpooling.config.AppProperties;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

/**
 * Firebase Cloud Messaging HTTP v1 sender. Authenticates with a service-account key file
 * (path in FCM_SERVICE_ACCOUNT_FILE, kept outside Git). When no file is configured, push is
 * disabled and only in-app notifications are used.
 */
@Component
public class FcmClient {

    private static final Logger log = LoggerFactory.getLogger(FcmClient.class);
    private static final String TOKEN_URI = "https://oauth2.googleapis.com/token";
    private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    /** Result of one send: whether the device token is permanently invalid and should be deleted. */
    public enum SendResult { SENT, INVALID_TOKEN, FAILED, DISABLED }

    private final JsonMapper json;
    private final RestClient http;
    private final String projectId;
    private final String clientEmail;
    private final PrivateKey privateKey;

    private String cachedAccessToken;
    private Instant cachedUntil = Instant.EPOCH;

    public FcmClient(AppProperties props, JsonMapper json) {
        this.json = json;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        this.http = RestClient.builder().requestFactory(factory).build();

        String file = props.push().fcmServiceAccountFile();
        String pid = null, email = null;
        PrivateKey key = null;
        if (file != null && !file.isBlank()) {
            try {
                JsonNode sa = json.readTree(Files.readString(Path.of(file)));
                pid = sa.path("project_id").asString();
                email = sa.path("client_email").asString();
                String pem = sa.path("private_key").asString()
                        .replace("-----BEGIN PRIVATE KEY-----", "")
                        .replace("-----END PRIVATE KEY-----", "")
                        .replaceAll("\\s", "");
                key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
                log.info("FCM push notifications enabled for project {}", pid);
            } catch (Exception e) {
                log.error("Could not load FCM service account file; push notifications disabled: {}", e.getMessage());
                pid = null;
                key = null;
            }
        } else {
            log.info("FCM_SERVICE_ACCOUNT_FILE not set: push notifications disabled (in-app notifications still work)");
        }
        this.projectId = pid;
        this.clientEmail = email;
        this.privateKey = key;
    }

    public boolean isEnabled() {
        return privateKey != null;
    }

    public SendResult send(String deviceToken, String title, String body, Map<String, String> data) {
        if (!isEnabled()) {
            return SendResult.DISABLED;
        }
        Map<String, Object> message = Map.of("message", Map.of(
                "token", deviceToken,
                "notification", Map.of("title", title, "body", body),
                "data", data,
                "android", Map.of("priority", "high")));
        try {
            http.post()
                    .uri("https://fcm.googleapis.com/v1/projects/{p}/messages:send", projectId)
                    .header("Authorization", "Bearer " + accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(message))
                    .retrieve()
                    .toBodilessEntity();
            return SendResult.SENT;
        } catch (HttpClientErrorException e) {
            String text = e.getResponseBodyAsString();
            if (e.getStatusCode().value() == 404 || text.contains("UNREGISTERED") || text.contains("INVALID_ARGUMENT")) {
                return SendResult.INVALID_TOKEN;
            }
            log.warn("FCM send failed: {} {}", e.getStatusCode(), text);
            return SendResult.FAILED;
        } catch (RuntimeException e) {
            log.warn("FCM send failed: {}", e.getMessage());
            return SendResult.FAILED;
        }
    }

    /** OAuth2 access token from a signed JWT assertion (service-account flow), cached until near expiry. */
    private synchronized String accessToken() {
        if (cachedAccessToken != null && Instant.now().isBefore(cachedUntil)) {
            return cachedAccessToken;
        }
        try {
            Instant now = Instant.now();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(clientEmail)
                    .audience(TOKEN_URI)
                    .claim("scope", SCOPE)
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(3600)))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
            jwt.sign(new RSASSASigner(privateKey));

            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
            form.add("assertion", jwt.serialize());
            String body = http.post().uri(TOKEN_URI)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            JsonNode n = json.readTree(body);
            cachedAccessToken = n.path("access_token").asString();
            cachedUntil = now.plusSeconds(Math.max(60, n.path("expires_in").asLong(3600) - 300));
            return cachedAccessToken;
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new IllegalStateException("Could not sign FCM token request", e);
        }
    }
}
