package com.bank.common.web;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Acceso al sujeto autenticado (claim sub del JWT) y al token para propagarlo a otros servicios. */
public final class CurrentUser {

    private CurrentUser() {
    }

    private static Jwt jwt() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            return jwt;
        }
        throw new IllegalStateException("No hay un JWT en el contexto de seguridad");
    }

    public static UUID subject() {
        return UUID.fromString(jwt().getSubject());
    }

    public static String token() {
        return jwt().getTokenValue();
    }
}
