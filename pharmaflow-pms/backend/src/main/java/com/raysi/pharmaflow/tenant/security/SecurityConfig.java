package com.raysi.pharmaflow.tenant.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/settings/public", "/api/v1/tenant/settings/public").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/terminals/public").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/tenant/logo/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/platform/auth/login-step1", "/api/v1/platform/auth/login-step2").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/verify-credentials").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/send-registration-otp", "/api/v1/auth/verify-registration-otp").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/forgot-password/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/username-bloom-snapshot", "/api/v1/auth/check-username").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register-pharmacy").permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers("/api/v1/platform/**").hasRole("SUPER_ADMIN")
                        .requestMatchers("/api/v1/insights/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/settings", "/api/v1/tenant/settings").hasRole("ADMIN")
                        .requestMatchers("/api/v1/users/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/backups/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/backups/*/download*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/bills/*/void").hasAnyRole("ADMIN", "PHARMACIST")
                        .requestMatchers(
                                "/api/v1/catalog/**",
                                "/api/v1/inventory/**",
                                "/api/v1/suppliers/**",
                                "/api/v1/purchases/**",
                                "/api/v1/bills/**",
                                "/api/v1/returns/**",
                                "/api/v1/customers/**",
                                "/api/v1/shifts/**",
                                "/api/v1/compliance/**",
                                "/api/v1/sync/**"
                        ).hasAnyRole("ADMIN", "PHARMACIST", "CASHIER")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, authEx) -> {
                            res.setStatus(401);
                            res.setContentType("application/json");
                            res.getWriter().write("{\"status\":401,\"code\":\"UNAUTHORIZED\",\"message\":\"Authentication required\"}");
                        })
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of("*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
