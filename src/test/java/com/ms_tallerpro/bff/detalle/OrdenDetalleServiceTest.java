package com.ms_tallerpro.bff.detalle;

import com.ms_tallerpro.bff.config.BffProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.GET;

class OrdenDetalleServiceTest {

    private static final String TOKEN = "Bearer token-de-prueba";
    private static final UUID ORDEN = UUID.fromString("8999408d-6c43-409d-a858-f50d7b75939b");
    private static final String TALLER = "11111111-1111-1111-1111-111111111111";
    private static final String BAHIA = "22222222-2222-2222-2222-222222222222";
    private static final String MECANICO = "33333333-3333-3333-3333-333333333333";

    private final BffProperties props = new BffProperties("http://jobs", "http://catalog", "http://report", "http://audit",
            Duration.ofSeconds(1), Duration.ofSeconds(1));

    private MockRestServiceServer server;
    private ExecutorService executor;
    private OrdenDetalleService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        executor = Executors.newVirtualThreadPerTaskExecutor();
        service = new OrdenDetalleService(builder.build(), props, executor);
    }

    @AfterEach
    void tearDown() {
        executor.close();
    }

    private static String orden(String bahiaId, String mecanicoId) {
        return """
                {"id":"%s","tallerId":"%s","estado":"EN_REPARACION","vehiculoPatente":"BB1111",
                 "bahiaId":%s,"mecanicoId":%s,"total":95960}
                """.formatted(ORDEN, TALLER,
                bahiaId == null ? "null" : "\"" + bahiaId + "\"",
                mecanicoId == null ? "null" : "\"" + mecanicoId + "\"");
    }

    private void esperarOrden(String json) {
        server.expect(requestTo("http://jobs/api/v1/ordenes/" + ORDEN))
                .andExpect(method(GET))
                .andExpect(header("Authorization", TOKEN))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    @Test
    void juntaOrdenBahiaMecanicoYTimelineReenviandoElToken() {
        esperarOrden(orden(BAHIA, MECANICO));
        server.expect(requestTo("http://catalog/api/v1/talleres/" + TALLER + "/bahias/" + BAHIA))
                .andExpect(header("Authorization", TOKEN))
                .andRespond(withSuccess("{\"id\":\"" + BAHIA + "\",\"nombre\":\"Bahia 1\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://catalog/api/v1/talleres/" + TALLER + "/mecanicos/" + MECANICO))
                .andExpect(header("Authorization", TOKEN))
                .andRespond(withSuccess("{\"id\":\"" + MECANICO + "\",\"nombre\":\"Juan Perez\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://audit/api/audit/orders/" + ORDEN + "/timeline"))
                .andExpect(header("Authorization", TOKEN))
                .andRespond(withSuccess("{\"orderId\":\"" + ORDEN + "\",\"events\":[],\"completo\":false}", MediaType.APPLICATION_JSON));

        OrdenDetalleResponse r = service.detalle(ORDEN, TOKEN);

        server.verify();
        assertThat(r.orden()).containsEntry("vehiculoPatente", "BB1111");
        assertThat(r.bahia()).containsEntry("nombre", "Bahia 1");
        assertThat(r.mecanico()).containsEntry("nombre", "Juan Perez");
        assertThat(r.timeline()).containsEntry("orderId", ORDEN.toString());
        assertThat(r.completo()).isTrue();
        assertThat(r.advertencias()).isEmpty();
    }

    @Test
    void sinPermisoDeAuditoriaEntregaElDetalleSinTimeline() {
        esperarOrden(orden(BAHIA, null));
        server.expect(requestTo("http://catalog/api/v1/talleres/" + TALLER + "/bahias/" + BAHIA))
                .andRespond(withSuccess("{\"nombre\":\"Bahia 1\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://audit/api/audit/orders/" + ORDEN + "/timeline"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        OrdenDetalleResponse r = service.detalle(ORDEN, TOKEN);

        server.verify();
        assertThat(r.bahia()).isNotNull();
        assertThat(r.mecanico()).isNull();
        assertThat(r.timeline()).isNull();
        assertThat(r.completo()).isFalse();
        assertThat(r.advertencias()).singleElement()
                .satisfies(a -> {
                    assertThat(a.bloque()).isEqualTo("timeline");
                    assertThat(a.estado()).isEqualTo(403);
                });
    }

    @Test
    void ordenSinBahiaNiMecanicoSoloConsultaAuditoria() {
        esperarOrden(orden(null, null));
        server.expect(requestTo("http://audit/api/audit/orders/" + ORDEN + "/timeline"))
                .andRespond(withSuccess("{\"events\":[]}", MediaType.APPLICATION_JSON));

        OrdenDetalleResponse r = service.detalle(ORDEN, TOKEN);

        server.verify(); // falla si se hubiera llamado a catalog
        assertThat(r.completo()).isTrue();
    }

    @Test
    void auditoriaCaidaQuedaComoAdvertencia503() {
        esperarOrden(orden(null, null));
        server.expect(requestTo("http://audit/api/audit/orders/" + ORDEN + "/timeline"))
                .andRespond(req -> { throw new java.net.ConnectException("Connection refused"); });

        OrdenDetalleResponse r = service.detalle(ORDEN, TOKEN);

        assertThat(r.timeline()).isNull();
        assertThat(r.advertencias()).singleElement()
                .satisfies(a -> assertThat(a.estado()).isEqualTo(503));
    }

    @Test
    void ordenInexistentePropagaEl404() {
        server.expect(requestTo("http://jobs/api/v1/ordenes/" + ORDEN)).andRespond(withResourceNotFound());

        assertThatThrownBy(() -> service.detalle(ORDEN, TOKEN))
                .isInstanceOf(MicroservicioException.class)
                .satisfies(e -> assertThat(((MicroservicioException) e).estado().value()).isEqualTo(404));
    }

    @Test
    void jobsCaidoSubeComoResourceAccessException() {
        server.expect(requestTo("http://jobs/api/v1/ordenes/" + ORDEN))
                .andRespond(req -> { throw new java.net.ConnectException("Connection refused"); });

        assertThatThrownBy(() -> service.detalle(ORDEN, TOKEN))
                .isInstanceOf(ResourceAccessException.class);
    }
}
