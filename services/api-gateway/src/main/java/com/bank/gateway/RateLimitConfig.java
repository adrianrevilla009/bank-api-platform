package com.bank.gateway;

import java.security.Principal;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

/**
 * Limitación de uso por cliente (cubo de fichas en Redis). Al superarla el gateway responde 429 y la cabecera
 * Retry-After, tal como declara el contrato OpenAPI. Protege a los servicios de abusos y de clientes defectuosos.
 */
@Configuration
public class RateLimitConfig {

    /** Se limita por sujeto del token (usuario o cliente de servicio); sin token, por dirección. */
    @Bean
    KeyResolver principalKeyResolver() {
        return exchange -> exchange.getPrincipal().map(Principal::getName)
                .switchIfEmpty(Mono.fromSupplier(() -> exchange.getRequest().getRemoteAddress() == null
                        ? "anonymous" : exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()));
    }

    @Bean
    RedisRateLimiter defaultRateLimiter() {
        return new RedisRateLimiter(20, 40, 1); // 20 peticiones/s sostenidas, ráfaga de 40
    }
}
