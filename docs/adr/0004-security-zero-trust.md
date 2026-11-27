# ADR 0004 — Seguridad por capas (confianza cero)

- Estado: aceptada

## Decisión
- Identidad con Keycloak (OIDC). Usuarios con PKCE; servicios con client credentials y scopes mínimos.
- El gateway valida el JWT en el borde **y cada servicio lo vuelve a validar**: no se confía en que "ya lo hizo el de delante".
- mTLS obligatorio entre servicios (Istio `STRICT`) y autorización por identidad de carga de trabajo.
- Cilium segmenta la red hasta capa 7 (qué métodos y rutas puede llamar cada servicio).
- Kyverno rechaza en el clúster imágenes sin firmar, contenedores root o sin límites.
- Autorización de objeto en el servicio dueño del dato (BOLA): otro usuario recibe 404.

## Consecuencias
- Más piezas que operar, pero ninguna capa por sí sola es el único control.
