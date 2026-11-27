package com.bank.payments.client;

import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;

/** Obtiene (y cachea hasta que caduque) el token de servicio de payments-service con client credentials. */
@Component
public class ServiceTokenInterceptor {

    private static final String REGISTRATION = "payments-service";

    private final OAuth2AuthorizedClientManager manager;

    public ServiceTokenInterceptor(OAuth2AuthorizedClientManager manager) {
        this.manager = manager;
    }

    public String token() {
        var client = manager.authorize(OAuth2AuthorizeRequest.withClientRegistrationId(REGISTRATION)
                .principal(REGISTRATION).build());
        if (client == null) {
            throw new DownstreamUnavailableException("servidor de autorización", null);
        }
        return client.getAccessToken().getTokenValue();
    }
}
