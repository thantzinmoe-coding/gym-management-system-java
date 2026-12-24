# Gym Management System — Backend

Spring Boot REST API and WebSocket (STOMP/SockJS) server for the Gym Management System. The React frontend lives in `../gym-management-system-react` and the Python predictive analytics service lives in `../gym-ml-service`.

## Tech stack

- Java 17, Spring Boot 3.5.3, Maven (wrapper included)
- Spring Web, Spring Security (JWT via `jjwt`, 24h access tokens + 12h refresh tokens with `userId` claim), Spring Data JPA / Hibernate, Bean Validation
- PostgreSQL 17 (primary database / Supabase) and Redis (sessions, OTP verification & password-reset codes); the MongoDB starter is declared in `pom.xml` and excluded in local Docker autoconfiguration
- WebSocket (STOMP + SockJS at `/ws`) for real-time Member ↔ Trainer chat, notifications, and online status broadcasts
- Transactional HTML email templates (`src/main/resources/templates/mailTemplates`) delivered via Brevo HTTP API (`BREVO_API_KEY`) or Spring Mail (SMTP / Mailpit)
- Image upload storage with automatic switching between Cloudinary (`CloudinaryStorageService`) and local disk (`LocalStorageService`) via `StorageServiceFactory`
- springdoc OpenAPI (Swagger UI), ModelMapper, Lombok

## Prerequisites

- JDK 17
- PostgreSQL 17 (or Supabase) and Redis instances reachable from the app
- An SMTP server (or Mailpit locally / Brevo API key in production) for outgoing mail

## Configuration

`application.properties` activates the `prod` profile by default (`spring.profiles.active=prod`), configures `api.base.path=/api/v1`, sets allowed CORS origins (`app.cors.allowed-origins`), and points to the internal ML service (`ml.service.url`).

`application-prod.yaml` reads its settings from environment variables:

