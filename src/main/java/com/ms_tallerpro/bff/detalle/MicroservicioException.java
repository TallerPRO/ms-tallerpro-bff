package com.ms_tallerpro.bff.detalle;

import org.springframework.http.HttpStatusCode;

/**
 * El microservicio que tiene el dato principal respondio con error (p. ej. jobs con
 * 404 o 403). El BFF devuelve el mismo codigo al frontend para que muestre el mensaje
 * correcto, no un 500 generico.
 */
public class MicroservicioException extends RuntimeException {

    private final HttpStatusCode estado;

    public MicroservicioException(String servicio, HttpStatusCode estado) {
        super(servicio + " respondio " + estado.value());
        this.estado = estado;
    }

    public HttpStatusCode estado() {
        return estado;
    }
}
