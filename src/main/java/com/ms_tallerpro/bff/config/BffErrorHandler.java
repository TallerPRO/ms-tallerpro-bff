package com.ms_tallerpro.bff.config;

import com.ms_tallerpro.bff.detalle.MicroservicioException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;

/**
 * Contrato de errores (ARQUITECTURA_ACCESO.md, seccion 8): microservicio caido -> 503 con
 * mensaje para el banner del frontend; error del microservicio -> mismo codigo. Nunca se
 * devuelve el stack trace ni el cuerpo interno del microservicio.
 */
@Slf4j
@RestControllerAdvice
public class BffErrorHandler {

    @ExceptionHandler(ResourceAccessException.class)
    ProblemDetail microservicioNoDisponible(ResourceAccessException ex, HttpServletRequest request) {
        log.warn("Microservicio no disponible para {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.SERVICE_UNAVAILABLE);
        problem.setTitle("Servicio no disponible");
        problem.setDetail("El servicio que atiende esta ruta no responde. Intenta nuevamente en unos instantes.");
        return problem;
    }

    @ExceptionHandler(MicroservicioException.class)
    ProblemDetail errorDelMicroservicio(MicroservicioException ex) {
        ProblemDetail problem = ProblemDetail.forStatus(ex.estado());
        switch (ex.estado().value()) {
            case 404 -> problem.setDetail("La orden no existe.");
            case 401, 403 -> problem.setDetail("No tienes permiso para ver esta orden.");
            default -> problem.setDetail("No se pudo obtener la orden.");
        }
        return problem;
    }
}
