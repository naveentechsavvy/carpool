package com.carpooling.integration;

import com.carpooling.config.AppProperties;
import com.carpooling.exception.ApiException;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

import java.util.Collection;

/**
 * Verifies Firebase Authentication ID tokens (issued to the app after Firebase phone sign-in)
 * using Google's public keys. No Firebase Admin SDK is needed.
 */
@Component
public class FirebaseIdTokenVerifier {

    private static final String JWKS =
            "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

    private final String projectId;
    private volatile NimbusJwtDecoder decoder;

    public FirebaseIdTokenVerifier(AppProperties props) {
        this.projectId = props.otp().firebaseProjectId();
    }

    /** Returns the verified phone number (E.164) from the token, or throws 401. */
    public String verifiedPhone(String idToken) {
        if (projectId == null || projectId.isBlank()) {
            throw ApiException.unavailable("FIREBASE_NOT_CONFIGURED", "Phone verification is not configured");
        }
        try {
            Jwt jwt = decoder().decode(idToken);
            String phone = jwt.getClaimAsString("phone_number");
            if (phone == null) {
                throw ApiException.unauthorized("PHONE_NOT_VERIFIED", "The phone number was not verified");
            }
            return phone;
        } catch (JwtException e) {
            throw ApiException.unauthorized("INVALID_PHONE_TOKEN", "Phone verification failed or expired");
        }
    }

    private NimbusJwtDecoder decoder() {
        if (decoder == null) {
            synchronized (this) {
                if (decoder == null) {
                    NimbusJwtDecoder d = NimbusJwtDecoder.withJwkSetUri(JWKS)
                            .jwsAlgorithm(SignatureAlgorithm.RS256).build();
                    OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<Collection<String>>(
                            JwtClaimNames.AUD, aud -> aud != null && aud.contains(projectId));
                    d.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                            JwtValidators.createDefaultWithIssuer("https://securetoken.google.com/" + projectId), audience));
                    decoder = d;
                }
            }
        }
        return decoder;
    }
}
