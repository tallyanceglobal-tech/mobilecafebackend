# AZ's Mobile Nation – API (backend)

Spring Boot 4 / Java 17 / PostgreSQL API for repair requests and tracking, used by the `mobilecafefrontend` website and staff portal.

## Endpoints (`/api/issues`)

| Method | Path | Access | Purpose |
|---|---|---|---|
| POST | `/api/issues` | public | Create a repair request → `{ "trackingId": "AZM-XXXXXXXX" }` |
| GET | `/api/issues/{trackingId}` | public | Track a request (no phone, email or address returned) |
| GET | `/api/issues/testimonials` | public | Published customer ratings for the website (first name + initial only) |
| POST | `/api/issues/{trackingId}/feedback` | public | `{ "rating": 1-5, "comment": "..." }`, once per repair, only when Completed (409 otherwise) |
| POST | `/api/issues/portal/login` | public | `{ "password" }` → `{ token, sessionId, expiresAt }` (8-hour session) / 401 |
| POST | `/api/issues/portal/logout` | Bearer token | Revoke the session token |
| GET | `/api/issues` | Bearer token | List all requests (newest first) |
| PUT | `/api/issues/{id}/status` | Bearer token | `{ "status": "Pending" \| "In Progress" \| "In Journey" \| "Completed" }` |
| PUT | `/api/issues/{id}/feedback-visibility` | Bearer token | `{ "published": true \| false }`: show or hide a review on the website |

## Endpoints (`/api/contacts`)

| Method | Path | Access | Purpose |
|---|---|---|---|
| POST | `/api/contacts` | public | Contact page message `{ name, phone, email?, topic?, message }` → 201 `{ ok, id }`. Max 5 per 10 minutes per IP (429 after that) |
| GET | `/api/contacts` | Bearer token | List contact messages (newest first) |
| PUT | `/api/contacts/{id}/status` | Bearer token | `{ "status": "New" \| "Contacted" \| "Closed" }` |

Every contact message is saved in `contact_requests` (with date and time) and emailed to `CONTACT_NOTIFY_EMAIL` (default `tallyanceglobal@gmail.com`). The email's Reply-To is the customer's address when they gave one.

Portal calls send `Authorization: Bearer <token>`. Sessions live in memory, so a backend restart signs staff out.

Progress follows the status automatically: Pending 0 %, In Progress 40 %, In Journey 75 %, Completed 100 %.
If WhatsApp is configured, the customer gets a WhatsApp message on creation and on every status change.
If mail is configured, they get a branded confirmation email and an email on every status change; the Completed email asks for a rating.
Set `MAIL_PREVIEW_DIR` (development only) to also save each email as an HTML file you can open in a browser.

## Configuration

Everything comes from environment variables. See `.env.example` for the full list.
Secrets never go in `application.properties`.

## Run locally

```bash
# PostgreSQL running locally with a database named mobile_repair_db
cp .env.example .env            # fill DB_PASSWORD, PORTAL_PASSWORD, MAIL_USERNAME, MAIL_PASSWORD
./mvnw spring-boot:run          # http://localhost:2585
```

The app reads `.env` from the folder it is started in (optional). Real environment variables override it.

### Confirmation emails (Gmail)

1. Turn on 2-Step Verification for the Gmail account that will send the emails.
2. Create an App password: Google Account → Security → App passwords.
3. Put the Gmail address in `MAIL_USERNAME` and the 16-character app password in `MAIL_PASSWORD`, then restart.

If `MAIL_USERNAME` is empty, requests still work but no email is sent (the log says so).

Tables are created and updated automatically (`ddl-auto=update`).

## Build

```bash
./mvnw -DskipTests package      # target/MobileRepairBackendApplication-0.0.1-SNAPSHOT.jar
```
