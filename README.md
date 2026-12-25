# AZ's Mobile Nation – API (backend)

Spring Boot 4 / Java 17 / PostgreSQL API for repair requests and tracking, used by the `mobilecafefrontend` website and staff portal.

## Endpoints (`/api/issues`)

| Method | Path | Access | Purpose |
|---|---|---|---|
| POST | `/api/issues` | public | Create a repair request → `{ "trackingId": "AZM-XXXXXXXX" }` |
| GET | `/api/issues/{trackingId}` | public | Track a request (no phone, email or address returned) |
| POST | `/api/issues/portal/login` | public | Check the portal password → 200 / 401 |
| GET | `/api/issues` | header `X-Portal-Key` | List all requests (newest first) |
| PUT | `/api/issues/{id}/status` | header `X-Portal-Key` | `{ "status": "Pending" \| "In Progress" \| "In Journey" \| "Completed" }` |

Progress follows the status automatically: Pending 0 %, In Progress 40 %, In Journey 75 %, Completed 100 %.
If WhatsApp is configured, the customer gets a WhatsApp message on creation and on every status change; if mail is configured, they get a confirmation email.

## Configuration

Everything comes from environment variables. See `.env.example` for the full list.
Secrets never go in `application.properties`.

## Run locally

```bash
# PostgreSQL running locally with a database named mobile_repair_db
export DB_PASSWORD=your-local-postgres-password
export PORTAL_PASSWORD=choose-a-portal-password
./mvnw spring-boot:run          # http://localhost:2585
```

Tables are created and updated automatically (`ddl-auto=update`).

## Build

```bash
./mvnw -DskipTests package      # target/MobileRepairBackendApplication-0.0.1-SNAPSHOT.jar
```
