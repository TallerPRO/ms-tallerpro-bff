package com.ms_tallerpro.bff.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Flujo del Caso 3: JWT -> API Gateway -> BFF -> microservicio.
 *
 * El BFF vuelve a validar el token (firma, iss, aud, exp) aunque ya lo haya hecho el
 * gateway: si alguien llega a la red interna saltandose el gateway, igual recibe 401
 * (confianza cero). La autorizacion por rol (403) sigue en cada microservicio con
 * @PreAuthorize; el BFF reenvia el mismo Authorization para que puedan decidirla.
 *
 * TALLERPRO_JWT_ENABLED=false desactiva la validacion para desarrollo local sin tenant
 * (application-prod.yml la deja fija en true).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC = {"/actuator/health", "/actuator/health/**", "/actuator/info"};

    @Bean
    @ConditionalOnProperty(prefix = "tallerpro.security", name = "jwt-enabled", havingValue = "true", matchIfMissing = true)
    SecurityFilterChain jwtFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    @Bean
    @ConditionalOnProperty(prefix = "tallerpro.security", name = "jwt-enabled", havingValue = "false")
    SecurityFilterChain openFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    /** App roles de Azure AD (claim "roles") -> ROLE_Admin, ROLE_JefeTaller, ... */
    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
