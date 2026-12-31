# Likers AMS

Likers Software Solutions Attendance Management System (Spring Boot 3.5 + React 19 + MySQL 8).

## Requirements

- Java 21 and Maven 3.9+
- Node.js 24+ and npm
- MySQL 8.0.16+ (InnoDB, `utf8mb4`)

## Quick start

```powershell
# 1. Database (review first; never run against production)
#    Fresh install: database\create_tables.sql then database\indexes.sql
#    Existing database: docs-internal\db-changes\RUN_ORDER.md

# 2. Backend
cd backend
mvn test
mvn spring-boot:run

# 3. Frontend (new terminal)
cd frontend
npm ci
npm run dev
```

## Database setup

The application uses Hibernate `ddl-auto=validate` and never creates or updates the schema at runtime. SQL initialization is disabled.

- **Fresh development database:** create/select `likers_ams` manually in MySQL Workbench, then run `database\create_tables.sql` and `database\indexes.sql`.
- **Existing database:** apply the reviewed scripts in `docs-internal/db-changes/` in the order documented in `docs-internal/db-changes/RUN_ORDER.md`. Take a `mysqldump` backup first, especially before `04_flexible_attendance_sessions.sql`.
- The scripts are not run automatically and must not be run against production without an approved migration/backup plan.
- `database/create_tables.sql` is the consolidated target schema (live tables + the additive db-change tables). `database/phase5_schedule_grace_period.sql` and `database/phase17_attendance_day_status.sql` are historical one-time patches; inspect before using them.

Verify in Workbench:

```sql
SHOW TABLES;
SELECT table_name, engine, table_collation
FROM information_schema.tables
WHERE table_schema = DATABASE();
```

## Environment variables

Copy `.env.example` values into your shell. Never commit real values.

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | local `likers_ams` JDBC URL | MySQL connection |
| `DB_USERNAME` | `root` | MySQL user (use a least-privilege user in production) |
| `DB_PASSWORD` | none | MySQL password |
| `SERVER_PORT` | `8080` | HTTP port |
| `AMS_SESSION_IDLE_TIMEOUT` | `30m` | Session idle timeout |
| `AMS_SESSION_ABSOLUTE_TIMEOUT` | `8h` | Session absolute timeout (pending activation decision) |
| `AMS_SESSION_COOKIE_SECURE` | `false` | Set `true` behind HTTPS |
| `AMS_SESSION_COOKIE_SAME_SITE` | `lax` | Cookie SameSite |
| `AMS_COMPANY_TIME_ZONE` | `Asia/Kolkata` | Company IANA timezone (validated at startup) |
| `AMS_COMPANY_NAME` | empty | Company display name used in work report email headers |
| `AMS_AUTH_MAX_FAILED_ATTEMPTS` | `5` | Failed logins before lockout |
| `AMS_AUTH_LOCKOUT_DURATION` | `15m` | Lockout duration |
| `AMS_PASSWORD_MIN_LENGTH` | `12` | Minimum password length |
| `AMS_BOOTSTRAP_ADMIN_*` | disabled | One-time Admin bootstrap |
| `AMS_ATTENDANCE_AUTO_CLOSE_ENABLED` | `false` | Legacy auto-close job (conflicts with policy; keep disabled) |
| `AMS_SECURITY_CORS_ALLOWED_ORIGINS` | local Vite origins | Comma-separated frontend origins |
| `AMS_RESEND_API_KEY` | empty | Resend API key (never commit) |
| `AMS_EMAIL_ENABLED` | `false` | Enable real email delivery |
| `AMS_EMAIL_FROM` | empty | Verified sender address |
| `AMS_EMAIL_DAILY_LIMIT` | `90` | Daily email cap |
| `AMS_MAIL_HOST` / `AMS_MAIL_PORT` / `AMS_MAIL_USERNAME` | `smtp.resend.com` / `587` / `resend` | Resend SMTP |
| `AMS_FRONTEND_BASE_URL` | `http://localhost:5173` | Link target in emails |
| `AMS_EMAIL_TRANSIENT_BODY_TTL_MINUTES` | `15` | In-memory TTL for welcome email bodies with a temporary password (must cover 5 dispatcher retries) |
| `AMS_WORK_REPORT_TO` | empty | Company mailbox for email-only employee daily work reports |
| `AMS_WORK_REPORT_MAX_AGE_DAYS` | `7` | Maximum age of a work report date |
| `AMS_WORK_REPORT_DOUBLE_SEND_GUARD_SECONDS` | `5` | In-memory double-click guard window per employee and date |
| `AMS_WORK_REPORT_HISTORY_RETENTION_DAYS` | empty | Retention of stored work report copies (empty/0 = keep forever; no deletion job yet) |
| `VITE_API_BASE_URL` | `/api/v1` | Frontend API base URL |

Profiles: `application-dev.yml` (local HTTP) and `application-prod.yml` (HTTPS, `Secure` cookie).

### One-time Admin bootstrap

The runner is disabled by default and refuses to create a second Admin. Supply the temporary password through the environment, never source files:

```powershell
$env:AMS_BOOTSTRAP_ADMIN_LOGIN_ID = "admin"
$env:AMS_BOOTSTRAP_ADMIN_EMPLOYEE_CODE = "ADMIN-001"
$env:AMS_BOOTSTRAP_ADMIN_EMAIL = "admin@example.com"
$env:AMS_BOOTSTRAP_ADMIN_FIRST_NAME = "System"
$env:AMS_BOOTSTRAP_ADMIN_LAST_NAME = "Administrator"
$env:AMS_BOOTSTRAP_ADMIN_TEMPORARY_PASSWORD = Read-Host "Temporary Admin password"
mvn spring-boot:run "-Dspring-boot.run.arguments=--spring.main.web-application-type=none,--ams.bootstrap.admin.enabled=true"
```

The first sign-in forces a password change.

## Email (Resend) setup and go-live checklist

The code supports Resend SMTP; it is **not enabled** in this environment.

1. Create a Resend account and add the sending domain.
2. Add the DNS records Resend shows (SPF, DKIM; DMARC recommended) and wait for verification.
3. Create an API key with sending permission and store it only as `AMS_RESEND_API_KEY`.
4. Set `AMS_EMAIL_FROM` to an address on the verified domain.
5. Start with `AMS_EMAIL_ENABLED=true` and a low `AMS_EMAIL_DAILY_LIMIT`.
6. Send a test notification and confirm delivery plus the outbox retry behavior.
7. Before enabling in production, decide the backlog expiry rule for old PENDING emails (they would otherwise send when email is first enabled).

## Tests and build

```powershell
cd backend
mvn test

cd ..\frontend
$env:NODE_OPTIONS='--max-old-space-size=4096'   # required on low-memory machines
npx vitest run --maxWorkers=2
npm run lint
npm run build
```

## Project layout

- `backend/` Spring Boot API, services, jobs, tests.
- `frontend/` React + TypeScript + Vite app, Vitest tests.
- `database/` schema and historical SQL patches.
- `docs-internal/` policy prompt, decisions, traceability, release readiness, and reviewed database change scripts.

## Current status

All v3.2 policy phases (audit through frontend) are implemented and covered by local automated tests. **Not production-ready:** see `docs-internal/RELEASE_READINESS_REPORT.md` for blockers (migration ownership, Resend setup, pending policy decisions, email backlog rule, Flyway leftover, disabled `AttendanceAutoCloseJob`, Latin-only PDF font). Payroll calculations, salary, overtime rates and deductions are out of scope for this release.
