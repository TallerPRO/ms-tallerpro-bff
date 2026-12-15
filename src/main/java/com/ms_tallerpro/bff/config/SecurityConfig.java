package com.ms_tallerpro.bff.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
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
 * (confianza cero).
 *
 * Autorizacion en dos niveles:
 * - BFF (aqui, 403): regla gruesa por prefijo de ruta y metodo, con los app roles del claim
 *   "roles". Un token valido pero sin el rol necesario no llega a ningun microservicio.
 * - Microservicio (@PreAuthorize, 403): regla fina por endpoint (por ejemplo, solo Admin
 *   crea bahias). El BFF reenvia el mismo Authorization para que puedan decidirla.
 *
 * TALLERPRO_JWT_ENABLED=false desactiva la validacion para desarrollo local sin tenant
 * (application-prod.yml la deja fija en true).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC = {"/actuator/health", "/actuator/health/**", "/actuator/info"};

    // App roles de la App Registration "TallerPro" (API).
    static final String ADMIN = "Admin";
    static final String JEFE_TALLER = "JefeTaller";
    static final String MECANICO = "Mecanico";
    static final String AUDITOR = "Auditor";
    static final String CLIENTE = "Cliente";

    @Bean
    @ConditionalOnProperty(prefix = "tallerpro.security", name = "jwt-enabled", havingValue = "true", matchIfMissing = true)
    SecurityFilterChain jwtFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC).permitAll()
                        // Plataforma: administradores de Kafka y RabbitMQ.
                        .requestMatchers("/api/v1/admin/**").hasRole(ADMIN)
                        // Indicadores operativos y trazabilidad.
                        .requestMatchers("/api/report/**").hasAnyRole(ADMIN, JEFE_TALLER)
                        .requestMatchers("/api/audit/**").hasAnyRole(ADMIN, AUDITOR)
                        // Detalle agregado (jobs + audit): personal del taller y auditoria.
                        .requestMatchers("/api/bff/**").hasAnyRole(ADMIN, JEFE_TALLER, MECANICO, AUDITOR)
                        // Ordenes: todos los roles; el Cliente solo crea y ve las suyas (regla fina en jobs).
                        .requestMatchers("/api/v1/ordenes/**").hasAnyRole(ADMIN, JEFE_TALLER, MECANICO, AUDITOR, CLIENTE)
                        // Catalogo: lectura para todos; escritura solo gestion.
                        .requestMatchers(HttpMethod.GET, "/api/v1/talleres/**", "/api/v1/servicios/**")
                                .hasAnyRole(ADMIN, JEFE_TALLER, MECANICO, AUDITOR, CLIENTE)
                        .requestMatchers("/api/v1/talleres/**", "/api/v1/servicios/**").hasAnyRole(ADMIN, JEFE_TALLER)
                        // Cualquier otra ruta: token valido con algun rol de la aplicacion.
                        .anyRequest().hasAnyRole(ADMIN, JEFE_TALLER, MECANICO, AUDITOR, CLIENTE))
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
