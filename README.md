# bank-api-platform

Laboratorio de arquitectura de APIs sobre un sector bancario de ejemplo. Es una plataforma pequeña pero completa: cuentas, pagos, antifraude y notificaciones, conectados por REST, gRPC, Kafka y RabbitMQ, con el gobierno de contratos, la seguridad, la observabilidad y el despliegue que rodean a un servicio real.

No es un banco. Las reglas de negocio son deliberadamente simples; lo que se muestra son las decisiones de arquitectura y el porqué de cada una.

## Cómo leer este README

Si no conoces el proyecto, léelo en este orden:

1. **Qué hace y de qué piezas está hecho**: secciones 1 y 2.
2. **Cómo viaja un pago de principio a fin**: sección 3. Es la mejor forma de entender el conjunto.
3. **Cada tipo de API y cada servicio por dentro**: secciones 4 y 5.
4. **Datos, mensajería, seguridad, resiliencia**: secciones 6 a 9.
5. **Gobierno, pruebas, observabilidad, despliegue**: secciones 10 a 13.
6. **Qué se verificó y qué no, y los fallos conocidos**: sección 15. Léela antes de fiarte de nada.

Índice:

1. [Qué es y qué problema resuelve](#1-qué-es-y-qué-problema-resuelve)
2. [Arquitectura general](#2-arquitectura-general)
3. [Flujo de un pago, paso a paso](#3-flujo-de-un-pago-paso-a-paso)
4. [Los tipos de API y por qué cada uno](#4-los-tipos-de-api-y-por-qué-cada-uno)
5. [Los servicios por dentro](#5-los-servicios-por-dentro)
6. [Datos](#6-datos)
7. [Mensajería: Kafka, RabbitMQ, outbox y Schema Registry](#7-mensajería-kafka-rabbitmq-outbox-y-schema-registry)
8. [Seguridad](#8-seguridad)
9. [Resiliencia](#9-resiliencia)
10. [Contratos y gobierno de APIs](#10-contratos-y-gobierno-de-apis)
11. [Pruebas](#11-pruebas)
12. [Observabilidad](#12-observabilidad)
13. [Plataforma, CI/CD y despliegue](#13-plataforma-cicd-y-despliegue)
14. [Decisiones de arquitectura (ADR)](#14-decisiones-de-arquitectura-adr)
15. [Qué se ha verificado, qué no y fallos conocidos](#15-qué-se-ha-verificado-qué-no-y-fallos-conocidos)
16. [Arrancarlo y probarlo](#16-arrancarlo-y-probarlo)
17. [Mapa del repositorio](#17-mapa-del-repositorio)
18. [Dónde mirar según la pregunta](#18-dónde-mirar-según-la-pregunta)
19. [Glosario](#19-glosario)

---

## 1. Qué es y qué problema resuelve

Un cliente (una app o un tercero) quiere **consultar sus cuentas y hacer pagos**. Para eso el proyecto tiene cinco servicios:

- **api-gateway**: la puerta de entrada. Comprueba quién eres, limita cuántas peticiones haces y protege a los servicios de dentro.
- **accounts-service**: dueño de las cuentas, los saldos, los movimientos y las retenciones de fondos.
- **payments-service**: recibe las órdenes de pago y coordina todo lo necesario para ejecutarlas.
- **fraud-service**: decide si un pago parece fraudulento.
- **notification-service**: avisa al cliente cuando un pago se ejecuta o se rechaza.

Lo interesante no es el negocio sino lo que lo rodea, que es lo que ocupa a la arquitectura de APIs:

- **Contrato primero**: la API se define antes que el código y el código no compila si se aparta del contrato.
- **Gobierno automático**: reglas de estilo, detección de cambios incompatibles y pruebas de contrato en cada cambio.
- **Consistencia sin transacciones distribuidas**: saga con compensación, outbox transaccional, idempotencia.
- **Varios tipos de comunicación**: REST, gRPC, eventos en Kafka y órdenes de trabajo en RabbitMQ, cada uno donde encaja.
- **Seguridad por capas, resiliencia, observabilidad y despliegue** como parte del diseño, no como añadido.

## 2. Arquitectura general

```mermaid
flowchart LR
    Cliente([Cliente / app]) -->|HTTPS + JWT| GW[api-gateway<br/>límite de uso · JWT · circuit breaker]
    GW -->|REST| ACC[accounts-service]
    GW -->|REST| PAY[payments-service]
    PAY -->|gRPC| FRA[fraud-service]
    PAY -->|REST + token de servicio| ACC
    PAY -.->|tabla outbox| PGP[(PostgreSQL payments)]
    PGP -.->|WAL| DBZ[Debezium]
    DBZ -->|Avro| K{{Kafka<br/>bank.payment.events}}
    SR[(Schema Registry)] -.-> K
    K --> ACC
    K --> NOT[notification-service]
    NOT -->|orden de envío| RMQ{{RabbitMQ<br/>cola + DLQ}}
    RMQ --> NOT
    NOT -.->|idempotencia| RED[(Redis)]
    ACC --- PGA[(PostgreSQL accounts)]
    GW -.-> RED
    KC[Keycloak<br/>OIDC] -.->|JWT| GW
```

Cómo leer el diagrama:

- **Línea continua**: una llamada o un mensaje real entre piezas.
- **Línea de puntos**: una dependencia de apoyo (almacén, lectura de log, validación).
- **Dos tramos**: la parte **síncrona** (cliente, gateway, payments, fraud, accounts) ocurre mientras el cliente espera. La parte **asíncrona** (outbox, Debezium, Kafka, consumidores, RabbitMQ) ocurre después de responderle.

### Qué hace cada pieza y por qué está ahí

- **api-gateway** (Spring Cloud Gateway): un único sitio donde validar el token, limitar el uso y cortar con un circuit breaker, en lugar de repetirlo en cada servicio. Los servicios igualmente vuelven a validar (confianza cero).
- **PostgreSQL, uno por servicio** (accounts y payments): cada servicio es dueño de sus datos y nadie más toca sus tablas. Es lo que permite evolucionarlos por separado.
- **Redis**: contadores del límite de uso del gateway (compartidos entre réplicas) y claves de idempotencia del envío de emails.
- **Kafka**: el registro ordenado y releíble de los hechos del negocio (`PaymentExecuted`, `PaymentRejected`). Varios consumidores leen lo mismo sin conocerse.
- **Schema Registry**: guarda los esquemas Avro y rechaza cambios incompatibles antes de que lleguen al topic.
- **Debezium**: lee el log de PostgreSQL y publica en Kafka lo que payments escribió en su tabla `outbox`. Evita publicar directamente desde el servicio.
- **RabbitMQ**: cola de trabajo para enviar notificaciones, con reintentos por mensaje y cola de mensajes fallidos (DLQ).
- **Keycloak**: emite los tokens (OAuth2/OIDC). Es el único que sabe autenticar.

## 3. Flujo de un pago, paso a paso

### Vista de secuencia

```mermaid
sequenceDiagram
    participant C as Cliente
    participant G as api-gateway
    participant P as payments-service
    participant A as accounts-service
    participant F as fraud-service
    participant K as Kafka (vía Debezium)
    participant N as notification-service
    C->>G: POST /v1/payments (JWT, Idempotency-Key)
    G->>P: reenvía
    P->>A: ¿la cuenta es del usuario? (token del usuario)
    P->>F: CheckPayment (gRPC, plazo 500 ms)
    alt antifraude rechaza
        P->>P: guarda pago REJECTED + evento PaymentRejected (misma transacción)
    else aprobado
        P->>A: crea retención (token de servicio, idempotente)
        alt saldo insuficiente
            P->>P: guarda REJECTED + PaymentRejected
        else retención creada
            P->>P: guarda EXECUTED + PaymentExecuted en la outbox (una transacción)
            Note over P,A: si guardar falla, compensa: libera la retención
        end
    end
    P-->>C: 201 con el pago (EXECUTED o REJECTED)
    K-->>A: PaymentExecuted: retención pasa a cargo (inbox idempotente)
    K-->>N: evento -> orden en RabbitMQ -> aviso (idempotente con Redis)
```

### Los pasos, en prosa

**Fase 1. El gateway** (`services/api-gateway`)

1. El cliente envía `POST /v1/payments` con `Authorization: Bearer <token>`, `Idempotency-Key: <UUID>` y un cuerpo con la cuenta de origen, el IBAN del beneficiario, el importe `{amount, currency}` y una referencia.
2. El gateway exige autenticación en `/v1/**`. Valida el JWT (emisor y firma contra Keycloak). Sin token válido: 401.
3. Aplica el límite de uso por sujeto del token (o por IP si no hay token): 20 peticiones por segundo sostenidas y ráfaga de 40, contadores en Redis. Si se supera: 429 con `Retry-After`.
4. Enruta por ruta (`/v1/payments/**` a payments, `/v1/accounts/**` a accounts) con un circuit breaker llamado `backend` y un plazo de 6 s. Si el servicio no responde o el breaker está abierto: 503 con `Retry-After: 5`.

**Fase 2. La saga de payments** (`PaymentService.create`)

5. **Clave de idempotencia.** Calcula un hash SHA-256 del cuerpo (cuenta, IBAN, importe, divisa, referencia) y busca la clave. Si existe y coincide el propietario y el hash, devuelve el pago original sin hacer nada. Si no coincide, lanza un conflicto (409 en el contrato).
6. **Validación local.** Importe mayor que cero, solo EUR, IBAN válido. Si falla, regla de negocio (422) y no se guarda nada.
7. **Identificador determinista.** El id del pago se deriva de la clave (`UUID.nameUUIDFromBytes("payment:" + clave)`). Un reintento recrea el mismo pago y la misma clave de retención.
8. **Titularidad.** Pregunta a accounts, con el token del usuario, si la cuenta de origen es suya. Accounts responde «no existe» tanto si no existe como si es ajena, para no revelar qué ids existen (prevención de BOLA).
9. **Antifraude por gRPC.** Reglas del ejemplo: importe superior a 10.000,00 se rechaza (`AMOUNT_ABOVE_LIMIT`); IBAN de Corea del Norte (KP) o Irán (IR) se rechaza (`BLOCKED_COUNTRY`). Si rechaza, se guarda el pago `REJECTED` con `FRAUD_SUSPECTED`, la clave y el evento `PaymentRejected` en una transacción, y se devuelve ese resultado.
10. **Retención de fondos.** Llama a accounts con un token de servicio (client credentials) para crear un *hold*. La clave de idempotencia del hold es el id del pago, así que repetir la llamada no bloquea dos veces. Si no hay saldo (o la cuenta no está activa): `REJECTED` con `INSUFFICIENT_FUNDS`, clave y evento `PaymentRejected`.
11. **Cierre.** En **una única transacción corta** (`PaymentRecorder.recordExecuted`): pago a `EXECUTED` con el id del hold, fila de idempotencia y evento `PaymentExecuted` en la tabla outbox.
12. **Carrera.** Si dos peticiones con la misma clave llegan a la vez, la restricción de unicidad de la base de datos hace fallar a la segunda, y el código devuelve el resultado de la primera.
13. **Compensación.** Si el cierre falla por otro motivo después de retener, se llama a `releaseHold` (el hold pasa a `RELEASED`) y se relanza el error. Si ni eso se puede, queda un error en el log para conciliación.

La saga **no es transaccional a propósito**: nunca hay una transacción de base de datos abierta mientras se espera a otro servicio. Solo `PaymentRecorder` escribe en base de datos. Hay una prueba de arquitectura (ArchUnit) que lo impone.

**Fase 3. Respuesta**

14. El controlador responde **201 Created** con `Location: /v1/payments/{id}` y el pago en el cuerpo. Un pago rechazado también es 201, con estado `REJECTED`: el recurso se ha creado. El cliente no espera a nada de lo que sigue.

**Fase 4. Del outbox a Kafka** (asíncrono)

15. `OutboxPublisher` serializa el evento en Avro con formato Confluent (byte mágico, id de esquema, datos) y hace `INSERT` y `DELETE` de la fila en la misma transacción. La tabla no crece y el evento queda en el log de transacciones (WAL).
16. **Debezium** lee el WAL de PostgreSQL y, con su transformación `EventRouter`, publica en el topic `bank.payment.events`. La clave del mensaje es el id del pago, así que todos los eventos de un pago caen en la misma partición y mantienen el orden.

**Fase 5. Consumidores**

17. **accounts-service** (grupo `accounts-service`): con `PaymentExecuted` convierte la retención en cargo: comprueba su tabla `inbox` (si ya vio ese `eventId`, termina), la anota, y si el hold está `ACTIVE` devuelve el importe retenido, lo carga como débito, pasa el hold a `CAPTURED` y registra un movimiento. Con `PaymentRejected` no hace nada.
18. **notification-service** (grupo `notification-service`): su listener de Kafka no envía nada; convierte el evento en una orden de notificación y la deja en RabbitMQ.
19. El **worker de email** recibe la orden. Comprueba en Redis (`SET NX`, 24 h) si ya la procesó. Si no, «envía» (en este proyecto el envío solo escribe en el log). Si falla, borra la clave y relanza; tras 4 intentos con espera creciente el mensaje va a la DLQ.

### Estados que se mueven en el flujo

```mermaid
stateDiagram-v2
    direction LR
    state "Pago" as P {
        [*] --> EXECUTED: retención creada y cierre correcto
        [*] --> REJECTED: antifraude o saldo
    }
    state "Retención (hold)" as H {
        [*] --> ACTIVE: createHold
        ACTIVE --> CAPTURED: evento PaymentExecuted
        ACTIVE --> RELEASED: compensación o liberación
    }
```

El saldo no se cobra al crear el pago, sino al consumir `PaymentExecuted`. Entre medias, el dinero está **retenido**: sale del disponible pero no del saldo.

## 4. Los tipos de API y por qué cada uno

En el proyecto conviven cuatro estilos de comunicación. No es capricho: cada uno resuelve una necesidad distinta.

### 4.1 REST con OpenAPI (síncrono, hacia fuera)

- **Dónde**: `contracts/openapi/accounts-api.v1.yaml` (versión 1.2.0) y `contracts/openapi/payments-api.v1.yaml` (versión 1.4.0).
- **Para qué**: la API que ven clientes y terceros. Petición y respuesta, formato JSON.
- **Por qué REST aquí**: es lo que esperan las apps y los terceros, es fácil de documentar y probar, y encaja con HTTP (cacheo, códigos, cabeceras).

Operaciones de la API de cuentas:

- `GET /v1/accounts/{accountId}`: consulta una cuenta. Respuestas 200, 401, 404, 429.
- `GET /v1/accounts/{accountId}/movements`: movimientos paginados por cursor. Respuestas 200, 400, 401, 404, 429.
- `POST /v1/accounts/{accountId}/holds`: crear retención de fondos (uso interno, token de servicio). Respuestas 201, 400, 401, 403, 404, 422, 429.
- `DELETE /v1/accounts/{accountId}/holds/{holdId}`: liberar retención (uso interno). Respuestas 204, 401, 403, 404, 429.

Operaciones de la API de pagos:

- `POST /v1/payments`: crear un pago. Exige `Idempotency-Key`. Respuestas 201, 400, 401, 403, 409 (misma clave con otro cuerpo), 422 (regla de negocio), 429, 503.
- `GET /v1/payments`: lista paginada por cursor, con filtro por estado. Respuestas 200, 400, 401, 429.
- `GET /v1/payments/{paymentId}`: un pago. Respuestas 200, 401, 404, 429.
- `GET /v1/payments/{paymentId}/status`: **obsoleta** (`deprecated: true`, `x-sunset: 2027-06-30`). Sigue funcionando y añade cabeceras `Deprecation`, `Sunset` y `Link` al sucesor. Existe para mostrar cómo se retira una operación.

Convenciones que cumplen todas (están en `docs/style-guide.md` y las comprueba Spectral): rutas en plural y con versión, importes como cadena decimal con divisa, fechas ISO en UTC, errores en formato RFC 9457 (`application/problem+json`) con un `code` estable, paginación por cursor, `Idempotency-Key` en los `POST`, scopes declarados en cada operación.

### 4.2 gRPC con protobuf (síncrono, interno)

- **Dónde**: `contracts/proto/fraud.proto`. Servidor en `fraud-service` (puerto 9090), cliente con plazo en `payments-service`.
- **Operación**: `CheckPayment(CheckPaymentRequest) -> CheckPaymentResponse`, con decisión `APPROVE` o `REJECT` y un motivo.
- **Por qué gRPC aquí**: es una llamada interna, frecuente y sensible a latencia entre dos servicios del mismo equipo de plataforma. Binario, tipado y más rápido que JSON. No se expone al exterior.
- **Regla de evolución**: solo se añaden campos con número nuevo; nunca se reutilizan ni cambian de tipo.
- **Seguridad**: va sin cifrar en la aplicación (`negotiation-type: plaintext`) porque el cifrado lo aporta la malla (mTLS con Istio).

### 4.3 Eventos con Kafka y Avro (asíncrono, hechos)

- **Dónde**: `contracts/avro/PaymentExecuted.avsc` y `PaymentRejected.avsc`, documentados en `contracts/asyncapi/payments-events.asyncapi.yaml`. Topic `bank.payment.events`.
- **Para qué**: difundir **hechos que ya ocurrieron** (un pago se ejecutó) a quien le interese, sin que el productor sepa quién lee.
- **Por qué Kafka**: registro ordenado por clave, retención, varios grupos de consumidores y posibilidad de releer.
- **Por qué Avro con Schema Registry**: formato compacto con esquema explícito y comprobación de compatibilidad antes de publicar.

### 4.4 Órdenes de trabajo con RabbitMQ (asíncrono, tareas)

- **Dónde**: topología declarada en `notification-service/.../config/RabbitConfig.java`.
- **Para qué**: repartir una tarea a un trabajador (enviar un email), con reintentos por mensaje y una cola de mensajes fallidos que alguien puede revisar.
- **Por qué RabbitMQ y no solo Kafka**: aquí no se quiere releer la historia, se quiere «hacer esto una vez y, si falla, reintentar y al final apartarlo». Es lo que la cola con DLQ hace mejor.

### 4.5 Cómo elegir entre los cuatro (regla del proyecto)

- ¿Un cliente externo y quiere respuesta ya? **REST**.
- ¿Una llamada interna, frecuente, entre servicios propios? **gRPC**.
- ¿Algo que ocurrió y a varios les puede interesar? **Evento en Kafka**.
- ¿Una tarea concreta que alguien debe hacer una vez? **Cola en RabbitMQ**.

## 5. Los servicios por dentro

Todos son Spring Boot 3 sobre Java 21, comparten el `pom.xml` raíz y siguen la misma estructura de paquetes (`web`, `service`, `persistence`, `config`, `messaging`, `client`).

### 5.1 api-gateway (puerto 8080)

- **Responsabilidad**: autenticar, limitar, enrutar y proteger. No contiene lógica de negocio.
- **Clases**: `SecurityConfig` (reglas de acceso y validación JWT), `RateLimitConfig` (clave por sujeto del token y límites), `GatewayResilienceConfig` (plazo de 6 s y umbral del circuit breaker), `FallbackController` (el 503 con `Retry-After: 5`), `SecurityHeadersFilter` (añade `Retry-After` al 429 porque el contrato lo exige).
- **Configuración**: `application.yml` define las rutas, el límite (20/s y ráfaga 40) y el circuit breaker.
- **Prueba**: `GatewaySecurityTest` (sin token se rechaza en el borde y las rutas desconocidas se deniegan).
- **Dependencias**: Keycloak (claves públicas), Redis (contadores).

### 5.2 accounts-service (puerto 8081)

- **Responsabilidad**: dueño del dato de las cuentas, los saldos, los movimientos y las retenciones.
- **Entrada**: `AccountsController` implementa la interfaz generada desde el contrato.
- **Lógica** (`AccountService`):
  - `getOwned` comprueba que la cuenta es del usuario; si no, responde como si no existiera (BOLA).
  - `listMovements` pagina por cursor.
  - `createHold` es idempotente por clave: si ya existe el hold con esa clave lo devuelve; si no, comprueba cuenta activa y disponible suficiente y retiene.
  - `releaseHold` libera y es inocuo repetirlo.
  - `captureHold` convierte la retención en cargo, protegido por la tabla `inbox`.
- **Eventos**: `PaymentEventsListener` consume `bank.payment.events`. `KafkaConfig` configura reintentos con espera creciente y un topic de mensajes muertos (`bank.payment.events.accounts.DLT`).
- **Datos**: tablas `account`, `hold`, `movement` e `inbox` (ver sección 6). `V2__demo_data.sql` carga dos cuentas de ejemplo.
- **Pruebas**: `AccountServiceTest` (unitarias), `AccountsApiIntegrationTest` (con PostgreSQL real), `AccountsPactProviderTest` (verifica el pacto de payments), `ArchitectureTest`.

### 5.3 payments-service (puerto 8082)

- **Responsabilidad**: recibir el pago y orquestar la saga.
- **Entrada**: `PaymentsController` (interfaz generada). Incluye la operación obsoleta con sus cabeceras.
- **Lógica**:
  - `PaymentService`: la saga (sección 3). No es transaccional.
  - `PaymentRecorder`: **único** punto que escribe en base de datos; cada método es una transacción corta que guarda pago, clave y evento juntos.
  - `IbanValidator`: valida el IBAN (formato y dígitos de control).
- **Salida hacia otros servicios** (`client/`):
  - `AccountsClient`: REST a accounts (con token del usuario para titularidad; con token de servicio para crear y liberar retenciones).
  - `FraudClient`: gRPC a fraud-service, con plazo de 500 ms. Si no responde, **falla cerrado**: 503 con `Retry-After` y el pago no se ejecuta (ADR 0003).
  - `ServiceTokenInterceptor` y `OAuth2ClientConfig`: obtienen y adjuntan el token de servicio (client credentials, scope `accounts:holds`).
- **Eventos**: `OutboxPublisher` (obliga a estar dentro de una transacción) escribe en la tabla `outbox`.
- **Datos**: tablas `payment`, `idempotency_key` y `outbox`.
- **Resiliencia**: Resilience4j en `application.yml` (circuit breaker, reintentos, bulkhead).
- **Pruebas**: `PaymentServiceTest`, `IbanValidatorTest`, `OutboxPublisherTest`, `AccountsClientPactTest` (consumidor), `ArchitectureTest`.

### 5.4 fraud-service (HTTP 8084, gRPC 9090)

- **Responsabilidad**: decidir aprobar o rechazar.
- **Clases**: `FraudGrpcService` (servidor gRPC) y `FraudRules` (las reglas, deliberadamente simples: límite de 10.000,00 y países bloqueados).
- **Prueba**: `FraudRulesTest`.
- **Por qué existe como servicio aparte**: para tener una llamada gRPC real entre servicios con un propietario distinto (equipo de riesgo en el catálogo).

### 5.5 notification-service (puerto 8083)

- **Responsabilidad**: convertir eventos de pago en avisos al cliente.
- **Clases**:
  - `PaymentEventsListener` (Kafka): llama a `NotificationFactory` y encola la orden en RabbitMQ.
  - `NotificationFactory`: traduce `PaymentExecuted` y `PaymentRejected` a un texto; ignora los eventos desconocidos.
  - `RabbitConfig`: exchange, cola durable con dead letter exchange y cola de mensajes muertos.
  - `EmailWorker`: consume la cola, evita duplicados con Redis y envía.
  - `EmailSender` / `LoggingEmailSender`: el envío real está **simulado** (escribe en el log).
  - `KafkaConfig`: reintentos y topic de mensajes muertos del listener (`...notification.DLT`).
- **Pruebas**: `EmailWorkerTest` (primer envío, duplicado ignorado, fallo libera la clave) y `NotificationFactoryTest`.

### 5.6 Librerías compartidas (`libs/`)

- **bank-contracts**: genera las clases Java a partir de los esquemas Avro y del `.proto`. Así productores y consumidores comparten tipos sin copiar código a mano.
- **bank-web-common**: autoconfiguración común a los servicios:
  - `Problems` y `ProblemSecurityHandlers`: errores en formato RFC 9457, incluidos 401 y 403.
  - `CorrelationIdFilter`: genera o propaga el identificador de correlación para trazar una operación entre servicios.
  - `CurrentUser`: acceso al sujeto y al token de la petición.

## 6. Datos

Cada servicio tiene su propia base de datos PostgreSQL y sus migraciones Flyway (`src/main/resources/db/migration`). **Nadie lee las tablas de otro servicio**: se habla por API o por eventos.

```mermaid
erDiagram
    ACCOUNT ||--o{ HOLD : tiene
    ACCOUNT ||--o{ MOVEMENT : registra
    PAYMENT ||--|| IDEMPOTENCY_KEY : "protegido por"
    ACCOUNT {
        uuid id PK
        uuid owner_id
        string iban
        string status
        decimal balance
        decimal held
        long version
    }
    HOLD {
        uuid id PK
        uuid account_id FK
        decimal amount
        string status
        uuid idempotency_key
    }
    MOVEMENT {
        uuid id PK
        uuid account_id FK
        timestamp booked_at
        decimal amount
        string direction
    }
    PAYMENT {
        uuid id PK
        uuid owner_id
        uuid debtor_account_id
        string creditor_iban
        decimal amount
        string status
        string rejection_code
        uuid hold_id
    }
    IDEMPOTENCY_KEY {
        uuid key PK
        uuid owner_id
        string request_hash
        uuid payment_id FK
    }
```

Base de accounts: `account`, `hold`, `movement` e `inbox` (la bandeja de eventos ya aplicados, clave `event_id`). Base de payments: `payment`, `idempotency_key` y `outbox`. `payment.debtor_account_id` y `payment.hold_id` apuntan a datos de accounts **sin clave foránea**, porque son bases distintas: es una referencia lógica, no física.

Decisiones que se ven en las tablas:

- **Importes** `NUMERIC(18,2)`, nunca coma flotante.
- **Concurrencia en cuentas**: columna `version` (bloqueo optimista de JPA) para que dos operaciones simultáneas no pisen el saldo.
- **Saldo disponible** = `balance - held`. La retención no mueve el saldo, solo el campo `held`.
- **Índices de paginación**: `(owner_id, created_at DESC, id DESC)` en pagos y `(account_id, booked_at DESC, id DESC)` en movimientos, que sirven al cursor (paginación keyset).
- **Outbox**: se inserta y se borra la fila en la misma transacción. La tabla queda vacía y el evento vive en el WAL.
- **Cursor**: texto en Base64URL con `fecha|id` de la última fila. Es opaco para el cliente.

## 7. Mensajería: Kafka, RabbitMQ, outbox y Schema Registry

### 7.1 Por qué hay dos brokers

Kafka lleva **hechos** que varios leen y se pueden releer. RabbitMQ lleva **trabajo** que alguien hace una vez. `notification-service` hace de puente entre ambos. Decisión en `docs/adr/0005-brokers-kafka-rabbit.md`.

### 7.2 Topología

```mermaid
flowchart LR
    subgraph Kafka
      T[[bank.payment.events<br/>clave = id del pago]]
      D1[[...accounts.DLT]]
      D2[[...notification.DLT]]
    end
    subgraph RabbitMQ
      EX{{exchange<br/>notificaciones}}
      Q[[cola notifications.email]]
      DLX{{dead letter exchange}}
      DLQ[[notifications.email.dlq]]
    end
    T -->|grupo accounts-service| ACC[accounts-service]
    T -->|grupo notification-service| NOT[notification-service]
    ACC -.->|agotados los reintentos| D1
    NOT -.->|agotados los reintentos| D2
    NOT -->|orden| EX --> Q --> W[EmailWorker]
    Q -.->|rechazado tras 4 intentos| DLX --> DLQ
```

- **Kafka**: un topic de eventos, con dos grupos de consumidores independientes. Cada grupo lleva su propia posición. Los fallos van a un topic de mensajes muertos propio de cada consumidor, tras reintentos con espera creciente (500 ms, multiplicador 2, hasta 10 s en total). Un mensaje venenoso no bloquea la partición.
- **RabbitMQ**: exchange, cola durable `notifications.email` con dead letter exchange configurado y cola `notifications.email.dlq`. Reintentos de Spring AMQP: 4 intentos, 500 ms, multiplicador 2. `default-requeue-rejected: false`: un fallo definitivo va a la DLQ y no vuelve a la cola. La topología la declara `notification-service` al arrancar.

### 7.3 Outbox transaccional con Debezium

El problema: guardar el pago y publicar el evento son dos operaciones en dos sistemas. Si falla entre las dos, hay pago sin evento (nadie cobra) o evento sin pago.

La solución, en tres movimientos:

1. `payments-service` escribe el evento en la tabla `outbox` **en la misma transacción** que el pago. O pasan las dos cosas o ninguna.
2. Debezium lee el log de PostgreSQL (plugin `pgoutput`, slot `payments_outbox`, tabla `public.outbox`) y lo publica en Kafka.
3. Su transformación `EventRouter` enruta por `aggregatetype` al topic `bank.payment.events`, usa `aggregateid` como clave (orden por pago), mueve el tipo a una cabecera y deja el payload tal cual en bytes.

La configuración está en `platform/debezium/outbox-connector.json`. Alternativas descartadas en el ADR 0002: transacción distribuida (2PC), publicar tras el commit sin más, y sondear la tabla con un proceso propio.

### 7.4 Schema Registry y Avro: dónde está la comprobación

```mermaid
sequenceDiagram
    participant P as Productor (OutboxPublisher)
    participant R as Schema Registry
    participant B as Broker Kafka
    participant C as Consumidor
    P->>R: registra el esquema Avro
    R-->>P: id del esquema (o 409 si no es compatible)
    P->>B: [0][id][datos Avro binarios]
    Note over B: solo guarda bytes, no los abre
    B->>C: entrega el mensaje
    C->>R: pide el esquema por id (y lo cachea)
    R-->>C: esquema
    Note over C: decodifica con Avro
```

- La validación **no la hace el broker**. La hacen el productor (el dato debe encajar con el esquema), el registro (compatibilidad **BACKWARD** al registrar una versión nueva) y el consumidor (resuelve el esquema por id).
- **Estrategia de nombre**: `RecordNameStrategy`. El esquema se registra por nombre de registro (`PaymentExecuted`, `PaymentRejected`), no por topic, para que dos tipos de evento convivan en el mismo topic.
- **Ejemplo**: añadir un campo opcional con valor por defecto es compatible; quitar un campo obligatorio, no, y el registro lo rechaza.

### 7.5 Consumidores idempotentes

Los dos brokers pueden entregar un mensaje más de una vez. Por eso cada consumidor lo tolera:

- **accounts**: tabla `inbox` con el `eventId`. Si ya está, no se vuelve a aplicar.
- **notification**: Redis `SET NX` con caducidad de 24 h sobre `notification:<eventId>`. Si el envío falla, se borra la clave para poder reintentar.

## 8. Seguridad

Seguridad por capas, sin confiar en que «el de delante ya lo hizo» (ADR 0004).

```mermaid
flowchart TB
    A[Keycloak: identidad y tokens] --> B[Gateway: valida JWT y limita uso]
    B --> C[Servicio: vuelve a validar JWT y scopes + comprueba el objeto BOLA]
    C --> D[Malla Istio: mTLS obligatorio + AuthorizationPolicy por identidad]
    D --> E[Cilium: red hasta capa 7]
    E --> F[Kyverno: solo imágenes firmadas, sin root]
```

- **Identidad (Keycloak)**: realm `bank` (`platform/keycloak/bank-realm.json`). Cliente `web-app` (público, PKCE con S256) para usuarios; cliente `payments-service` (credenciales de cliente) para llamar a accounts. Usuarios de prueba `alice` y `bob`. Scopes: `accounts:read`, `accounts:holds`, `payments:read`, `payments:write`.
- **Scopes**: un scope por intención. `web-app` recibe lectura de cuentas y lectura y escritura de pagos; `payments-service` solo `accounts:holds`.
- **Dos tipos de token**: el del usuario (para titularidad y consultas) y el de servicio (para crear o liberar retenciones, algo que un usuario no puede hacer directamente).
- **BOLA**: cada acceso a un objeto comprueba que es del sujeto del token; si no, 404 (no 403) para no revelar qué existe.
- **Gateway**: rechaza lo no autenticado en el borde, pero cada servicio **vuelve a validar** el JWT y sus scopes.
- **Istio** (`platform/k8s/istio`): `PeerAuthentication` en modo `STRICT` (mTLS obligatorio); una política de denegar todo y políticas que solo permiten: fraude desde payments, accounts desde gateway y payments, payments desde gateway, gateway desde el ingress.
- **Cilium** (`platform/k8s/cilium`): denegación por defecto de entrada y reglas de capa 7 (payments solo puede hacer `GET /v1/accounts/*`, `POST .../holds` y `DELETE .../holds/*`).
- **Kyverno** (`platform/k8s/kyverno`): rechaza imágenes sin firma cosign, contenedores con root o sin límite de memoria y la etiqueta `latest`.
- **Cadena de suministro**: Trivy (dependencias e infraestructura), SBOM CycloneDX, imágenes firmadas con cosign en el CI.
- **Dockerfile**: multietapa, usuario sin root, sin Maven ni código fuente en la imagen final.

## 9. Resiliencia

Qué pasa cuando algo falla y quién lo para (ADR 0003).

- **Plazos en toda llamada saliente**: gRPC a fraude 500 ms, REST a accounts 2 s, gateway 6 s en total.
- **Reintentos acotados** (Resilience4j): máximo 3, espera exponencial (200 ms, multiplicador 2), solo en operaciones idempotentes. Los errores de negocio (sin saldo, cuenta ajena) no cuentan como fallo ni se reintentan.
- **Circuit breaker** por dependencia (accounts y fraude): ventana de 20 llamadas, abre al 50 % de fallos, espera 10 s. Más otro breaker de borde en el gateway.
- **Bulkhead**: como máximo 25 llamadas simultáneas a accounts, para que un accounts lento no agote los hilos de payments.
- **Fallar cerrado en antifraude**: si no se puede consultar, el pago no se ejecuta (503 con `Retry-After`). Es mejor rechazar y reintentar que ejecutar sin control.
- **Idempotencia en todo lo que se reintenta**: `Idempotency-Key` en el pago, clave de hold derivada, inbox en accounts y Redis en notificaciones.
- **Istio**: detección de anómalos (expulsa instancias tras 5 errores 5xx seguidos), plazo de 3 s y 2 reintentos solo ante fallos de conexión o 503 hacia accounts, y reparto estable/canary.
- **Apagado ordenado** (`shutdown: graceful`) en los servicios.

## 10. Contratos y gobierno de APIs

La idea: el contrato es lo que se revisa, y las máquinas hacen cumplir las reglas para que las personas revisen solo lo que importa.

### 10.1 Contract-first

El contrato vive en `contracts/` y se revisa en un pull request. Los servicios implementan la **interfaz generada** desde él (`openapi-generator` en modo `interfaceOnly`, configurado en cada `pom.xml`). Si el código se aparta del contrato, no compila. Para eventos y gRPC, `libs/bank-contracts` genera las clases desde Avro y protobuf. Decisión en `docs/adr/0001-contract-first.md`.

### 10.2 Qué comprueba cada herramienta

- **Spectral** (`governance/spectral/ruleset.yaml`): reglas propias del banco. Entre otras: ruta con prefijo de versión, rutas en kebab-case y sin verbos, descripción en cada operación y propiedad, errores en `problem+json`, seguridad global y scopes por operación, listas paginadas y con `maxItems`, `Idempotency-Key` en los `POST`, toda operación obsoleta con fecha de retirada (`x-sunset`), versión semántica y contacto en `info`.
- **Redocly** (`governance/redocly.yaml`): validez del contrato y generación de la documentación HTML.
- **oasdiff** (`governance/oasdiff/check-breaking.sh`): compara cada contrato con la versión de la rama principal y falla si hay un cambio incompatible (quitar un campo, volver obligatorio uno opcional...).
- **AsyncAPI CLI**: valida el catálogo de eventos.
- **Avro** (`governance/avro/validate_avro.py`): valida los esquemas.
- **Pact** (`contracts/pacts`): contratos de consumidor. Payments (consumidor) declara qué espera de accounts; accounts (proveedor) lo verifica en su build. `can-i-deploy` en el CI decide si una versión puede desplegarse sin romper a nadie.

### 10.3 Guías para las personas

- `docs/style-guide.md`: la versión legible de las reglas, más el criterio de revisión humana.
- `docs/review-checklist.md`: lista de revisión (contrato, seguridad, fiabilidad, eventos, operación), marcando qué ya es automático.
- `docs/lifecycle.md`: ciclo de vida y retirada de una API.

```mermaid
stateDiagram-v2
    [*] --> Propuesta
    Propuesta --> Diseño: se acepta la necesidad
    Diseño --> Revisión: contrato en un pull request
    Revisión --> Diseño: cambios pedidos
    Revisión --> Publicada: aprobada + CI verde
    Publicada --> Obsoleta: sale una versión nueva (Deprecation + Sunset)
    Obsoleta --> Retirada: llega el Sunset y el tráfico es cero
    Retirada --> [*]
```

Ejemplo vivo: `GET /v1/payments/{id}/status` está obsoleta, con retirada el 30/06/2027 y sucesor `GET /v1/payments/{id}`. Los eventos evolucionan añadiendo campos con valor por defecto (compatibilidad BACKWARD); un cambio incompatible sería un tipo de evento nuevo publicado en paralelo durante la transición.

### 10.4 Catálogo

`catalog-info.yaml` describe para Backstage el sistema, cada componente con su equipo propietario, las APIs que ofrece y consume y sus dependencias. Es lo que permite responder «¿quién es el dueño de esto y quién lo usa?».

## 11. Pruebas

Qué demuestra cada tipo de prueba y dónde está.

- **Unitarias** (JUnit y Mockito): lógica de negocio sin infraestructura.
  - `PaymentServiceTest`: camino feliz (retiene y registra), fraude rechaza sin tocar fondos, saldo insuficiente, fallo tras retener libera la retención, cuenta de otro usuario, entrada inválida rechazada antes de llamar a nadie.
  - `AccountServiceTest`: cuenta ajena parece inexistente, la retención reduce el disponible, retención superior al disponible se rechaza, misma clave devuelve la misma retención, evento duplicado se aplica una sola vez.
  - `FraudRulesTest`, `IbanValidatorTest`, `NotificationFactoryTest`, `EmailWorkerTest`.
- **Arquitectura** (ArchUnit, `ArchitectureTest` en accounts y payments): los controladores no usan repositorios, no hay inyección por campo, los clientes remotos no dependen de persistencia y `PaymentService` no es transaccional. Convierte las decisiones de diseño en pruebas que fallan.
- **Integración con infraestructura real** (Testcontainers): `AccountsApiIntegrationTest` levanta PostgreSQL y comprueba lectura propia, 404 en cuenta ajena, 403 sin scope, retención idempotente y 422 por saldo.
- **Contrato** (Pact):
  - `AccountsClientPactTest` (consumidor, en payments): declara qué espera de accounts (retención creada, saldo insuficiente, cuenta propia, cuenta ajena).
  - `AccountsPactProviderTest` (proveedor, en accounts): verifica ese pacto contra el servicio real.
- **Seguridad en el borde**: `GatewaySecurityTest`.
- **Outbox**: `OutboxPublisherTest` comprueba el formato Confluent y que la fila se borra en la misma transacción.
- **Carga** (k6, `platform/k6/payments-load.js`): rampa hasta 50 usuarios virtuales. Umbrales: menos del 1 % de errores, p95 bajo 800 ms, p99 bajo 1500 ms y que los reintentos devuelvan siempre el mismo pago.
- **Caos** (Chaos Mesh, `platform/chaos/payments-latency.yaml`; Toxiproxy en local): añadir 2 s de latencia a accounts. Hipótesis: el breaker se abre, payments responde 503 en menos de 3 s y no se pierde ni duplica ningún pago o retención. También matar un pod de antifraude.
- **Pruebas de las reglas de gobierno**: se verificó que Spectral realmente se dispara con contratos mal formados (pruebas negativas), no solo que pasa con los buenos.

## 12. Observabilidad

Las tres señales, enlazadas por el identificador de traza.

- **Métricas**: Micrometer expone `/actuator/prometheus`; Prometheus las recoge (`platform/observability/prometheus.yml`).
- **Trazas**: OpenTelemetry envía a un colector (`otel-collector.yaml`) y de ahí a Tempo (`tempo.yaml`). El gateway muestrea el 100 %.
- **Logs**: JSON con `traceId`; Promtail los recoge (`promtail.yaml`) y Loki los guarda.
- **Paneles**: Grafana (puerto 3000) con orígenes de datos provisionados y un panel RED (peticiones, errores, duración) en `grafana/dashboards/red.json`. Desde un log se salta a su traza.
- **Alertas** (`alerts.yml`): tasa alta de errores de pagos, p99 de pagos superior a 1,5 s, circuit breaker abierto y retraso alto del consumidor de Kafka (más de 1000 mensajes).
- **Correlación**: `CorrelationIdFilter` y el campo `correlationId` de los eventos permiten seguir una operación a través de servicios, Kafka y RabbitMQ.

## 13. Plataforma, CI/CD y despliegue

### 13.1 Entorno local (`platform/docker-compose.yml`)

Levanta con un solo comando: dos PostgreSQL (payments con replicación lógica para Debezium), Redis, Kafka en modo KRaft (sin ZooKeeper), Schema Registry, Kafka Connect con Debezium y un job que registra el conector, RabbitMQ con consola, Keycloak, los cinco servicios y la pila de observabilidad (colector, Tempo, Loki, Promtail, Prometheus y Grafana).

### 13.2 CI (`.github/workflows/ci.yml`)

```mermaid
flowchart LR
    A[contracts<br/>Spectral · Redocly · AsyncAPI · Avro · oasdiff] --> B[build<br/>Pact · tests · ArchUnit · integración · SBOM]
    A --> C[security<br/>Sonar · Trivy dependencias · Trivy IaC]
    B --> D[images<br/>construir · firmar cosign · can-i-deploy]
    C --> D
    D -.->|solo si se lanza a mano| E[load<br/>k6 contra staging]
```

Cada etapa bloquea la siguiente (la prueba de carga solo corre al lanzar el flujo manualmente). Los contratos se comprueban primero porque son lo más barato de fallar y lo más caro de corregir tarde.

### 13.3 Despliegue

- **Imagen** (`Dockerfile`): una sola para los cinco servicios (`--build-arg SERVICE=...`), multietapa y sin root.
- **Helm** (`platform/k8s/helm/bank-service`): un chart genérico con un `values-<servicio>.yaml` por servicio.
- **Argo CD** (`platform/k8s/argocd/applicationset.yaml`): GitOps. Un `ApplicationSet` genera una aplicación por servicio; con sincronización automática, poda y autocorrección: si alguien cambia algo a mano, Argo lo revierte. Un cambio en Git es el despliegue.
- **KEDA** (`platform/k8s/keda`): escala por eventos, no por CPU. Accounts según el retraso del consumidor de Kafka (umbral 100, máximo 12 réplicas, no más que particiones) y notificaciones según la longitud de la cola de RabbitMQ.
- **Istio**: entrada con TLS, mTLS entre servicios, autorización por identidad, reparto estable/canary (`traffic.yaml`).
- **Terraform** (`platform/terraform`): infraestructura en AWS: RDS PostgreSQL con replicación lógica, ElastiCache Redis, MSK (Kafka), Amazon MQ (RabbitMQ), y SNS/SQS con DLQ para notificaciones.

## 14. Decisiones de arquitectura (ADR)

En `docs/adr/`. Cada una dice contexto, decisión, alternativas descartadas y consecuencias.

- **0001. Contract-first**: el contrato se escribe y revisa primero; el código implementa la interfaz generada. Coste: mantener la generación y escribir el contrato antes de programar.
- **0002. Outbox con Debezium**: evita el pago sin evento y el evento sin pago sin recurrir a transacciones distribuidas.
- **0003. Resiliencia y fallar cerrado**: plazos, reintentos acotados, breaker y bulkhead; sin antifraude, el pago no se ejecuta. Disponibilidad acotada por la del antifraude, y se acepta.
- **0004. Seguridad por capas**: ninguna capa es el único control; el gateway valida pero los servicios revalidan.
- **0005. Kafka para hechos, RabbitMQ para trabajo**: dos brokers que operar, pero cada uno para lo que hace mejor.

## 15. Qué se ha verificado, qué no y fallos conocidos

### Verificado con herramientas reales

- Contratos OpenAPI con Spectral (también con pruebas negativas que confirman que las reglas se disparan), Redocly y oasdiff; AsyncAPI; esquemas Avro; el `.proto` compila.
- Todos los YAML y JSON se parsean; los `pom.xml` son XML válido; Docker Compose valida (`docker compose config`); Terraform se parsea como HCL.
- Todo el Java se analiza sintácticamente con `javac` sin errores de sintaxis.

### No verificado: hay que hacerlo en el primer arranque

- **El Java no se ha compilado ni se han ejecutado las pruebas**: el entorno donde se escribió no podía descargar dependencias de Maven. Pueden aparecer errores de compilación o de versión de dependencias (sobre todo Pact, el starter de gRPC y la generación con openapi-generator) al primer `mvn verify`.
- El realm de Keycloak, el conector Debezium, Helm, Istio, Cilium, Kyverno, KEDA, Argo CD y Terraform **no se han aplicado** contra un sistema real.
- `contracts/pacts/payments-service-accounts-service.json` está escrito a mano para poder verificar al proveedor sin broker; `AccountsClientPactTest` lo regenera.
- Las pruebas de carga y de caos no se han ejecutado.
- Las versiones de librerías e imágenes no se han contrastado una a una con sus repositorios.

### Fallos y límites conocidos del diseño

- **Reintento tras una compensación (fallo real, sin corregir).** Si el cierre de la transacción falla y se compensa, el hold queda `RELEASED`. Si el cliente reintenta con la misma `Idempotency-Key`, el id del pago y la clave del hold son los mismos y `createHold` devuelve el hold existente **sin comprobar su estado**. El pago se ejecutaría con una retención ya liberada y, al llegar `PaymentExecuted`, accounts vería que no está `ACTIVE` y no cargaría nada. Corrección propuesta: reutilizar el hold solo si está `ACTIVE` y, si está liberado, volver a retener.
- **Retenciones huérfanas.** Entre retener y cerrar la transacción se espera a otros servicios sin transacción. Si payments cae justo ahí, puede quedar una retención sin pago asociado. En producción haría falta un proceso que libere retenciones antiguas sin pago (conciliación). El código solo deja un error en el log cuando no consigue compensar.
- **Envío de email simulado**: `LoggingEmailSender` solo escribe en el log.
- **Antifraude de juguete**: dos reglas fijas. Lo que importa es el contrato gRPC.
- **Credenciales de ejemplo**: contraseñas y secretos en los ficheros de configuración y flujo de contraseña de Keycloak habilitado, solo para uso local. En un entorno real irían en un gestor de secretos.
- **Alcance**: no hay BFF, GraphQL, portal de desarrolladores real, secretos con Vault ni mTLS hacia terceros con certificados eIDAS (PSD2), ni autenticación reforzada (SCA) en el flujo de pago.

## 16. Arrancarlo y probarlo

### Entorno completo

    docker compose -f platform/docker-compose.yml up --build

La primera vez tarda por la compilación. Con todo arriba:

    # token de la usuaria alice (flujo de contraseña habilitado solo para pruebas locales)
    TOKEN=$(curl -s -d grant_type=password -d client_id=web-app -d username=alice -d password=alice \
      -d "scope=accounts:read payments:read payments:write" \
      http://localhost:8180/realms/bank/protocol/openid-connect/token | python3 -c "import sys,json;print(json.load(sys.stdin)['access_token'])")

    # ver la cuenta
    curl -s -H "Authorization: Bearer $TOKEN" http://localhost:8080/v1/accounts/aaaaaaaa-0000-0000-0000-000000000001

    # hacer un pago (repetir el mismo comando devuelve el mismo pago: es idempotente)
    curl -s -X POST http://localhost:8080/v1/payments -H "Authorization: Bearer $TOKEN" \
      -H "Idempotency-Key: 6f9619ff-8b86-d011-b42d-00c04fc964ff" -H "Content-Type: application/json" \
      -d '{"debtorAccountId":"aaaaaaaa-0000-0000-0000-000000000001","creditorIban":"DE89370400440532013000","amount":{"amount":"25.00","currency":"EUR"},"reference":"alquiler"}'

    # un pago que el antifraude rechaza (importe por encima del límite)
    #   cambiar amount a 10000.01 y usar otra Idempotency-Key

    # otro usuario no ve la cuenta (404, no 403)
    curl -s -o /dev/null -w "%{http_code}\n" -H "Authorization: Bearer $TOKEN" http://localhost:8080/v1/accounts/aaaaaaaa-0000-0000-0000-000000000002

### Qué mirar después de un pago

- **Grafana** en http://localhost:3000: métricas, logs y trazas enlazados.
- **RabbitMQ** en http://localhost:15672 (`bank` / `bank`): la cola `notifications.email` y, si algo falla, `notifications.email.dlq`.
- **Keycloak** en http://localhost:8180.
- **Puertos de los servicios**: gateway 8080, accounts 8081, payments 8082, notification 8083, fraud 8084 (gRPC 9090), Schema Registry 8085 (fuera) y Kafka 29092 (fuera).

### Comprobar el gobierno de contratos (sin Java ni Docker)

    npm install
    npm run lint        # Spectral + Redocly + AsyncAPI + Avro
    npm run docs:build  # documentación HTML de las APIs en docs/site/
    npm run breaking    # cambios incompatibles frente a origin/main

Para ver cómo reacciona: quitar `Idempotency-Key` de un POST o un `description` en el contrato y repetir `npm run lint`.

### Compilar y probar el Java

    mvn verify

Necesita Java 21, Maven y Docker (Testcontainers). Es la primera cosa que hay que hacer: el Java no se ha compilado todavía (sección 15).

## 17. Mapa del repositorio

- `contracts/`: **fuente de verdad**.
  - `openapi/`: las APIs REST (cuentas, pagos).
  - `avro/`: los esquemas de los eventos.
  - `asyncapi/`: el catálogo de eventos.
  - `proto/`: el contrato gRPC de antifraude.
  - `pacts/`: contratos de consumidor.
- `governance/`: lo que hace **cumplir** las reglas.
  - `spectral/`: reglas de estilo propias.
  - `redocly.yaml`: validación y documentación.
  - `oasdiff/`: detección de cambios incompatibles.
  - `avro/`: validación de esquemas.
- `docs/`: guía de estilo, lista de revisión, ciclo de vida y `adr/` (decisiones 0001 a 0005).
- `libs/`
  - `bank-contracts`: genera clases Java desde Avro y protobuf.
  - `bank-web-common`: errores RFC 9457, correlación y manejadores de seguridad compartidos.
- `services/`
  - `api-gateway`, `accounts-service`, `payments-service`, `fraud-service`, `notification-service`.
  - Dentro de cada uno: `src/main/java` (código), `src/main/resources` (configuración y migraciones) y `src/test/java` (pruebas).
- `platform/`
  - `docker-compose.yml`: entorno local.
  - `debezium/`, `keycloak/`, `rabbitmq/`: configuración de cada pieza.
  - `observability/`: Prometheus, Grafana, Tempo, Loki, Promtail, colector y alertas.
  - `k8s/`: `helm`, `istio`, `cilium`, `kyverno`, `keda`, `argocd`.
  - `terraform/`: infraestructura en AWS.
  - `k6/` y `chaos/`: carga y caos.
- `.github/workflows/ci.yml`: el pipeline completo.
- `Dockerfile`: imagen común a todos los servicios.
- `catalog-info.yaml`: catálogo de Backstage.
- `pom.xml` y `package.json`: raíz de Maven (Java) y de las herramientas de gobierno (Node).

## 18. Dónde mirar según la pregunta

- «¿Cómo se evita cobrar dos veces?»: idempotencia en `PaymentService` (clave y hash), clave del hold en `AccountService.createHold`, `inbox` en `captureHold`, Redis en `EmailWorker`.
- «¿Cómo se garantiza que no se pierde un evento?»: outbox en `OutboxPublisher` y `PaymentRecorder`, Debezium en `platform/debezium` y ADR 0002.
- «¿Qué pasa si falla a medias?»: saga y compensación en `PaymentService` (y los límites de la sección 15).
- «¿Cómo se asegura que una API no rompe a sus consumidores?»: oasdiff, Pact y el Schema Registry.
- «¿Quién puede ver qué?»: `AccountService.getOwned` (BOLA), scopes del contrato y Keycloak, políticas de Istio.
- «¿Por qué gRPC y por qué dos brokers?»: secciones 4.2 y 7.1 y ADR 0005.
- «¿Cómo se retira una operación?»: `docs/lifecycle.md` y la operación `/status`.
- «¿Cómo sé que va bien en producción?»: sección 12 y las alertas.
- «¿Cómo se despliega?»: sección 13.3 (Helm, Argo CD, KEDA).

## 19. Glosario

- **API gateway**: puerta de entrada que aplica autenticación, límites y enrutado.
- **Avro**: formato binario de mensajes con esquema.
- **BOLA** (Broken Object Level Authorization): usar un id ajeno para acceder a datos de otro. Se evita comprobando la propiedad en cada acceso.
- **Circuit breaker**: corta las llamadas a una dependencia que falla para no empeorar las cosas.
- **Compensación**: acción que deshace un paso de una saga si un paso posterior falla.
- **Consumer group**: conjunto de consumidores de Kafka que se reparten las particiones de un topic.
- **Contract-first**: escribir primero el contrato de la API y generar el código desde él.
- **Cursor**: marcador opaco para paginar sin saltarse ni repetir filas cuando entran datos nuevos.
- **Debezium**: herramienta que convierte los cambios de una base de datos en eventos.
- **DLQ / DLT**: cola o topic de mensajes muertos, adonde van los mensajes que no se pudieron procesar tras los reintentos.
- **Hold (retención)**: fondos apartados de una cuenta a la espera de confirmar un pago.
- **Idempotencia**: repetir una operación da el mismo resultado que hacerla una vez.
- **Inbox / outbox**: tablas para recibir o publicar eventos de forma fiable y sin duplicados.
- **JWT**: token firmado con la identidad y los permisos de quien llama.
- **mTLS**: TLS en el que ambos extremos se identifican con certificado.
- **OIDC / OAuth2**: estándares para autenticar y autorizar con tokens.
- **PKCE**: protección del flujo de código de autorización para apps públicas.
- **Saga**: operación larga repartida en varios servicios, con compensación por paso en lugar de una transacción distribuida.
- **Schema Registry**: servicio que guarda los esquemas y comprueba su compatibilidad.
- **Scope**: permiso concreto incluido en un token (por ejemplo `payments:write`).
- **SLO**: objetivo de nivel de servicio medible (por ejemplo, p95 bajo 800 ms).
- **WAL**: registro de transacciones de PostgreSQL, que Debezium lee.
