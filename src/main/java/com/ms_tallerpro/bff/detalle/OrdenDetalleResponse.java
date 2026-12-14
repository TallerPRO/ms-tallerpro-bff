package com.ms_tallerpro.bff.detalle;

import java.util.List;
import java.util.Map;

/**
 * Vista agregada de una orden para la pantalla de detalle del frontend: en una sola
 * llamada junta lo que antes requeria 4 (jobs + catalog x2 + audit).
 *
 * Los bloques se devuelven tal como los entrega cada microservicio (sin re-mapear sus
 * DTOs) para que un campo nuevo en un servicio no obligue a tocar el BFF.
 *
 * @param orden       OrdenServicioResponse de jobs (obligatorio: sin orden no hay detalle).
 * @param bahia       BahiaResponse de catalog, o null si la orden no tiene bahia o no se pudo obtener.
 * @param mecanico    MecanicoResponse de catalog, o null si no tiene mecanico o no se pudo obtener.
 * @param timeline    OrderTimelineSummary de audit, o null si no se pudo obtener.
 * @param completo    true si todos los bloques que correspondian se obtuvieron.
 * @param advertencias por que falta cada bloque (permiso, no encontrado, servicio caido).
 */
public record OrdenDetalleResponse(
        Map<String, Object> orden,
        Map<String, Object> bahia,
        Map<String, Object> mecanico,
        Map<String, Object> timeline,
        boolean completo,
        List<Advertencia> advertencias
) {
    /** Un bloque opcional que no se pudo armar. */
    public record Advertencia(String bloque, int estado, String mensaje) {}
}
