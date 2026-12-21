package com.moneytransfer.security;

import com.moneytransfer.audit.AuditAction;
import com.moneytransfer.audit.AuditOutcome;
import com.moneytransfer.audit.AuditService;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.common.error.Problems;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The application is an OAuth2 Resource Server: it sees no passwords and keeps no sessions. Keycloak issues the
 * token; here we only verify its signature (with the public key from JWKS), expiry, issuer and audience.
 */
@Configuration
class SecurityConfig {

    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    SecurityConfig(ObjectMapper objectMapper, AuditService auditService) {
        this.objectMapper = objectMapper;
        this.auditService = auditService;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        JwtAuthenticationConverter jwtConverter = new JwtAuthenticationConverter();
        jwtConverter.setJwtGrantedAuthoritiesConverter(new KeycloakRoleConverter());

        return http
                // CSRF is a risk for cookies that browsers send automatically. There are no cookies here.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        // Actuator runs on a separate port (9000) that is not exposed.
                        .requestMatchers(EndpointRequest.to("health", "prometheus")).permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/transfers").hasAuthority(CurrentUser.ROLE_CUSTOMER)
                        .requestMatchers("/api/v1/ops/**").hasAuthority(CurrentUser.ROLE_OPERATION)
                        .requestMatchers("/api/v1/**")
                        .hasAnyAuthority(CurrentUser.ROLE_CUSTOMER, CurrentUser.ROLE_OPERATION)
                        // Every path not listed is closed, so a new endpoint cannot be left open by accident.
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter))
                        .authenticationEntryPoint(unauthenticated())
                        .accessDeniedHandler(accessDenied()))
                .build();
    }

    private AuthenticationEntryPoint unauthenticated() {
        return (request, response, ex) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            response.setStatus(ErrorCode.UNAUTHENTICATED.status().value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(),
                    Problems.of(ErrorCode.UNAUTHENTICATED, "A valid token is required."));
        };
    }

    private AccessDeniedHandler accessDenied() {
        return (request, response, ex) -> {
            CurrentUser user = CurrentUser.from(SecurityContextHolder.getContext().getAuthentication());
            auditService.record(user, AuditAction.ENDPOINT_ACCESS, AuditOutcome.DENIED, null,
                    request.getMethod() + " " + request.getRequestURI());
            response.setStatus(ErrorCode.ACCESS_DENIED.status().value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(),
                    Problems.of(ErrorCode.ACCESS_DENIED, "You are not allowed to do this."));
        };
    }
}
