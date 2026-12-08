
package com.example.GATEPath.Security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class WebSecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http

            // Route Authorization
            .authorizeHttpRequests(auth -> auth

                // Public pages and static resources
                .requestMatchers(
                    "/",
                    "/css/**",
                    "/js/**",
                    "/images/**",
                    "/login",
                    "/register",
                    "/forgot-password",
                    "/reset-password",
                    "/syllabus",
                    "/study-material",
                    "/pyqs"
                ).permitAll()

                // Protected Practice and Mock Test pages
                .requestMatchers(
                    "/practice",
                    "/practice/**",
                    "/mock-tests",
                    "/mock-tests/**",
                    "/profile",
                    "/my-progress"
                ).authenticated()

                // All remaining routes require authentication
                .anyRequest().authenticated()
            )

            // Login Configuration
            .formLogin(form -> form
                .loginPage("/login")
                .permitAll()
            );

        // CSRF protection remains ENABLED by default.
        // Fetch/AJAX POST requests must send the CSRF token.

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
