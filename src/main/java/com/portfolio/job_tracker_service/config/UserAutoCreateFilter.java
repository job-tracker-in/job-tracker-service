package com.portfolio.job_tracker_service.config;

import com.portfolio.job_tracker_service.model.UserDetails;
import com.portfolio.job_tracker_service.service.impl.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserAutoCreateFilter extends OncePerRequestFilter {

    private final UserService userService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

            if (authentication != null &&
                    authentication.isAuthenticated() &&
                    authentication.getPrincipal() instanceof Jwt jwt) {

                String userId = jwt.getClaimAsString("sub");
                String email = jwt.getClaimAsString("email");

                if (userId != null && !userId.isBlank()) {
                    String firstName = extractFirstName(jwt);
                    String lastName = extractLastName(jwt);

                    boolean emailVerified = Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"));

                    UserDetails user = userService.findOrCreateUser(
                            new UserDetails(UUID.fromString(userId), firstName, lastName, email, ""),
                            emailVerified);
                    request.setAttribute("currentUser", user);
                    log.debug("User loaded: {}", email);
                }
            }
        } catch (Exception e) {
            log.error("Error in UserAutoCreateFilter - continuing request processing", e);
        }

        filterChain.doFilter(request, response);
    }

    // Keycloak puts standard OIDC profile claims at the top level of the access token
    // (profile scope): given_name, family_name, name.
    private String extractFirstName(Jwt jwt) {
        String given = jwt.getClaimAsString("given_name");
        if (given != null && !given.isBlank()) return given;
        String fullName = nullToEmpty(jwt.getClaimAsString("name"));
        int space = fullName.indexOf(' ');
        return space > 0 ? fullName.substring(0, space) : fullName;
    }

    private String extractLastName(Jwt jwt) {
        String family = jwt.getClaimAsString("family_name");
        if (family != null && !family.isBlank()) return family;
        String fullName = nullToEmpty(jwt.getClaimAsString("name"));
        int space = fullName.indexOf(' ');
        return space > 0 ? fullName.substring(space + 1) : "";
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator") || path.startsWith("/public");
    }
}
