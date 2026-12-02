package com.lumora.infrastructure.security;

import java.util.List;
import com.lumora.adapters.in.rest.ApiError;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;

@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {
    @Bean
    WebSecurityCustomizer rejectedRequestHandler(SecurityProblemWriter problems) {
        return web -> web.requestRejectedHandler((request, response, exception) ->
                problems.write(request, response, ApiError.VALIDATION_ERROR));
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityProblemWriter problems,
                                          AuthRateLimitFilter rateLimit) throws Exception {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            var roles = jwt.getClaimAsStringList("roles");
            return roles != null && roles.contains("USER")
                    ? List.of(new SimpleGrantedAuthority("ROLE_USER")) : List.of();
        });
        http
                // Header-only bearer authentication; no cookie or HTTP session authenticates requests.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.deny()))
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/users/me").hasRole("USER")
                        .requestMatchers(HttpMethod.GET, "/api/wallets", "/api/wallets/*", "/api/categories",
                                "/api/transactions", "/api/transactions/*").hasRole("USER")
                        .requestMatchers(HttpMethod.POST, "/api/wallets", "/api/categories", "/api/transactions").hasRole("USER")
                        .requestMatchers(HttpMethod.POST, "/api/assistant/chat", "/api/assistant/commands/*/confirm").hasRole("USER")
                        .requestMatchers(HttpMethod.POST, "/api/assistant/transcriptions", "/api/assistant/speech").hasRole("USER")
                        .requestMatchers(HttpMethod.GET, "/api/assistant/history").hasRole("USER")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) -> {
                            response.setHeader("WWW-Authenticate", "Bearer");
                            problems.write(request, response, ApiError.AUTH_UNAUTHENTICATED);
                        })
                        .accessDeniedHandler((request, response, exception) ->
                                problems.write(request, response, ApiError.AUTH_FORBIDDEN)))
                .oauth2ResourceServer(resource -> resource
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint((request, response, exception) -> {
                            response.setHeader("WWW-Authenticate", "Bearer");
                            problems.write(request, response, ApiError.AUTH_UNAUTHENTICATED);
                        })
                        .accessDeniedHandler((request, response, exception) ->
                                problems.write(request, response, ApiError.AUTH_FORBIDDEN)))
                .addFilterBefore(rateLimit, BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    FilterRegistrationBean<AuthRateLimitFilter> rateLimitRegistration(AuthRateLimitFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false); // Run once, inside Security, after the strict HTTP firewall.
        return registration;
    }
}
