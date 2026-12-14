# ms-tallerpro-bff

Backend for Frontend de **TallerPro**. Implementa el flujo del Caso 3:
**JWT → API Gateway → BFF → microservicio**.

Spring Boot 4.1 · Java 25 · Spring Cloud Gateway (WebMVC) como proxy · Spring Security OAuth2 Resource Server.

```
SPA --Bearer JWT--> api-gateway :8080 --> ms-tallerpro-bff :8084 --(mismo Bearer)--> ms-tallerpro-jobs    :8081
                     (valida JWT,          (revalida JWT,                          --> ms-tallerpro-catalog :8082
                      CORS)                 reparte y agrega)                      --> ms-tallerpro-report  :8085
                                                                                   --> ms-tallerpro-audit   :8086
```

## Qué hace

1. **Proxy**: reenvía cada prefijo al microservicio que corresponde, sin reescribir el path y con
   el mismo `Authorization`. Cada microservicio revalida el token y decide por rol (`@PreAuthorize`).
2. **Vistas agregadas** (`/api/bff/**`): endpoints propios que juntan datos de varios
   microservicios en una sola respuesta para el frontend.
3. **Confianza cero**: valida el JWT otra vez (firma, `iss`, `aud`, `exp`). Si alguien llega a la
   red interna sin pasar por el gateway, recibe `401`.

## Rutas

| Prefijo | Destino | Variable |
|---|---|---|
| `/api/v1/ordenes/**`, `/api/v1/admin/kafka/**` | ms-tallerpro-jobs | `JOBS_URL` (default `http://localhost:8081`) |
| `/api/v1/talleres/**`, `/api/v1/servicios/**` | ms-tallerpro-catalog | `CATALOG_URL` (default `http://localhost:8082`) |
| `/api/report/**` | ms-tallerpro-report | `REPORT_URL` (default `http://localhost:8085`) |
| `/api/audit/**` | ms-tallerpro-audit | `AUDIT_URL` (default `http://localhost:8086`) |
| `/api/bff/**` | **propio del BFF** | — |
| `/actuator/health` | propio, público | — |

## `GET /api/bff/ordenes/{id}/detalle`

Detalle completo de una orden en una sola llamada. Antes eran 4 llamadas desde el navegador:

| Bloque | Origen | ¿Obligatorio? |
|---|---|---|
| `orden` | jobs `GET /api/v1/ordenes/{id}` | Sí: si falla, se devuelve su mismo código (`404`, `403`) o `503` si jobs está caído |
| `bahia` | catalog `GET /api/v1/talleres/{tallerId}/bahias/{bahiaId}` | No (solo si la orden tiene bahía) |
| `mecanico` | catalog `GET /api/v1/talleres/{tallerId}/mecanicos/{mecanicoId}` | No (solo si tiene mecánico) |
| `timeline` | audit `GET /api/audit/orders/{id}/timeline` | No |

Los bloques opcionales se consultan **en paralelo**. Si uno falla, el detalle se entrega igual,
sin ese bloque y con una advertencia. Por ejemplo, un `JefeTaller` no tiene rol para ver la
auditoría (audit responde `403`):

```json
{
  "orden":    { "id": "8999408d-…", "estado": "EN_REPARACION", "vehiculoPatente": "BB1111", "...": "..." },
  "bahia":    { "id": "…", "nombre": "Bahía 1", "...": "..." },
  "mecanico": { "id": "…", "nombre": "Juan Pérez", "...": "..." },
  "timeline": null,
  "completo": false,
  "advertencias": [
    { "bloque": "timeline", "estado": 403, "mensaje": "Tu rol no tiene permiso para ver esta informacion" }
  ]
}
```

Cada bloque se devuelve tal como lo entrega su microservicio, sin re-mapear sus DTOs: un campo
nuevo en un servicio no obliga a cambiar el BFF.

## Variables de entorno

| Variable | Default | Descripción |
|---|---|---|
| `SERVER_PORT` | `8084` | Puerto del BFF |
| `TALLERPRO_JWT_ENABLED` | `true` | `false` solo para desarrollo local sin tenant (fijo en `true` con el perfil `prod`) |
| `AZURE_TENANT_ID`, `AZURE_API_CLIENT_ID` | — | Issuer y audience del JWT (los mismos que el gateway) |
| `JOBS_URL`, `CATALOG_URL`, `REPORT_URL`, `AUDIT_URL` | `localhost:808x` | URL base de cada microservicio |
| `BFF_CONNECT_TIMEOUT`, `BFF_READ_TIMEOUT` | `2s`, `5s` | Timeouts de las llamadas del detalle agregado |

## Ejecución

```bash
# Local sin tenant (los microservicios también con TALLERPRO_JWT_ENABLED=false)
TALLERPRO_JWT_ENABLED=false ./mvnw spring-boot:run

# Tests: seguridad (401), proxy de punta a punta contra microservicios falsos y detalle agregado
./mvnw test
```

En producción se levanta con `Backend/docker-compose.prod.yml` (servicio `ms-tallerpro-bff`,
solo en la red `apps`, sin puertos publicados).
