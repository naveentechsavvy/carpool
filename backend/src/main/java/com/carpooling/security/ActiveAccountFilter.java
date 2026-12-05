package com.carpooling.security;

import com.carpooling.entity.User;
import com.carpooling.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Access tokens live up to 15 minutes. This filter makes suspension/deactivation take effect
 * immediately: a valid token for an account that is no longer ACTIVE is rejected.
 */
public class ActiveAccountFilter extends OncePerRequestFilter {

    private final UserRepository users;
    private final JsonSecurityErrorHandler errors;

    public ActiveAccountFilter(UserRepository users, JsonSecurityErrorHandler errors) {
        this.users = users;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            UUID userId;
            try {
                userId = UUID.fromString(jwt.getToken().getSubject());
            } catch (IllegalArgumentException e) {
                errors.write(response, request, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Invalid token");
                return;
            }
            User.Status status = users.findById(userId).map(User::getStatus).orElse(null);
            if (status != User.Status.ACTIVE) {
                SecurityContextHolder.clearContext();
                errors.write(response, request, HttpStatus.UNAUTHORIZED, "ACCOUNT_INACTIVE",
                        "This account is not active. Please log in again or contact support.");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
