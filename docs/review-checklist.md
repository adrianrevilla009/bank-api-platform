# Lista de revisión de una API nueva o modificada

Se usa en la revisión de arquitectura. Lo marcado como automático ya lo comprueba el pipeline; el resto lo mira una persona.

## Contrato
- [automático] El contrato pasa Spectral, Redocly y no rompe a oasdiff.
- Los nombres de recursos y campos son los del negocio y los entiende alguien ajeno al equipo.
- Cada código de respuesta de la tabla de errores tiene sentido y está documentado con ejemplo.
- Los ejemplos del contrato son realistas (sirven de prueba y de documentación).

## Seguridad
- Cada operación declara los scopes mínimos.
- Hay comprobación de propiedad del objeto (BOLA) y está probada.
- No se devuelven campos que el cliente no necesita (minimización de datos, RGPD).
- Las operaciones de pago usan el flujo adecuado de autenticación reforzada (SCA) según PSD2.

## Fiabilidad
- Las escrituras son idempotentes.
- Hay plazos (timeouts) en toda llamada saliente y política de reintentos acotada.
- Qué ocurre si la dependencia no responde: está decidido (fallar abierto o cerrado) y escrito.
- No hay transacciones de base de datos abiertas durante llamadas remotas.

## Eventos
- El esquema Avro es compatible hacia atrás y tiene documentación en cada campo.
- Los consumidores son idempotentes y tienen cola de mensajes muertos.
- La publicación usa outbox transaccional (no "guardar y luego publicar").

## Operación
- Métricas, trazas y logs con correlación; hay alertas de SLO y un runbook.
- Existe prueba de contrato con los consumidores conocidos.
- El catálogo (`catalog-info.yaml`) está actualizado con propietario y dependencias.
