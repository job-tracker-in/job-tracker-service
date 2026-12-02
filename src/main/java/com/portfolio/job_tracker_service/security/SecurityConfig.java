package com.portfolio.job_tracker_service.security;

import com.portfolio.job_tracker_service.config.KeycloakClientRoleConverter;
import com.portfolio.job_tracker_service.config.KeycloakRealmRoleConverter;
import com.portfolio.job_tracker_service.config.UserAutoCreateFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.ArrayList;
import java.util.Collection;

/**
 * Tokens are issued by Keycloak (realm "jobtracker"). The JwtDecoder is auto-configured by Spring Boot
 * from spring.security.oauth2.resourceserver.jwt.issuer-uri, which also validates the "iss" claim.
 * Permissions come from the "jobtracker-api" client roles, granted to every user via the realm default role.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final KeycloakClientRoleConverter keycloakClientRoleConverter;
    private final KeycloakRealmRoleConverter keycloakRealmRoleConverter;
    private final CorsConfigurationSource corsConfigurationSource;
    private final UserAutoCreateFilter userAutoCreateFilter;

    public SecurityConfig(KeycloakClientRoleConverter keycloakClientRoleConverter,
                          KeycloakRealmRoleConverter keycloakRealmRoleConverter,
                          CorsConfigurationSource corsConfigurationSource,
                          UserAutoCreateFilter userAutoCreateFilter) {
        this.keycloakClientRoleConverter = keycloakClientRoleConverter;
        this.keycloakRealmRoleConverter = keycloakRealmRoleConverter;
        this.corsConfigurationSource = corsConfigurationSource;
        this.userAutoCreateFilter = userAutoCreateFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        JwtAuthenticationConverter jwtAuthenticationConverter = new JwtAuthenticationConverter();
        jwtAuthenticationConverter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> authorities = new ArrayList<>();
            authorities.addAll(keycloakClientRoleConverter.convert(jwt));
            authorities.addAll(keycloakRealmRoleConverter.convert(jwt));
            return authorities;
        });

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(request ->
                        request.requestMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()
                                .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt ->
                        jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .addFilterAfter(userAutoCreateFilter, BearerTokenAuthenticationFilter.class);

        return http.build();
    }
}
