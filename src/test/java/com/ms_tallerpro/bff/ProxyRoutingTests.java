package com.ms_tallerpro.bff;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proxy de punta a punta contra un "microservicio" HTTP falso: cada prefijo llega al
 * servicio correcto con el mismo Authorization que mando el gateway, y /api/bff/** no
 * se proxea (lo atiende el propio BFF).
 *
 * Corre con TALLERPRO_JWT_ENABLED=false para no depender de un tenant; la validacion del
 * token se prueba aparte en BffSecurityTests.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "tallerpro.security.jwt-enabled=false")
class ProxyRoutingTests {

    /** "servicio|metodo ruta|authorization" de cada request que llega al backend falso. */
    private static final List<String> RECIBIDAS = new CopyOnWriteArrayList<>();
    /** Un servidor HTTP falso por microservicio, cada uno en su propio puerto. */
    private static final Map<String, HttpServer> FALSOS = new LinkedHashMap<>();

    static {
        for (String servicio : List.of("jobs", "catalog", "report", "audit")) {
            FALSOS.put(servicio, iniciarFalso(servicio));
        }
    }

    private static HttpServer iniciarFalso(String servicio) {
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            s.createContext("/", ex -> {
                String query = ex.getRequestURI().getRawQuery();
                RECIBIDAS.add(servicio + "|" + ex.getRequestMethod() + " " + ex.getRequestURI().getRawPath()
                        + (query == null ? "" : "?" + query) + "|" + ex.getRequestHeaders().getFirst("Authorization"));
                byte[] body = ("{\"servicio\":\"" + servicio + "\"}").getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
                ex.close();
            });
            s.start();
            return s;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        FALSOS.forEach((servicio, s) ->
                r.add("tallerpro.bff." + servicio + "-url", () -> "http://127.0.0.1:" + s.getAddress().getPort()));
    }

    @AfterAll
    static void detener() {
        FALSOS.values().forEach(s -> s.stop(0));
    }

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void limpiar() {
        RECIBIDAS.clear();
    }

    private HttpResponse<String> get(String ruta) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta))
                        .header("Authorization", "Bearer token-del-usuario").GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void cadaPrefijoLlegaAsuMicroservicioConElMismoToken() throws Exception {
        assertThat(get("/api/v1/ordenes?estado=RECEPCIONADA").statusCode()).isEqualTo(200);
        assertThat(get("/api/v1/talleres/t1/bahias").statusCode()).isEqualTo(200);
        assertThat(get("/api/v1/servicios").statusCode()).isEqualTo(200);
        assertThat(get("/api/report/kpis").statusCode()).isEqualTo(200);
        assertThat(get("/api/audit/timeline").statusCode()).isEqualTo(200);
        assertThat(get("/api/v1/admin/kafka/topics").statusCode()).isEqualTo(200);
        assertThat(get("/api/v1/admin/rabbit/queues").statusCode()).isEqualTo(200);

        assertThat(RECIBIDAS).containsExactly(
                "jobs|GET /api/v1/ordenes?estado=RECEPCIONADA|Bearer token-del-usuario",
                "catalog|GET /api/v1/talleres/t1/bahias|Bearer token-del-usuario",
                "catalog|GET /api/v1/servicios|Bearer token-del-usuario",
                "report|GET /api/report/kpis|Bearer token-del-usuario",
                "audit|GET /api/audit/timeline|Bearer token-del-usuario",
                "jobs|GET /api/v1/admin/kafka/topics|Bearer token-del-usuario",
                "jobs|GET /api/v1/admin/rabbit/queues|Bearer token-del-usuario");
    }

    @Test
    void detalleLoArmaElBffConsultandoJobsYAudit() throws Exception {
        HttpResponse<String> r = get("/api/bff/ordenes/8999408d-6c43-409d-a858-f50d7b75939b/detalle");

        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(r.body()).contains("\"servicio\":\"jobs\"", "\"servicio\":\"audit\"", "\"completo\":true");
        assertThat(RECIBIDAS).containsExactlyInAnyOrder(
                "jobs|GET /api/v1/ordenes/8999408d-6c43-409d-a858-f50d7b75939b|Bearer token-del-usuario",
                "audit|GET /api/audit/orders/8999408d-6c43-409d-a858-f50d7b75939b/timeline|Bearer token-del-usuario");
    }

    @Test
    void rutaDesconocidaNoSeProxea() throws Exception {
        assertThat(get("/api/otra-cosa").statusCode()).isEqualTo(404);
        assertThat(RECIBIDAS).isEmpty();
    }
}
