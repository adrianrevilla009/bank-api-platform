# Guía de estilo de APIs

Esta guía es la versión legible de las reglas que ya comprueba `governance/spectral/ruleset.yaml` en cada pull request.
Lo que está aquí y no está en el linter es criterio de revisión humana.

## Diseño de recursos
- Los recursos son sustantivos en plural y en kebab-case: `/v1/accounts`, `/v1/payments`. Nunca verbos en la ruta.
- La versión mayor va en la ruta (`/v1/`). Solo cambia cuando hay un cambio incompatible, y entonces conviven dos versiones.
- Los identificadores son UUID opacos. Nunca se exponen identificadores secuenciales ni claves de base de datos.
- Los importes son cadenas decimales con dos decimales más divisa ISO 4217 (`{"amount": "10.00", "currency": "EUR"}`). Nunca `number`: los flotantes no son exactos con dinero.
- Fechas en ISO 8601 y UTC.

## Operaciones
- Toda colección se pagina con cursor (`cursor`, `limit`, `nextCursor`) y tiene `maxItems` y `limit` máximo declarados. No se pagina por número de página: se desordena si entran datos nuevos.
- Todo `POST` que crea algo o mueve dinero exige cabecera `Idempotency-Key` (UUID). La misma clave con el mismo cuerpo devuelve el mismo resultado; con otro cuerpo, `409`.
- Cada operación tiene `description`, al menos un `tag` y su `security` con los scopes necesarios.

## Errores
- Un único formato para todo el banco: RFC 9457 (`application/problem+json`) con `type`, `title`, `status`, `detail` y un `code` estable propio.
- El `code` es parte del contrato: los clientes programan contra él, no contra el texto.
- `401` sin token válido, `403` con token pero sin permiso, `404` tanto si no existe como si no es tuyo (no se revela qué existe), `422` regla de negocio, `429` con `Retry-After`, `503` con `Retry-After`.

## Seguridad
- OAuth 2.0 / OIDC. Usuarios: código de autorización con PKCE. Servicios: client credentials. Nunca flujo implícito.
- Scopes por recurso y acción: `accounts:read`, `payments:write`. Un scope por intención, no uno por endpoint.
- Autorización a nivel de objeto en cada acceso: comprobar que el recurso es del sujeto del token (prevención de BOLA).
- No se ponen datos personales ni secretos en URL ni en logs.

## Evolución
- Cambios compatibles (añadir campo opcional, añadir operación, añadir valor a un enumerado que los clientes toleran): sin cambio de versión mayor.
- Cambios incompatibles (quitar o renombrar campo, hacer obligatorio uno opcional, estrechar un tipo, cambiar semántica): nueva versión mayor y proceso de deprecación (ver `lifecycle.md`).
- `oasdiff` bloquea en CI cualquier cambio incompatible dentro de una misma versión.

## Eventos (Avro / AsyncAPI)
- Los eventos son hechos en pasado (`PaymentExecuted`), no órdenes (`ExecutePayment`).
- Todo evento lleva `eventId` (clave de idempotencia del consumidor), `occurredAt` y `correlationId`.
- Evolución con compatibilidad BACKWARD: solo se añaden campos con valor por defecto; no se quitan ni se cambian de tipo. El Schema Registry lo impone.
- Un topic por agregado (`bank.payment.events`), con la entidad como clave de partición para conservar el orden por pago.
