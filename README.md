# fumiga-plagas-documents-service

Microservicio **documents** de Fumiga Plagas (ADR-004). Certificados de servicio en PDF con QR, verificación pública y datos de la empresa.

- **Puerto:** 8094 (`FUMIGA_DOCUMENTS_PORT`). La web y el móvil entran por el gateway en :8080 (`fumiga-plagas-infra`).
- **Rutas:** `/api/v1/certificates/**` (ADMIN todos, CUSTOMER los suyos), `/api/v1/settings/company` (ADMIN), `/api/v1/public/certificates/{código}` (sin sesión, HU-PUB-001).
- **Base de datos:** esquema `documents`, migrado por [`fumiga-plagas-documents-db`](https://github.com/Kevin-Stiven-Lopez-Amaya404/fumiga-plagas-documents-db).
- **Eventos (ADR-005):** escucha `operations.order.finalized` (cola `documents.order-finalized`, con reintentos y cola `.dlq`) y emite el certificado. Publica `documents.certificate.issued` y `documents.certificate.revoked`.
- **Depende de:** `operations-service` (detalle de la orden y técnico) y `customers-service` (NIT y vigencia del plan), por HTTP con token de servicio (rol `SERVICE`).

## Reglas
- RN-DOC-01: un certificado por orden, y solo si está finalizada (idempotente: el mismo evento dos veces no emite dos).
- RN-DOC-02: número consecutivo `CERT-<año>-<0001>`.
- RN-DOC-03: vigencia según el plan del cliente (180 o 90 días); sin plan, 90.
- RN-DOC-05: el QR lleva a la verificación pública, sin sesión.
- RN-DOC-08 (nueva): se guarda una copia (snapshot) de todo lo impreso; el PDF siempre sale igual aunque cambien los datos de origen.
- El QR lleva a `FUMIGA_PUBLIC_WEB_URL/verificar/<código>` (código aleatorio de 12 caracteres).

## Estructura (DDD + hexagonal)
| Módulo | Qué contiene |
|---|---|
| `documents-core` | Dominio (Certificate, snapshot, StationResult) y caso de uso `Certificates`. Sin Spring. |
| `documents-adapters` | JDBC, clientes HTTP, PDF (OpenPDF + ZXing), listener de RabbitMQ, REST. |
| `documents-app` | Arranque, seguridad y `application.yml`. |
| `platform` | Copia común a todos los servicios (JWT, errores, outbox + relay, token de servicio). |

## Arrancar
```bash
# antes: fumiga-plagas-infra (Postgres, RabbitMQ, migraciones, gateway), operations y customers
mvn -q install -DskipTests
mvn -pl documents-app spring-boot:run
```

## Pruebas
`mvn verify`. La CI las corre en cada PR.
