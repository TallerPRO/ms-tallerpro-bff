package com.ms_tallerpro.bff.detalle;

import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Endpoints propios del BFF (todo lo demas bajo /api/** es proxy a los microservicios).
 * Los permisos por rol los aplica cada microservicio con el token reenviado.
 */
@RestController
@RequestMapping("/api/bff")
public class OrdenDetalleController {

    private final OrdenDetalleService service;

    public OrdenDetalleController(OrdenDetalleService service) {
        this.service = service;
    }

    /** Detalle completo de una orden: orden + bahia + mecanico + timeline de auditoria. */
    @GetMapping("/ordenes/{id}/detalle")
    public OrdenDetalleResponse detalle(@PathVariable UUID id,
                                        @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return service.detalle(id, authorization);
    }
}
