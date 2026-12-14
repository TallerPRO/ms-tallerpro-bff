package com.ms_tallerpro.bff;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Confianza cero: aunque se llegue al BFF saltandose el gateway, sin un JWT valido
 * responde 401 tanto en sus endpoints propios como en las rutas de proxy.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BffSecurityTests {

	@Autowired
	private MockMvc mockMvc;

	/** Sin tenant real en los tests: el decoder rechaza cualquier token. */
	@MockitoBean
	private JwtDecoder jwtDecoder;

	@Test
	void detalleSinTokenRespondeUnauthorized() throws Exception {
		mockMvc.perform(get("/api/bff/ordenes/8999408d-6c43-409d-a858-f50d7b75939b/detalle"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void proxySinTokenRespondeUnauthorized() throws Exception {
		mockMvc.perform(get("/api/v1/ordenes"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void tokenInvalidoRespondeUnauthorized() throws Exception {
		when(jwtDecoder.decode(anyString())).thenThrow(new BadJwtException("firma o issuer invalidos"));
		mockMvc.perform(get("/api/audit/timeline").header("Authorization", "Bearer no-es-un-jwt"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void healthEsPublico() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk());
	}
}