| Variable | Purpose |
| --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL / Supabase connection |
| `DDL_AUTO` | Hibernate schema mode (`validate` by default in `prod`; set to `update` on first deploy) |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_USER`, `REDIS_PASSWORD`, `REDIS_SSL` | Redis connection (`REDIS_USER` defaults to `default`) |
| `BREVO_API_KEY`, `BREVO_SENDER_NAME` | Brevo HTTP API for transactional email delivery |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` | SMTP server and verified sender address |
| `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE` | SMTP options |
| `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`, `CLOUDINARY_FOLDER` | Cloudinary image storage (falls back to local `UPLOAD_DIR` when unset) |
| `UPLOAD_DIR` | Local disk directory for uploaded images (default `upload-dir`) |
| `JWT_SECRET` | Secret key (32+ chars) used to sign and verify JWTs |
| `APP_CORS_ALLOWED_ORIGINS` | Comma-separated list of browser origins allowed for REST & WebSocket |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` | Optional first-boot admin creation when no admin exists |
| `SWAGGER_ENABLED` | Enable Swagger UI / OpenAPI docs in `prod` (`false` by default) |
| `ML_SERVICE_URL`, `ML_API_KEY` | Internal FastAPI ML service URL and shared `X-ML-API-Key` |
| `PORT` | HTTP port (default `8080`) |

Check `src/main/resources/application-prod.yaml` and `src/main/resources/application-docker.yaml` for the full list.

For local non-Docker development, copy `src/main/resources/application-dev.example.yaml` to `src/main/resources/application-dev.yaml` (git-ignored) or edit `application-dev.properties` and run with the `dev` profile. Never commit real passwords, API keys or JWT secrets.

`compose.yaml` runs the backend (`SPRING_PROFILES_ACTIVE=docker`) and Mailpit in Docker. It joins the shared `gym-net` network alongside `../database`, `../redis`, `../gym-management-system-react` and `../gym-ml-service`.

### Access control

Access is enforced in two layers:

1. **Route rules** in `config/beans/SecurityConfig.java` decide which roles may call a route:
   - **Public:** sign-up, login, OTP verification, password reset, one-time profile and detail creation during onboarding, file downloads (`/api/v1/files/**`), and read-only home summary stats, reviews and equipment.
   - **Chat & WebSocket whitelist:** `/ws/**`, `/api/chat/**`, `/api/v1/chat/**`, and `/api/v1/online-status/**`.
   - **Admin only:** `/api/v1/super_admin/**` (except active trainer lists and trainer booked-member lookups), salaries, attendance management, notification sending, and package/schedule/equipment administrative mutations.
   - **Everything else:** requires an authenticated user.
2. **Ownership checks** with `common/util/CurrentUser`: routes taking a user, member, trainer or booking ID verify ownership or admin privileges (`requireSelfOrAdmin(id)`).

Other users' profiles are returned without sensitive PII (NRC, phone, address or date of birth). Sign-up only creates `MEMBER` or `TRAINER` accounts; `RoleSeeder` ensures the `MEMBER`, `TRAINER` and `ADMIN` roles exist on startup.

### Real-time chat & online status (`features/message`)

The chat system combines REST persistence with STOMP/SockJS real-time messaging so messages never drop and conversations load with full context:

- **REST endpoints** (`ChatRestController`, mapped to both `/api/chat` and `/api/v1/chat`):
  - `GET /contacts/{userId}?role=TRAINER|MEMBER` — returns all active users of the target role merged with the caller's existing chat rooms. Contacts are sorted by:
    1. Active rooms with messages (most recent message timestamp first)
    2. Assigned trainers or assigned members from booked gym packages (`isAssigned = true`)
    3. Real user accounts (`id DESC`)
    4. Seeded demo accounts (`@demo.gym.test`, `id ASC`)
  - `GET /rooms/{userId}` — returns existing `ChatRoom` records for `userId` with the latest message and partner details.
  - `GET /history/{user1Id}/{user2Id}` — returns chronological private message history between two users.
  - `POST /send` — saves a `ChatMessage`, creates or updates the `ChatRoom`, refreshes the sender's online status, and broadcasts the saved message over STOMP to both `/user/queue/messages` and `/topic/chat/{userId}` for the recipient and sender.
- **WebSocket STOMP endpoints** (`WebSocketConfig`, `ChatWebSocketController`, `JwtWebSocketAuthInterceptor`, `WebSocketEventListener`):
  - SockJS/STOMP handshake at `/ws`.
  - `@MessageMapping("/chat.send")` processes messages sent directly over STOMP.
  - `JwtWebSocketAuthInterceptor` authenticates the STOMP `CONNECT` frame using the `Authorization: Bearer <token>` header.
  - `WebSocketEventListener` tracks connected sessions via `OnlineUserService` and broadcasts real-time status changes (`{ "<userId>": true/false }`) to `/topic/online-status`.
- **Online Status REST endpoints** (`OnlineStatusController` under `/api/v1/online-status`):
  - `POST /check` — accepts a JSON array of user IDs and returns a map of `{ "<userId>": true/false }`.
  - `GET /{userId}` — returns `{ "online": true/false }` for a single user.

### Analytics (churn and recommendations)

`features/analytics` forwards requests to the internal Python service in `../gym-ml-service`, adding role checks and member names:

| Variable | Default | Purpose |
| --- | --- | --- |
| `ML_SERVICE_URL` | `http://localhost:8000` | Base URL of `gym-ml-serve` |
| `ML_API_KEY` | *(empty)* | Shared secret, sent as `X-ML-API-Key` |

If the ML service is down, only `/api/v1/analytics/*` returns `503 Service Unavailable`. The rest of the API is unaffected.

## Run locally (without Docker)

```bash
# Linux / macOS
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

```powershell
# Windows PowerShell
$env:SPRING_PROFILES_ACTIVE = "dev"; .\mvnw.cmd spring-boot:run
```

The API is served at `http://localhost:8080/api/v1` (and chat at `http://localhost:8080/api/chat`). Swagger UI is at `http://localhost:8080/swagger-ui.html`. The WebSocket (SockJS/STOMP) endpoint is `/ws`.

## Build and test

```bash
./mvnw test
./mvnw clean package
```

## Docker

```bash
# Recommended: run with Docker Compose on the shared gym-net network
docker compose up -d --build
```

Or standalone:

```bash
docker build -t gym-management-system .
docker run -p 8080:8080 --env-file .env gym-management-system
```

The `Dockerfile` uses a two-stage build (Maven build on Temurin 17, then a slim Temurin 17 JRE Alpine runtime). Set `MAX_METASPACE=256m` (already configured in `compose.yaml`).

## Project structure

```
.
├── Dockerfile
├── compose.yaml
├── pom.xml
├── mvnw, mvnw.cmd
├── upload-dir/                     # uploaded files (local storage fallback)
└── src
    ├── main
    │   ├── java/org/java_proj/gym_management_system
    │   │   ├── GymManagementSystemApplication.java
    │   │   ├── common/             # constants, converters, events, JPA naming, middleware, storage, utils
    │   │   ├── config/             # beans (Security, WebSocket, JWT, Swagger), exceptions, response, seeders
    │   │   ├── model/              # JPA entities (User, Profile, ChatRoom, ChatMessage, OnlineUser, Booking...)
    │   │   ├── home/               # public home & dashboard summary
    │   │   └── features/           # one package per feature (controller / service / repository / dto)
    │   │       ├── analytics            ├── assignedGymPackage   ├── bookPackage
    │   │       ├── feedback             ├── files                ├── forgotPassword
    │   │       ├── manageAttendance     ├── manageEquipment      ├── managePackage
    │   │       ├── manageSchedule       ├── message (chat)       ├── notification
    │   │       ├── profile              ├── salary               ├── superAdmin
    │   │       ├── userDetailInfo       └── users
    │   └── resources
    │       ├── application.properties, application-docker.yaml, application-prod.yaml
    │       ├── application-dev.example.yaml, application-dev.properties
    │       ├── json/               # sample request payloads
    │       └── templates/          # logo and HTML mail templates
    └── test/java/org/_java_proj/gym_management_system
        └── GymManagementSystemApplicationTests.java
```
