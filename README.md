# NML Online

A turn-based strategy game where players manage territories, armies, vehicles, and resources on an interactive map. Built with **Spring Boot 4.1 / Java 25** on the backend and **Angular 22** on the frontend.

## Table of Contents

- [Architecture](#architecture)
- [Quick Start (Local Development)](#quick-start-local-development)
- [Environment Variables Reference](#environment-variables-reference)
- [Spring Profiles](#spring-profiles)
- [Database Migrations (Flyway)](#database-migrations-flyway)
- [Docker Deployment](#docker-deployment)
- [CI/CD](#cicd)
- [CORS](#cors)
- [Authentication Flow](#authentication-flow)
- [API Endpoints](#api-endpoints)
- [Testing](#testing)
- [Project Structure](#project-structure)
- [Security Notes](#security-notes)
- [IDE Setup](#ide-setup)
- [Common Issues](#common-issues)
- [License](#license)

## Architecture

```
nmlOnline/
├── nml-ms/                    # Spring Boot backend
│   ├── src/main/java/          # Java 25 source
│   ├── src/main/resources/     # Configuration, Flyway migrations (db/migration)
│   ├── src/test/               # Integration & unit tests
│   └── pom.xml                 # Maven build
│
├── nml-ui/         # Angular 22 frontend
│   ├── src/app/                # Application source
│   │   ├── pages/              # Route pages (login, carte, joueur, boutique, admin…)
│   │   ├── services/           # HTTP, token & signal-based state services
│   │   ├── guards/             # Auth & admin route guards
│   │   ├── models/             # TypeScript interfaces
│   │   └── core/               # Constants, interceptors
│   ├── src/environments/       # API base URL
│   └── angular.json
│
├── pom.xml                     # Parent POM
├── Dockerfile                  # Full-stack image (Angular build + Spring Boot)
└── .gitignore
```

### Backend stack

- Java 25, Spring Boot 4.1.1, Spring Data JPA, Spring Security
- H2 in-memory (default/dev) or PostgreSQL 14 (test, embedded; production, server)
- Flyway for schema migrations (test and production PostgreSQL; not default/dev)
- JWT authentication with HttpOnly refresh-token cookie
- Lombok

### Frontend stack

- Angular 22, standalone components, signals, control flow (`@if`/`@for`)
- Angular Material, SCSS
- Signal-based state in services (`signal`/`computed`/`httpResource`) — no NgRx
- Jest for unit tests, ESLint + Prettier for linting/formatting

---

## Quick Start (Local Development)

### Prerequisites

- **JDK 25**
- **Maven 3.9+** (or use the included `mvnw` wrapper)
- **Node.js 24** (24.15+, same major as the Docker build and CI) and **npm 11+**
- **Git**

### 1. Clone & Backend

```bash
git clone https://github.com/nursek/nmlOnline.git
cd nmlOnline/nml-ms
```

The backend needs two environment variables to start:

```bash
# Linux / macOS
export JWT_SECRET="dev-only-secret-key-at-least-32-characters-long-do-not-use-in-prod"
export JWT_PEPPER="dev-only-pepper-secret-at-least-16-characters"

# Windows PowerShell
$env:JWT_SECRET="dev-only-secret-key-at-least-32-characters-long-do-not-use-in-prod"
$env:JWT_PEPPER="dev-only-pepper-secret-at-least-16-characters"
```

Then run with the `dev` profile to get seed data:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Or, on Windows:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

The backend starts on **http://localhost:8080**.

### 2. Frontend

```bash
cd ../nml-ui
npm install
npm start      # runs on http://localhost:4200, proxies /api → localhost:8080
```

Open **http://localhost:4200** in your browser.

### 3. Dev accounts (dev profile only)

| Username | Password | Role |
|----------|----------|------|
| cegorach | cegorach | USER |
| mortarion | mortarion | USER |
| angron | angron | USER |
| lurio | lurio | USER |
| nursek | nursek | USER |
| imotekh | imotekh | USER |
| trazyn | trazyn | USER |
| admin | admin | ADMIN |

---

## Environment Variables Reference

### Required (all environments)

| Variable | Min length | Description |
|----------|-----------|-------------|
| `JWT_SECRET` | 32 chars | HMAC signing key for JWT access tokens. **App will not start without it.** |
| `JWT_PEPPER` | 16 chars | Pepper prepended to passwords before BCrypt. **App will not start without it.** |

### Required (production only)

| Variable | Example | Description |
|----------|---------|-------------|
| `DATABASE_URL` | `jdbc:postgresql://db:5432/nmlonline` | PostgreSQL JDBC URL |
| `DATABASE_USERNAME` | `nmlonline` | DB user |
| `DATABASE_PASSWORD` | *(secret)* | DB password |
| `ADMIN_PASSWORD` | *(secret)* | Password of the initial `admin` account |

### Optional (all environments)

| Variable | Default | Description |
|----------|---------|-------------|
| `SPRING_PROFILES_ACTIVE` | *(none)* | `dev` for seed data, `prod` for PostgreSQL |
| `SERVER_PORT` | `8080` | HTTP port |
| `APP_COOKIE_SECURE` | `true` (default), `false` (dev) | Set `false` for local HTTP |
| `APP_CORS_ALLOWED_ORIGINS` | *(empty)* | Comma-separated extra CORS origins |
| `REGISTRATION_INVITE_CODE` | *(empty)* | Prod only: enables invitation-only registration. Empty means registrations closed. |
| `APP_IMPORT_DEMO_DATA` | `false` in prod | Demo mode: game data is wiped and the demo boards reloaded at every boot |
| `BOARDS_STORAGE_DIR` | `./target/board-assets` (default/dev), `/app/static/boards` (prod) | Directory for uploaded board assets |

---

## Spring Profiles

Four profiles. They differ on **three axes**: the database engine, who creates the schema (Hibernate
from the entities, or Flyway from the `.sql` files), and what gets seeded.

| | *default* (none) | `dev` | `test` | `prod` |
|---|---|---|---|---|
| **Engine** | H2 in-memory | H2 in-memory | **PostgreSQL 14** (embedded) | **PostgreSQL 14** |
| **Schema built by** | Hibernate `ddl-auto=create` | Hibernate `ddl-auto=create` | **Flyway (toutes)** | **Flyway (toutes)** |
| **Hibernate role** | writes | writes | **validates** | **validates** |
| **Flyway** | disabled | disabled | enabled | enabled |
| **Demo boards (7-player map + 6-player map)** | yes | yes | yes | no |
| **Accounts created** | one per demo player | demo players + `admin` | 3 (`testuser1/2`, `testadmin`) | `admin` only |
| **Refresh cookie `Secure`** | `true` | `false` | `true` | `true` |
| **Actuator** | defaults | defaults | defaults | `health` |

Since the `test` profile runs on a real PostgreSQL built by Flyway, **every integration test already
is a prod-parity test**: same engine, same schema, same migrations. A field added to an entity
without a migration fails `mvn test` in seconds.

The only remaining divergence is `default`/`dev`, which still build their schema from the Java
entities. [`ProdBootParityTest`](#detecting-prodtest-divergence-before-deploying) additionally boots
the whole `prod` profile to cover prod-only configuration.

### Default (no profile)

```bash
JWT_SECRET=... JWT_PEPPER=... ./mvnw spring-boot:run
```

- Database: H2 in-memory, `ddl-auto=create`, wiped on every restart
- Imports the demo board and the 7 demo players, and creates a login per player (password = username)
- Refresh cookie is always `Secure` (works on `localhost`, a secure context)

### `dev` — H2 in-memory + seed data

```bash
JWT_SECRET=... JWT_PEPPER=... ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

- Same H2 in-memory DB and same demo import as the default profile
- **Auto-creates the 8 dev accounts** listed above (`DevDataInitializer`, `dev` only)
- H2 console **disabled** (even in dev)

### `test` — used by Maven Surefire

```bash
./mvnw clean test
```

- **Real PostgreSQL 14**, started inside the JVM by the `@EmbeddedPostgresTest` annotation (native
  binaries pulled from Maven — no Docker, nothing to install)
- Schema built by Flyway and verified by `ddl-auto=validate`, exactly like prod
- Hardcoded test secrets
- No external configuration needed

The profile is **not** activated by Maven: every integration test carries `@EmbeddedPostgresTest`
(which bundles `@ActiveProfiles("test")`). A new test class without it silently runs on the
*default* profile — H2, with the demo import enabled — and would no longer be a prod-parity test.

Use `mvn clean test` rather than `mvn test`: a stale `target/classes/db/migration` keeps renamed
migration files and Flyway then reports duplicate versions. The Docker image is unaffected.

### `prod` — PostgreSQL, production-ready

```bash
export JWT_SECRET="your-32+-char-production-secret"
export JWT_PEPPER="your-16+-char-production-pepper"
export DATABASE_URL="jdbc:postgresql://your-db-host:5432/nmlonline"
export DATABASE_USERNAME=nmlonline
export DATABASE_PASSWORD="your-secure-password"
export ADMIN_PASSWORD="choose-a-strong-password"
./mvnw spring-boot:run -Dspring-boot.run.profiles=prod
```

`DATABASE_URL` defaults to `jdbc:postgresql://localhost:5432/nmlonline`, but `DATABASE_USERNAME`,
`DATABASE_PASSWORD`, `ADMIN_PASSWORD`, `JWT_SECRET` and `JWT_PEPPER` have **no default**: if any is
missing the context fails to start on an unresolvable placeholder. That is deliberate — better a
loud boot failure than a silent misconfiguration.

- `ddl-auto=validate` — schema is managed by Flyway (see below)
- `spring.jpa.open-in-view=false` — **do not override it with `SPRING_JPA_OPEN_IN_VIEW=true`**: it hides
  lazy-loading bugs instead of fixing them. DTOs are built inside the service transaction
  (`AdminService`, `PlayerService.findAllDto`, `BoardService`…), never in a controller.
- Refresh cookies are `Secure` (+ `HttpOnly`, `SameSite=Strict`)
- Actuator: `/actuator/health` only
- No seed data

---

## Database Migrations (Flyway)

Schema migrations are handled by **Flyway**. Flyway is enabled in the `prod` and `test` profiles; it stays disabled for the H2 default/`dev` profiles, which build their schema from the
entities via `ddl-auto`.

- Migration scripts live in `nml-ms/src/main/resources/db/migration/`, named `V<n>__description.sql`.
- `V1__baseline.sql` is a `pg_dump --schema-only` of the production database as of 2026-07-23.
- On the **existing prod database**: `baseline-on-migrate=true` marks it as version 1 **without executing V1**,
  then applies any newer migrations on startup.
- On a **fresh/empty database** (new server, staging): V1 runs and creates the full schema.

### Adding a migration

Any schema change (new entity, new column, new index…) MUST ship as a migration script:

1. Create `V2__add_score_column_to_players.sql` (next free version number) in `db/migration/`.
2. Update the JPA entity accordingly — `ddl-auto=validate` will refuse to start if they diverge.
3. Commit both together. Migrations run automatically at application startup.

Never edit an already-applied migration file — always add a new one.

### End-game schema (V40)

`V40__game_end_and_gazette.sql` adds `boards.finished_at`, `winner_player_id` and
`winner_adjusted`, the `elimination_events` history (per-board death order and victim snapshot)
and the `gazette_issues` table (public payload + admin-only `editor_notes`), and extends the
`announcements` type check with `FINAL_DUEL`.

### Detecting prod/test divergence before deploying

`ProdBootParityTest` starts a real PostgreSQL 14 **inside the JVM** (native binaries pulled from Maven,
no Docker and nothing to install), applies every migration to it, then boots the whole application with
the `prod` profile — so `ddl-auto=validate`, Flyway, the `prod`-only beans and the admin API all run
exactly as they will in production. It then imports the demo players and calls the admin API.

It catches the three axes where runtimes used to differ from prod:

| Axis | Caught failure |
|---|---|
| Schema — JPA entities vs migrations | `missing column …` / `missing sequence …`, app refuses to start |
| Engine — H2 vs PostgreSQL | SQL or DDL accepted by H2 but rejected by PostgreSQL |
| Prod configuration | missing `ADMIN_PASSWORD`, `prod`-only bean failing, entity mapped outside a transaction |

Run it with `./mvnw clean test -Dtest=ProdBootParityTest` (~10 s). A field added to an entity without a migration fails the build
locally, before the push.

> Run `mvn clean test` rather than `mvn test`: a stale `target/classes/db/migration` keeps renamed
> migration files and Flyway then reports duplicate versions. The Docker image is unaffected
> (`mvn clean package` + `target/` in `.dockerignore`).

---

## Docker Deployment

The root `Dockerfile` is a multi-stage build that compiles the Angular frontend, packages the Spring Boot backend, and produces a single runtime image with static assets embedded.

### Image features

- **Non-root**: runs as the `nmlonline` user
- **Health check**: polls `/actuator/health` every 30 seconds
- **Profile**: `SPRING_PROFILES_ACTIVE=prod` is the image default, so a container never starts on H2 with demo accounts by accident
- **Memory**: `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75` (override the variable to tune the JVM)
- **Static assets**: Angular build copied to `/app/static/`, served by Spring Boot

### Build

```bash
# Full-stack image (backend + embedded Angular UI) — build from repo root
docker build -t nml-online/backend:latest .
```

### Run

```bash
docker run -d \
  --name nml-backend \
  -p 8080:8080 \
  -v nml-boards:/app/static/boards \
  -e JWT_SECRET="your-32+-char-production-secret" \
  -e JWT_PEPPER="your-16+-char-production-pepper" \
  -e DATABASE_URL="jdbc:postgresql://host.docker.internal:5432/nmlonline" \
  -e DATABASE_USERNAME="nmlonline" \
  -e DATABASE_PASSWORD="your-secure-password" \
  -e ADMIN_PASSWORD="choose-a-strong-password" \
  -e APP_COOKIE_SECURE="true" \
  -e APP_CORS_ALLOWED_ORIGINS="https://nml.yourdomain.com" \
  nml-online/backend:latest
```

> Mount `nml-boards` on `/app/static/boards` (not `/app/static/`): board images uploaded by the
> admin are runtime data, and mounting a volume over the whole directory would hide the bundled
> Angular build. Without this volume, uploads are lost when the container is replaced.

### Serve the frontend

When using the root `Dockerfile`, the frontend is already included. If you prefer to mount it separately:

```bash
cd nml-ui
npm run build
# Output: dist/nml-ui-copilot-angular/browser/
```

Copy the build output to either:
- `nml-ms/src/main/resources/static/` (bundled into the JAR — rebuild required)
- `/app/static/` inside the Docker container (no rebuild — mount a volume)

The backend serves static files from both `classpath:/static/` and `file:/app/static/`.

---

## Image pipeline

Original images live in `nml-ui/src/assets/` and are the source of truth (committed).
Derivatives are generated at build time by `scripts/optimize-images.mjs` (Node + sharp, a dev
dependency) into `src/assets/_opt/` — gitignored, never committed, fully regenerable:

- two WebP variants per raster image (320 px and 640 px wide, quality 80, no upscaling);
- `maps/` is excluded: the board map is displayed full width and its PNG is already smaller
  than the full-resolution WebP;
- `.image-pipeline.json` (gitignored) stores the source SHA-1 and encoder versions, so unchanged
  images are skipped and any encoder/`PIPELINE_VERSION` change forces a full regeneration;
- orphaned derivatives (renamed/removed sources) are deleted.

`npm start` and `npm run build` run it automatically via `prestart`/`prebuild`. Manual use:

```bash
cd nml-ui
npm run optimize:images                 # generate missing/stale derivatives
npm run optimize:images -- --dry-run    # report what would be generated, write nothing
npm run optimize:images -- --force      # regenerate everything
npm run optimize:images -- --verbose    # log each generated file
```

Components reference derivatives through `optimizedImage()` (`src/app/core/optimized-image.ts`),
which rewrites `assets/...` to `/assets/_opt/....320.webp` and builds the `srcset`. New or updated
images only require committing the original; run `npm run optimize:images` (or restart `ng serve`)
to see them while the dev server is running.

### Shop thumbnails

Shop cards (`.shop-tile` in `boutique.component.scss`) are horizontal: a square 160×160 px frame
(`.tile-thumb`) on the left, name/price/description/tags/actions on the right. The frame is plain
white in both themes — the illustrations are drawn on white — and carries a map-style vignette
(accent corner brackets + faint scanlines) as `::before`/`::after`. The image uses `object-fit:
contain` on a `width/height: 100%` img, so it is never cropped; a source that is not square shows that
white as bands around it. Export PNGs on a ~1:1 canvas with the illustration centred and at least
640 px wide — derivatives stop at 640 px, and narrower sources are upscaled by the browser. File names
come from `slugify(equipment.name)` (first column of the race CSV), looked up in
`assets/shop/equipment/<race>/` first, then in the shared folder; unit and vehicle portraits use the
same square framing (`assets/<player>/units/<type>/<class>.png`, `assets/shop/vehicles/*.png`).

### Caching

`StaticResourceCacheConfig` sets the cache policy for the two image trees:

- `/assets/**` (stable derivative URLs): `Cache-Control: no-cache` — the browser revalidates with
  `Last-Modified`, so an updated image is never served stale;
- `/boards/**` (admin uploads, versioned by UUID): `public, max-age=31536000, immutable`.

If `/assets/**` traffic ever becomes significant, fingerprint the derivative filenames (content
hash) and switch that tree to `immutable` too.

### Board uploads

`POST /api/admin/boards/assets` accepts PNG and JPEG, validated by magic bytes (the declared
`Content-Type` and the original filename are ignored), up to 10 MB per file. SVG overlays keep
their own validation and CSP sandbox.

---

## CI/CD

GitHub Actions workflows live in `.github/workflows/`.

### `ci.yml` — Tests & Lint

Runs on every pull request targeting `master`, on demand (`workflow_dispatch`) and as the first job of `cd.yml`:

- Backend: `./mvnw -B clean verify`
- Frontend: `npm run lint` + `npm test -- --ci --coverage` + `npm run build`

### `cd.yml` — Build & Push Docker Image

Runs on pushes to `master` and version tags (`v*`):

1. Runs `ci.yml`; nothing is published if a test, the lint or the build fails
1. Builds a `linux/amd64` Docker image
2. Pushes to `ghcr.io/nursek/nmlonline`
3. Tags: `latest`, short commit SHA, and semver tags for releases

No manual release steps are required; merging to `master` automatically publishes a new `latest` image.

---

## CORS

Allowed origins are configured in `CorsConfig.java`. Defaults:

| Origin | Environment |
|--------|-------------|
| `http://localhost:5174` | Vite dev |
| `http://localhost:5173` | Vite dev |
| `http://localhost:3000` | Generic dev |
| `http://localhost:4200` | Angular CLI |
| `https://nml.lurio.fr` | Production |

Add more via `APP_CORS_ALLOWED_ORIGINS`:

```bash
# Single
APP_CORS_ALLOWED_ORIGINS=https://nml.example.com

# Multiple (comma-separated)
APP_CORS_ALLOWED_ORIGINS=https://nml.example.com,https://admin.example.com
```

> **Note:** The insecure `http://nml.lurio.fr` origin was removed. All production origins must be HTTPS.

---

## Authentication Flow

```
┌─────────┐  POST /api/login         ┌─────────┐
│ Browser │ ────────────────────────► │ Backend  │
│         │ ◄─────────────────────── │          │
│         │  { accessToken, id,     │          │
│         │    name, role }          │          │
│         │  Set-Cookie: refresh_token (HttpOnly, Secure, SameSite=Strict)
└─────────┘                          └─────────┘

┌─────────┐  POST /api/auth/refresh  ┌─────────┐
│ Browser │ ────────────────────────► │ Backend  │
│ (cookie  │ ◄─────────────────────── │          │
│  sent    │  { valid, token, id,    │          │
│  auto)   │    name, role }         │          │
│         │  Set-Cookie: refresh_token (rotated)
└─────────┘                          └─────────┘
```

- **Access token**: stored in `sessionStorage`, sent as `Authorization: Bearer <token>`
- **Refresh token**: stored as `HttpOnly` cookie, sent automatically by the browser
- **SessionStorage**: cleared on tab close (more secure than `localStorage` against XSS)
- **Rate limiting**: login and refresh endpoints are rate-limited (5 attempts / 1 minute block)

---

## API Endpoints

Every endpoint below except `/api/login`, `/api/register`, `/api/auth/*` and `/api/instances` is scoped to one game with the `X-Board-Id` header (see [Multi-instance](#multi-instance)). When the database holds a single board the header may be omitted.

| Method | URL | Auth | Description |
|--------|-----|------|-------------|
| POST | `/api/register` | Public | Create an account (invitation code required in prod) |
| GET | `/api/auth/registration-mode` | Public | Registration availability and invitation requirement |
| POST | `/api/login` | Public | Login (returns JWT + sets refresh cookie) |
| POST | `/api/auth/refresh` | Cookie | Refresh access token |
| POST | `/api/auth/logout` | Cookie | Logout (clears refresh token) |
| GET | `/api/players?page=0&size=20` | Bearer | List players (paginated) |
| GET | `/api/players/{name}` | Bearer | Get player by name |
| POST | `/api/players/equipment/buy` | Bearer | Buy equipment (atomic) |
| POST | `/api/players/resources/{id}/sell` | Bearer | Sell a resource |
| POST | `/api/players/resources/sell-batch` | Bearer | Sell multiple resources (atomic) |
| GET | `/api/players/actions` | Bearer | List the player's actions for the current turn |
| GET | `/api/battle-reports` | Bearer | Combat reports of the authenticated player |
| POST | `/api/players/actions/{id}/undo` | Bearer | Undo this action and all later ones (current turn, LIFO) |
| POST | `/api/players/actions/undo-all` | Bearer | Undo all current-turn actions |
| GET | `/api/turn/status` | Bearer+Scope | Current turn, automatic-resolution state and end-turn progress |
| POST | `/api/turn/end` | Bearer+Scope | Mark the player's turn finished (triggers automatic resolution once all living humans are done) |
| GET | `/api/instances` | Bearer | Parties of the account (id, turn, role, participant) |
| GET | `/api/boards` | Bearer+Scope | Current board (map payload) |
| GET | `/api/equipment?page=0&size=100` | Public | List equipment (paginated) |
| POST | `/api/vehicles/buy-batch` | Bearer | Buy vehicles (atomic batch) |
| GET | `/api/characters/player/{playerId}` | Bearer+Owner | Get player's character |
| GET | `/api/buildings/headquarters/{playerId}` | Bearer+Owner | Get player's HQ |
| POST | `/api/buildings/{id}/move` | Bearer+Owner | Move building to another sector |
| GET | `/api/admin/players?page=0&size=20` | Admin | List all players (paginated) |
| POST | `/api/admin/players/import` | Admin | Import player from JSON |
| PUT | `/api/admin/players/{id}/kind` | Admin | Switch a player between human and computer during preparation |
| PUT | `/api/admin/board/auto-resolve` | Admin | Enable or disable automatic turn resolution during preparation |
| GET | `/api/game/podium` | Bearer+Scope | Final podium (champion, places, kills/assists) |
| GET | `/api/game/gazette` | Bearer+Scope | Published gazette issues |
| GET | `/api/game/gazette/{turn}` | Bearer+Scope | Published issue (404 for a draft) |
| PUT | `/api/admin/game/winner` | Admin | Designate the posthumous champion |
| GET | `/api/admin/game/gazette` | Admin | Draft and published issues |
| GET | `/api/admin/game/gazette/{turn}` | Admin | Draft/issue with admin notes |
| PUT | `/api/admin/game/gazette/{turn}` | Admin | Save or correct an issue |
| POST | `/api/admin/game/gazette/{turn}/publish` | Admin | Publish (at least one complete front-page article) |
| DELETE | `/api/admin/game/gazette/{turn}` | Admin | Delete a draft (409 if published) |
| GET | `/actuator/health` | Public | Health check |

### Multi-instance

A board is a game. Accounts are global (`credentials`), participations are per game
(`players.board_id`, unique per `(board_id, name)` and `(board_id, user_id)`). After login the SPA
loads `GET /api/instances`, the user picks a game, and the client sends `X-Board-Id` on every
request. The picker is skipped when the account plays exactly one game (`participant`), even if
the platform holds more. Orders, alliances, battle reports, statistics, exchange offers and admin
audit rows all carry their `board_id`.

There are two admin levels: the platform `ADMIN` role (`credentials.role`, creates deletes and
imports games, manages the equipment catalogue) and per-game game masters
(`board_admins` table → `ROLE_INSTANCE_ADMIN`, granted per request only, never in the token).

### Game setup (turn 0)

A new board starts at `current_turn = 0` (preparation). The platform admin creates it from a
bundled preset or a `board.json`, creates ready-to-use players (100 unclassified units, a
character, the three buildings and starting money), assigns 1–3 starting sectors from the preset
spots, links accounts and names game masters. Players and game masters are distinct: a linked
player cannot be nominated MJ, and a MJ account cannot be linked to a player. The platform admin
is never stored as a MJ; with no MJ nominated, the platform admin manages the game. The admin then
starts the game (`POST /api/admin/board/start`), which sets `started_at` and moves the board to
turn 1.

Demo data (`app.import-demo-data=true`, the dev/test default) does not wait for an admin: the
bundled boards are imported with their fixtures and accounts, then started at boot through the
same `startGame` routine, so they are already at turn 1 and never stay in preparation.

During turn 0, only the setup actions, alliances and sector notes are open:
purchases, orders, movement, harvest, exchanges and normal unit deployment are rejected by
`PreparationPhaseFilter`. Players place their character, buildings and units themselves through
the preparation endpoints; an element left unplaced at start falls back to the player's first
sector, and remaining units are classified `LEGER` and join the HQ reserve. Accounts can only be
linked, and starting sectors changed, while the board is still in preparation. A sector holding
placed elements cannot be removed until placement is reset, changing starting sectors clears the
player's ready flag, and a player may temporarily have no sector while adjusting but needs at
least one to start. Exchange offers
also stay closed until turn 2.

Ready-to-use players are created by `POST /api/admin/players/template`; accounts are linked with
`PUT /api/admin/players/{id}/account` (platform `ADMIN` only). Registration is invitation-only in
production: set `REGISTRATION_INVITE_CODE`; when it is empty, `POST /api/register` is closed and
the admin creates accounts through the player import.

### Computer players and automatic turns

A player can be created or switched to `COMPUTER` during preparation (template `kind`, or the
player list in `/admin/partie`). Computer players have no account (`user_id` stays null); linking
one is refused, and `startGame` only requires an account for human players. At game start the
server prepares each computer player's character, buildings and starting units, then plays its
turn before resolution: it buys available units and equipment, equips automatically, garrisons
its sectors (more when threatened or holding the HQ), expands into neutral neighbours and
attacks adjacent enemy sectors with spare units. Each computer turn is one transaction and is
idempotent per turn; vehicles, snipers, alliances and exchanges are out of scope.

In a game with automatic resolution (`Board.autoResolve`, checkbox when creating a game and
toggle in `/admin/partie`), each human marks their turn finished from the top bar
(`POST /api/turn/end`). Once all living humans are done, the server plays the computer players,
then runs the whole resolution loop (hops, battles, eliminations, captures, finalize) and
advances the turn under `TurnLock`; if no living human remains, computer-only turns keep
resolving automatically until the game ends or a human can play again. The game master can still
take over from the resolution page. `TurnEndedFilter` refuses player mutations after their turn
is finished until the next turn. The `arcs-1v1` preset ("Carte 6 Joueurs (1v1)") uses the
six-player map with two opposite starting spots and pre-checks automatic resolution.

### Combat logs

Every resolved battle is also written to `logs/combat.log` (daily rotation, 30 days kept) by the
`Battle` and `CombatService` loggers. Override the directory with `LOG_DIR`; in Docker, mount a
volume (`-v nml-logs:/app/logs`) to persist it. Players see the summarized result in the
**Rapports** page (`GET /api/battle-reports`); the full step-by-step log stays admin-only and is
kept for the current resolution session.

### Game end, podium and the Brigade des Morts

The BETA format is six players, each for themselves; temporary alliances are allowed but there
is no alliance victory and no secret objective. A player is eliminated when their headquarters is
captured or their main character is killed. The game ends when only one player remains: the
survivor is the champion; with no survivor, the last eliminated player is the posthumous champion
and the game master may designate another eliminated player. The podium (`GET /api/game/podium`)
lists every player in reverse elimination order, with kills, assists, cause
(`MAIN_CHARACTER_KILLED` is definitive, `HEADQUARTERS_CAPTURED` is a defeat that can return in
lore) and the final duel. If the last two players are allied, the alliance breaks automatically
on the following turn; no new alliance can be formed with two players left.

After every turn with at least one elimination the backend creates a **Brigade des Morts**
draft: a persisted masthead (journal name, volume, issue, Europe/Paris date, uniformly drawn
weather and fake URL slug), pre-filled front-page slots and admin-only editor notes (eliminations,
battles, captures, announcements, players, outcome). The game master writes the articles in
`/admin/journal`, previews them, and publishes; players read published issues in `/journal` and
`/journal/:turn`. Drafts and editor notes are never public. The masthead is frozen once the draft
is created; a published issue can be corrected without changing its publication date.

---

## Testing

### Backend

```bash
cd nml-ms

# All backend tests on embedded PostgreSQL + Flyway (no install, no Docker) — ~5 min
./mvnw clean test

# Fast iteration while developing
./mvnw test -Dtest=BattleTest        # pure unit class, ~4 s
./mvnw test -Dtest=UnitServiceTest   # one integration class, ~18 s

# Package without tests
./mvnw package -DskipTests

# Full verification (compile + test + package)
./mvnw verify
```

The full suite runs on the embedded PostgreSQL in a few minutes, locally and in CI alike. That cost
buys detection before the push: a migration forgotten behind a new entity field fails `mvn test`
here rather than in CI after the push, or worse, at the next production boot. The ~14 s PostgreSQL
startup is paid once per JVM, so extra tests on an existing Spring context are nearly free.

Tests that mutate the demo fixtures extend `DemoDatabaseReset` (in-context truncate + reimport,
~2.5 s) instead of `@DirtiesContext` (~8 s per context rebuild); `@DirtiesContext(AFTER_CLASS)` on
those classes isolates the next class.

The suite mixes unit tests (domain models, game-logic services with mocked repositories) and integration tests (Spring context, security ownership). Game rules are pinned as characterization tests: economy (purchases, sale multipliers), units (experience thresholds, injury, equipment formulas), buildings (cooldowns, capture, vampirisation), vehicles (pilot rules, balance table), combat (deterministic phases, no-evasion scenarios) and player stats formulas. Behavior suspected to be buggy is pinned with a characterization test rather than fixed. The end-game flows are covered too: elimination order and snapshots, podium and posthumous champion, final alliance break, gazette masthead/draft/publication and the read-only game-over filter.

### Frontend

```bash
cd nml-ui

# Unit tests (Jest)
npm test

# Lint
npm run lint

# Format
npm run format

# Production build
npx ng build
```

Jest unit tests on services, guards, pages and the podium/gazette components (NgRx was removed in
favor of signal-based services).

---

## Project Structure

### Backend (`nml-ms/`)

```
src/main/java/com/mg/nmlonline/
├── api/
│   ├── controller/       # REST controllers
│   └── dto/              # Data transfer objects
├── config/
│   ├── *Filter           # Board scope, game over, preparation phase, rate limit
│   ├── SecurityConfig     # JWT filter, CORS, method security
│   ├── CorsConfig        # Allowed origins
│   ├── GlobalExceptionHandler  # RFC 7807 ProblemDetail
│   ├── JwtSecretValidator    # Fail-fast secret validation
│   └── DevDataInitializer    # Seed data for dev profile
├── domain/
│   ├── model/
│   │   ├── battle/       # Combat engine (seedable RNG)
│   │   ├── board/        # Board & sectors
│   │   ├── building/     # Buildings (HQ, Weapon Cache)
│   │   ├── equipment/    # Equipment & stacks
│   │   ├── movement/     # Movement service
│   │   ├── player/       # Player, resources, stats
│   │   ├── press/        # Elimination events and gazette issues
│   │   ├── resource/     # Resource types
│   │   ├── sector/       # Sector model
│   │   ├── unit/         # Units, characters, combat entities
│   │   ├── user/         # User, auth
│   │   └── vehicle/      # Vehicles
│   └── service/          # Business logic services
├── infrastructure/
│   └── repository/       # Spring Data JPA repositories
├── mapper/               # DTO ↔ entity mappers
└── NmlOnlineApplication.java
```

### Frontend (`nml-ui/`)

```
src/app/
├── pages/
│   ├── login/            # Login form (NonNullableFormBuilder, signals)
│   ├── accueil/          # Home: global stats, announcements, rankings/podium
│   ├── podium/           # Final podium, champion adjustment
│   ├── journal/          # Public gazette archive and issue
│   ├── admin-journal/    # Game master gazette list and editor
│   ├── carte/            # Interactive SVG map (afterNextRender, signals)
│   ├── joueur/           # Player profile + units
│   ├── boutique/         # Equipment & vehicle shop (takeUntilDestroyed)
│   ├── admin/            # Admin panel (effects, MatDialog confirm)
│   ├── regles/           # Game rules (static)
│   └── not-found/        # 404 page
├── components/
│   └── navbar/           # Navigation bar (effect, signals)
├── shared/
│   ├── confirm-dialog/   # Material confirm dialog
│   ├── gazette/          # Newspaper template and helpers
│   ├── player-photo/     # Portrait with archive fallback
│   └── purchase-success-dialog/  # Purchase feedback
├── services/
│   ├── api.service.ts          # Centralized HTTP calls
│   ├── auth.service.ts         # Auth state (signals)
│   ├── player.service.ts       # Player state (signals)
│   ├── shop.service.ts         # Shop catalogs (httpResource) + cart state
│   ├── admin.service.ts        # Admin state (httpResource)
│   ├── auth.interceptor.ts     # JWT refresh interceptor
│   ├── token.service.ts        # JWT token management (sessionStorage)
│   └── cart-storage.service.ts # Cart validation & sessionStorage
├── guards/
│   ├── auth.guard.ts     # Requires authentication
│   └── admin.guard.ts    # Requires admin role
├── models/               # Feature-split TypeScript interfaces
└── core/
    ├── constants.ts            # Timeouts, SnackBar durations, etc.
    └── http-error.interceptor.ts  # Timeout & retry
```

---

## Security Notes

The full security model, deployment checklist and reporting address are in [SECURITY.md](SECURITY.md); the system design is in [ARCHITECTURE.md](ARCHITECTURE.md).

- **Passwords** are hashed with BCrypt + pepper (`JWT_PEPPER` must be the same across restarts)
- **JWT access tokens** expire after 10 minutes, stored in `sessionStorage`
- **Refresh tokens** are HttpOnly cookies rotated on each use, with a grace period for duplicate requests
- **CORS** is centralized in `CorsConfig` — no `@CrossOrigin` annotations on controllers
- **Ownership checks**: `GameCharacterController` and `BuildingController` verify the authenticated user owns the requested `playerId`
- **Admin endpoints** (`/api/admin/**`) require `ADMIN` or the per-game `INSTANCE_ADMIN`; platform actions require `ADMIN`
- **Rate limiting**: login/register 5 attempts per IP (1 min block); authenticated mutations capped at 120/min per user
- **JWT secret validation**: App fails to start if `JWT_SECRET` < 32 chars, `JWT_PEPPER` < 16 chars, or either uses a value published in this repository's history
- **No H2 console** in any profile (removed from dev and test)

---

## IDE Setup

### IntelliJ IDEA

1. Install the **Lombok** plugin (`Settings → Plugins`)
2. Enable annotation processing: `Settings → Build → Compiler → Annotation Processors → Enable`
3. Set project SDK to JDK 25
4. Set file encoding to UTF-8: `Settings → Editor → File Encodings → UTF-8`
5. Backend formatting: 4-space indent, UTF-8

### VS Code (frontend)

1. Install extensions: `angular.ng-template`, `dbaeumer.vscode-eslint`, `esbenp.prettier-vscode`, `editorconfig.editorconfig`
2. The project includes `.editorconfig` and `eslint.config.mjs`
3. Format on save is recommended

```bash
cd nml-ui
npm run format   # format all files
npm run lint      # check for errors
```

---

## Common Issues

### App won't start: "jwt.secret must be at least 32 characters"

Set the `JWT_SECRET` and `JWT_PEPPER` environment variables (see [Environment Variables](#environment-variables-reference)).

### Frontend can't reach backend

Make sure the backend is running on `localhost:8080`. The Angular dev server proxies `/api` requests via `angular.json` configuration.

### Login doesn't work over HTTP

Set `APP_COOKIE_SECURE=false` when running locally without HTTPS:

```bash
export APP_COOKIE_SECURE=false
```

### Dev accounts not created

You must activate the `dev` profile:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

### Password hashes don't match after changing pepper

The pepper is used in both `encodePassword` and `checkPassword`. If you change `JWT_PEPPER`, all existing password hashes become invalid. Users must re-register.

---

## License

This project is private and proprietary. All rights reserved.
