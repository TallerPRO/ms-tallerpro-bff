package com.ms_tallerpro.bff.detalle;

import com.ms_tallerpro.bff.config.BffProperties;
import com.ms_tallerpro.bff.detalle.OrdenDetalleResponse.Advertencia;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * Arma el detalle de una orden consultando a jobs, catalog y audit con el JWT del usuario.
 *
 *  1. jobs  GET /api/v1/ordenes/{id}                          (obligatorio)
 *  2. en paralelo, segun lo que traiga la orden:
 *     catalog GET /api/v1/talleres/{tallerId}/bahias/{bahiaId}
 *     catalog GET /api/v1/talleres/{tallerId}/mecanicos/{mecanicoId}
 *     audit   GET /api/audit/orders/{id}/timeline
 *
 * Si falla la orden, el error se propaga con su codigo (404, 403, 503). Si falla un bloque
 * opcional (p. ej. un JefeTaller no tiene rol para ver auditoria -> 403), el detalle se
 * entrega igual sin ese bloque y con una advertencia: degradacion en vez de error total.
 */
@Slf4j
@Service
public class OrdenDetalleService {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {};

    private final RestClient client;
    private final BffProperties props;
    private final ExecutorService executor;

    public OrdenDetalleService(RestClient downstreamRestClient, BffProperties props, ExecutorService downstreamExecutor) {
        this.client = downstreamRestClient;
        this.props = props;
        this.executor = downstreamExecutor;
    }

    public OrdenDetalleResponse detalle(UUID ordenId, String authorization) {
        Map<String, Object> orden = obtenerOrden(ordenId, authorization);

        String tallerId = texto(orden.get("tallerId"));
        String bahiaId = texto(orden.get("bahiaId"));
        String mecanicoId = texto(orden.get("mecanicoId"));

        List<Advertencia> advertencias = Collections.synchronizedList(new ArrayList<>());

        CompletableFuture<Map<String, Object>> bahia = (tallerId != null && bahiaId != null)
                ? opcional("bahia", advertencias, authorization,
                        props.catalogUrl() + "/api/v1/talleres/{tallerId}/bahias/{bahiaId}", tallerId, bahiaId)
                : CompletableFuture.completedFuture(null);

        CompletableFuture<Map<String, Object>> mecanico = (tallerId != null && mecanicoId != null)
                ? opcional("mecanico", advertencias, authorization,
                        props.catalogUrl() + "/api/v1/talleres/{tallerId}/mecanicos/{mecanicoId}", tallerId, mecanicoId)
                : CompletableFuture.completedFuture(null);

        CompletableFuture<Map<String, Object>> timeline = opcional("timeline", advertencias, authorization,
                props.auditUrl() + "/api/audit/orders/{orderId}/timeline", ordenId);

        CompletableFuture.allOf(bahia, mecanico, timeline).join();

        List<Advertencia> ordenadas = new ArrayList<>(advertencias);
        ordenadas.sort((a, b) -> a.bloque().compareTo(b.bloque()));
        return new OrdenDetalleResponse(orden, bahia.join(), mecanico.join(), timeline.join(),
                ordenadas.isEmpty(), List.copyOf(ordenadas));
    }

    private Map<String, Object> obtenerOrden(UUID ordenId, String authorization) {
        try {
            Map<String, Object> orden = get(props.jobsUrl() + "/api/v1/ordenes/{id}", authorization, ordenId);
            if (orden == null) {
                throw new MicroservicioException("jobs", org.springframework.http.HttpStatus.BAD_GATEWAY);
            }
            return orden;
        } catch (RestClientResponseException e) {
            log.info("jobs respondio {} para la orden {}", e.getStatusCode().value(), ordenId);
            throw new MicroservicioException("jobs", e.getStatusCode());
        }
        // ResourceAccessException (jobs caido / timeout) sube tal cual -> 503 en BffErrorHandler.
    }

    /** Bloque opcional: cualquier error queda como advertencia y el bloque en null. */
    private CompletableFuture<Map<String, Object>> opcional(String bloque, List<Advertencia> advertencias,
                                                           String authorization, String uri, Object... vars) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return get(uri, authorization, vars);
            } catch (RestClientResponseException e) {
                int estado = e.getStatusCode().value();
                log.info("Bloque '{}' omitido: el microservicio respondio {}", bloque, estado);
                advertencias.add(new Advertencia(bloque, estado, mensaje(estado)));
            } catch (ResourceAccessException e) {
                log.warn("Bloque '{}' omitido: microservicio no disponible ({})", bloque, e.getMessage());
                advertencias.add(new Advertencia(bloque, 503, mensaje(503)));
            } catch (RuntimeException e) {
                log.warn("Bloque '{}' omitido por error inesperado", bloque, e);
                advertencias.add(new Advertencia(bloque, 502, mensaje(502)));
            }
            return null;
        }, executor);
    }

    private Map<String, Object> get(String uri, String authorization, Object... vars) {
        return client.get()
                .uri(uri, vars)
                .headers(h -> {
                    if (authorization != null && !authorization.isBlank()) {
                        h.set(HttpHeaders.AUTHORIZATION, authorization);
                    }
                })
                .retrieve()
                .body(JSON);
    }

    private static String mensaje(int estado) {
        return switch (estado) {
            case 401, 403 -> "Tu rol no tiene permiso para ver esta informacion";
            case 404 -> "No se encontro la informacion asociada a la orden";
            case 503 -> "El servicio que entrega esta informacion no esta disponible";
            default -> "No se pudo obtener esta informacion";
        };
    }

    private static String texto(Object v) {
        return v == null || v.toString().isBlank() ? null : v.toString();
    }
}
