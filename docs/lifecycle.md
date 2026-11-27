# Ciclo de vida de una API

```mermaid
stateDiagram-v2
    [*] --> Propuesta
    Propuesta --> Diseño: se acepta la necesidad
    Diseño --> Revisión: contrato OpenAPI/AsyncAPI en un pull request
    Revisión --> Diseño: cambios pedidos
    Revisión --> Publicada: aprobada + CI verde
    Publicada --> Obsoleta: sale una versión nueva (Deprecation + Sunset)
    Obsoleta --> Retirada: llega la fecha de Sunset y el tráfico es cero
    Retirada --> [*]
```

## Cómo se retira una versión o una operación
1. **Anunciar.** Se marca `deprecated: true` y `x-sunset: <fecha>` en el contrato (Spectral exige la fecha). El servicio empieza a responder con las cabeceras `Deprecation: true`, `Sunset: <fecha>` y `Link: <sucesor>; rel="successor-version"`.
2. **Medir.** En Grafana se sigue el tráfico de la operación obsoleta por cliente (`client_id` del token). Cada cliente que sigue llamando recibe aviso directo.
3. **Dar plazo.** Mínimo seis meses entre el anuncio y la retirada para APIs consumidas por otros equipos, salvo acuerdo distinto.
4. **Retirar.** Cuando llega la fecha y el tráfico es cero (o los restantes están avisados y acuerdan), se elimina. Si queda tráfico, se responde `410 Gone` antes de borrar el código.

Ejemplo vivo en este repositorio: `GET /v1/payments/{paymentId}/status` está obsoleta con `x-sunset: 2027-06-30` y el sucesor es `GET /v1/payments/{paymentId}`.

## Cómo evoluciona un evento
- Añadir un campo: con valor por defecto, compatibilidad BACKWARD. El registro lo valida antes de aceptar el esquema.
- Cambio incompatible: nuevo tipo de evento o nuevo topic (`PaymentExecutedV2`), y los productores publican ambos durante la transición.

## Versionado
- `info.version` del contrato sigue SemVer: cambio menor al añadir, mayor solo con incompatibilidad (que además cambia `/v1` por `/v2` en la ruta).
- Los contratos se versionan en Git junto al código. Quien consume la API puede fijar una versión del contrato.
