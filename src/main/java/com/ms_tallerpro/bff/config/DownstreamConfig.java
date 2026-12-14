package com.ms_tallerpro.bff.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cliente HTTP con el que el BFF consulta a los microservicios para armar vistas
 * agregadas. Timeouts cortos: si un servicio no responde, el BFF degrada la respuesta
 * en vez de dejar al frontend esperando.
 */
@Configuration
public class DownstreamConfig {

    @Bean
    RestClient downstreamRestClient(RestClient.Builder builder, BffProperties props) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(props.connectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(props.readTimeout());
        return builder.requestFactory(factory).build();
    }

    /** Hilos virtuales para consultar catalog y audit en paralelo (llamadas bloqueantes cortas). */
    @Bean(destroyMethod = "close")
    ExecutorService downstreamExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
