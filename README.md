# AZ's Mobile Cafe – API (backend)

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
| POST | `/api/issues/portal/sheet-sync` | Bearer token | Send every request to the Google Sheet → `{ ok, count }`; 503 if the sheet is not connected |

## Endpoints (`/api/contacts`)

| Method | Path | Access | Purpose |
|---|---|---|---|
| POST | `/api/contacts` | public | Contact page message `{ name, phone, email?, topic?, message }` → 201 `{ ok, id }`. Max 5 per 10 minutes per IP (429 after that) |
| GET | `/api/contacts` | Bearer token | List contact messages (newest first) |
| PUT | `/api/contacts/{id}/status` | Bearer token | `{ "status": "New" \| "Contacted" \| "Closed" }` |

Every contact message is saved in `contact_requests` (with date and time) and emailed to `CONTACT_NOTIFY_EMAIL` (default `tallyanceglobal@gmail.com`). The email's Reply-To is the customer's address when they gave one.

Portal calls send `Authorization: Bearer <token>`. Sessions live in memory, so a backend restart signs staff out.

Progress follows the status automatically: Pending 0 %, In Progress 40 %, In Journey 75 %, Completed 100 %.
If WhatsApp is configured, the customer gets a WhatsApp message on creation and on every status change (see "Automatic WhatsApp").
If the Google Sheet is connected, every request is copied to it and kept up to date (see [deploy/google-sheet/README.md](deploy/google-sheet/README.md)).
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

### Automatic WhatsApp (optional, Meta WhatsApp Cloud API)

Without this, staff send WhatsApp updates from the portal with one tap: the message is pre-filled and opens on their phone.
To have the backend send messages from the shop's number automatically:

1. Create a Meta Business account and add a WhatsApp Business number in Meta's WhatsApp Manager (business.facebook.com).
   The number must be one that is not already used in the WhatsApp app, or is moved to the Cloud API.
2. Create two message templates, category **Utility**, language **English**:
   - `repair_confirmation`:
     `Hi {{1}}, your repair request at AZ's Mobile Cafe is confirmed. Tracking ID: {{2}}. Device: {{3}}. Our technician will call you shortly with an estimate. Track your repair: {{4}}`
   - `repair_status_update`:
     `Hi {{1}}, update on your repair {{2}}: {{3}}. {{4}} Track your repair: {{5}}`
3. Once Meta approves them, set these on the server:
   `WHATSAPP_PHONE_ID`, `WHATSAPP_TOKEN` (a permanent System User token),
   `WHATSAPP_TEMPLATE_CONFIRMATION=repair_confirmation`, `WHATSAPP_TEMPLATE_STATUS=repair_status_update`, `WHATSAPP_TEMPLATE_LANG=en`.
   Then redeploy the backend.

Meta charges a small fee per business-started conversation. Without template names, messages go as plain text, which Meta only delivers to customers who messaged the shop in the last 24 hours.

## Build

```bash
./mvnw -DskipTests package      # target/MobileRepairBackendApplication-0.0.1-SNAPSHOT.jar
```
