package com.healthbridge.healthbridge.shared;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    private final String operatorPassword;

    public SecurityConfig(@Value("${healthbridge.security.operator-password:}") String operatorPassword) {
        this.operatorPassword = operatorPassword;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/v1/dlq", "/api/v1/dlq/**").hasRole("OPERATOR")
                        .requestMatchers("/api/v1/messages", "/api/v1/messages/**").hasRole("OPERATOR")
                        .requestMatchers("/actuator/metrics", "/actuator/metrics/**",
                                "/actuator/prometheus").hasRole("OPERATOR")
                        .requestMatchers(
                                "/api/v1/hl7",
                                "/actuator/health",
                                "/actuator/health/**",
                                "/swagger-ui/**",
                                "/v3/api-docs/**")
                        .permitAll()
                        .anyRequest().permitAll())
                .httpBasic(Customizer.withDefaults())
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "healthbridge.security.operator-password")
    UserDetailsService operatorUserDetailsService() {
        String encodedPassword =
                PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(operatorPassword);
        return new InMemoryUserDetailsManager(User.withUsername("operator")
                .password(encodedPassword)
                .roles("OPERATOR")
                .build());
    }
}
