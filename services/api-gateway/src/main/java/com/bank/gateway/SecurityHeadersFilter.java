package com.bank.gateway;

import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** Cabeceras de seguridad en todas las respuestas y propagación del identificador de correlación. */
@Configuration
public class SecurityHeadersFilter {

    public static final String CORRELATION = "X-Correlation-Id";

    @Bean
    GlobalFilter securityHeaders() {
        return new OrderedGlobalFilter();
    }

    static class OrderedGlobalFilter implements GlobalFilter, Ordered {
        @Override
        public Mono<Void> filter(ServerWebExchange exchange, org.springframework.cloud.gateway.filter.GatewayFilterChain chain) {
            String correlation = exchange.getRequest().getHeaders().getFirst(CORRELATION);
            String id = correlation == null || correlation.isBlank() ? UUID.randomUUID().toString() : correlation;
            var mutated = exchange.mutate().request(r -> r.header(CORRELATION, id)).build();
            HttpHeaders headers = mutated.getResponse().getHeaders();
            headers.set(CORRELATION, id);
            headers.set("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("Cache-Control", "no-store");
            // El limitador responde 429 sin Retry-After; el contrato OpenAPI lo exige, así que se añade antes de enviar.
            mutated.getResponse().beforeCommit(() -> {
                if (mutated.getResponse().getStatusCode() != null && mutated.getResponse().getStatusCode().value() == 429) {
                    mutated.getResponse().getHeaders().set(HttpHeaders.RETRY_AFTER, "1");
                }
                return Mono.empty();
            });
            return chain.filter(mutated);
        }

        @Override
        public int getOrder() {
            return Ordered.HIGHEST_PRECEDENCE;
        }
    }
}
