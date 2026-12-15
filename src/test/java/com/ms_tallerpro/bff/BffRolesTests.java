package com.ms_tallerpro.bff;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.ResultMatcher;

import java.util.Arrays;
import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Autorizacion por rol en el BFF: un token valido sin el rol necesario recibe 403 sin llegar
 * al microservicio. Con el rol correcto la peticion pasa la seguridad; como en el test no hay
 * microservicios detras, el proxy responde 5xx en vez de 401/403.
 */
@SpringBootTest(properties = {
        // Destinos inexistentes: si la peticion pasa la seguridad, falla rapido al conectar.
        "tallerpro.bff.jobs-url=http://127.0.0.1:9",
        "tallerpro.bff.catalog-url=http://127.0.0.1:9",
        "tallerpro.bff.report-url=http://127.0.0.1:9",
        "tallerpro.bff.audit-url=http://127.0.0.1:9"
})
@AutoConfigureMockMvc
class BffRolesTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static RequestPostProcessor conRoles(String... roles) {
        return jwt()
                .jwt(j -> j.claim("roles", List.of(roles)))
                .authorities(Arrays.stream(roles)
                        .map(r -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + r))
                        .toList());
    }

    /** Paso la autorizacion del BFF: cualquier cosa menos 401/403. */
    private static ResultMatcher autorizado() {
        return r -> {
            int s = r.getResponse().getStatus();
            if (s == 401 || s == 403) {
                throw new AssertionError("Esperaba que el BFF dejara pasar la peticion y respondio " + s);
            }
        };
    }

    @Test
    void tokenSinRolesRespondeForbiddenEnTodo() throws Exception {
        for (String ruta : List.of("/api/v1/ordenes", "/api/v1/servicios", "/api/report/kpis",
                "/api/audit/timeline", "/api/v1/admin/kafka/topics", "/api/bff/ordenes/x/detalle")) {
            mockMvc.perform(get(ruta).with(conRoles())).andExpect(status().isForbidden());
        }
    }

    @Test
    void administradoresSoloParaAdmin() throws Exception {
        for (String rol : List.of("JefeTaller", "Mecanico", "Auditor", "Cliente")) {
            mockMvc.perform(get("/api/v1/admin/rabbit/queues").with(conRoles(rol))).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/kafka/topics").with(conRoles(rol))).andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/v1/admin/rabbit/queues").with(conRoles("Admin"))).andExpect(autorizado());
    }

    @Test
    void reportesParaAdminYJefeDeTaller() throws Exception {
        mockMvc.perform(get("/api/report/kpis").with(conRoles("Mecanico"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/report/kpis").with(conRoles("Cliente"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/report/kpis").with(conRoles("JefeTaller"))).andExpect(autorizado());
    }

    @Test
    void auditoriaParaAdminYAuditor() throws Exception {
        mockMvc.perform(get("/api/audit/timeline").with(conRoles("JefeTaller"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/audit/timeline").with(conRoles("Auditor"))).andExpect(autorizado());
    }

    @Test
    void clienteVeOrdenesPeroNoElDetalleInterno() throws Exception {
        mockMvc.perform(get("/api/v1/ordenes").with(conRoles("Cliente"))).andExpect(autorizado());
        mockMvc.perform(get("/api/bff/ordenes/x/detalle").with(conRoles("Cliente"))).andExpect(status().isForbidden());
    }

    @Test
    void catalogoLecturaParaTodosEscrituraSoloGestion() throws Exception {
        mockMvc.perform(get("/api/v1/servicios").with(conRoles("Mecanico"))).andExpect(autorizado());
        mockMvc.perform(post("/api/v1/servicios").with(conRoles("Mecanico"))).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/talleres/t1/bahias/b1").with(conRoles("Cliente"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/talleres/t1/bahias/b1/reserva").with(conRoles("JefeTaller"))).andExpect(autorizado());
    }
}
