# Likers AMS

Likers Software Solutions Attendance Management System. Phases 3–9 cover authentication, Admin employee account management, schedules, holidays, single-session attendance, breaks, task management/timers, dashboards, and attendance history.

## Requirements

- Java 21 and Maven 3.9+
- Node.js 24+ and npm
- MySQL 8.0.16+ and MySQL Workbench

The current development environment has Java 21, Maven 3.9, Node 24, and npm installed. MySQL client/server availability has not been verified; the `mysql` command is not installed.

## Database setup

Database administration is manual in MySQL Workbench. Do not run these draft scripts against an existing or production database. Review and approve the schema and confirm the server version first. The scripts use enforced MySQL `CHECK` constraints and target MySQL 8.0.16 or later.

For a new development database, create/select `likers_ams` manually in Workbench, then, after schema approval, run:

1. `database\create_tables.sql`
2. `database\indexes.sql`

The full-schema scripts do not create or drop a database, seed data, or execute automatically. `database\phase5_schedule_grace_period.sql` is an optional manual one-time adjustment for an earlier draft install; inspect the target first and execute its `ALTER TABLE` only if the column is absent and approved. Verify tables, foreign keys, unique constraints, and indexes in Workbench. No schema has been installed by this project.

## Backend

Configure local environment variables in PowerShell; do not put credentials in source files:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/likers_ams?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "<your local MySQL password>"
$env:AMS_COMPANY_TIME_ZONE = "<management-approved IANA timezone>"
```

`backend\src\main\resources\application.properties` defaults to the local URL and `root` username shown above. `DB_PASSWORD` and `AMS_COMPANY_TIME_ZONE` have no defaults. Clock In, current-workday status/duplicate Clock Out lookup, and schedule-assignment closure require a valid management-approved IANA timezone; those paths return `503` until configured. An already-active session can still be displayed and clocked out using its persisted timezone. The application does not assume `Asia/Kolkata`.

```powershell
cd backend
mvn test
mvn spring-boot:run
```

Hibernate is configured with `ddl-auto=validate`; SQL initialization is disabled. The application cannot start successfully until the approved schema is installed and the connection variables point to it. Do not change validation to `create`, `create-drop`, or `update`.

### One-time Admin bootstrap

The bootstrap runner is disabled by default and refuses to create an Admin if one already exists. Run it only after the approved schema has been installed and verified. Provide the initial account details and temporary password through environment variables; never place the password in source control or command history:

```powershell
$env:AMS_BOOTSTRAP_ADMIN_LOGIN_ID = "admin"
$env:AMS_BOOTSTRAP_ADMIN_EMPLOYEE_CODE = "ADMIN-001"
$env:AMS_BOOTSTRAP_ADMIN_EMAIL = "admin@example.com"
$env:AMS_BOOTSTRAP_ADMIN_FIRST_NAME = "System"
$env:AMS_BOOTSTRAP_ADMIN_LAST_NAME = "Administrator"
$bootstrapPassword = Read-Host "Temporary Admin password (at least 12 characters)" -AsSecureString
$passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($bootstrapPassword)
try {
    $env:AMS_BOOTSTRAP_ADMIN_TEMPORARY_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer)
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer)
}

mvn spring-boot:run "-Dspring-boot.run.arguments=--spring.main.web-application-type=none,--ams.bootstrap.admin.enabled=true"

Remove-Item Env:AMS_BOOTSTRAP_ADMIN_LOGIN_ID, Env:AMS_BOOTSTRAP_ADMIN_EMPLOYEE_CODE, Env:AMS_BOOTSTRAP_ADMIN_EMAIL, Env:AMS_BOOTSTRAP_ADMIN_FIRST_NAME, Env:AMS_BOOTSTRAP_ADMIN_LAST_NAME, Env:AMS_BOOTSTRAP_ADMIN_TEMPORARY_PASSWORD
$bootstrapPassword.Dispose()
```

The command uses a MySQL advisory lock to prevent concurrent bootstrap attempts, hashes the temporary password with BCrypt, and requires a password change at first sign-in. It does not create or alter tables. See [API_DOCUMENTATION.md](API_DOCUMENTATION.md) for the authentication endpoints and CSRF/session flow.

Set `AMS_SESSION_COOKIE_SECURE=true` when serving the application over HTTPS outside local HTTP development.
Admin-created employees receive an initial temporary password entered by an Admin and must change it at first sign-in. Use a secure channel to deliver that password; do not put it in tickets, source control, or logs. Employee API details are in [API_DOCUMENTATION.md](API_DOCUMENTATION.md).

## Frontend

```powershell
cd frontend
npm ci
npm run dev
npm run lint
npm test
npm run build
```

Vite runs on its default development port and proxies `/api` to `http://localhost:8080` by default. Override the proxy target with `AMS_BACKEND_URL`. The API client base URL is configurable with `VITE_API_BASE_URL` (see `frontend\.env.example`). Employee attendance, tasks/timers, hours/history, and Admin team attendance summaries are connected to their authorized APIs. Leave, attendance review/corrections, reports, notifications, and settings remain in progress.

## Current status

Phases 3–9 implement server-session authentication, password changes/lockout, Admin employee-account CRUD, schedules/holidays, single-session attendance, multiple breaks, task assignments/timers, employee dashboards/history, and Admin team-state/review summaries. `docs\IMPLEMENTATION_PROGRESS.md` tracks active phase status. Phases 10–17 remain unimplemented or in progress, including Admin-controlled leave, attendance review/corrections, policy-dependent absence/LOP, reports, notifications, audit search/settings, and full frontend integration. Employee self-service leave requests, payroll calculations, and automatic database migration are excluded. Database validation requires an approved schema manually installed in MySQL Workbench and has not been performed.

No Docker, Docker Compose, Flyway, Liquibase, automatic schema updates, or database reset scripts are used.
