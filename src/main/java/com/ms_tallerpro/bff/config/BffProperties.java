package com.ms_tallerpro.bff.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Direcciones internas de los microservicios (red "apps" en docker-compose.prod.yml) y
 * timeouts de las llamadas del BFF. Las mismas URLs alimentan las rutas del proxy
 * (application.yml) y los clientes del detalle agregado, para que no diverjan.
 */
@ConfigurationProperties(prefix = "tallerpro.bff")
public record BffProperties(
        String jobsUrl,
        String catalogUrl,
        String reportUrl,
        String auditUrl,
        Duration connectTimeout,
        Duration readTimeout
) {
    public BffProperties {
        if (connectTimeout == null) connectTimeout = Duration.ofSeconds(2);
        if (readTimeout == null) readTimeout = Duration.ofSeconds(5);
    }
}
