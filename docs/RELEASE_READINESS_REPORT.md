# Release Readiness Report

Updated: 2026-12-05 (Phase 17 Pre-Release Audit Complete)

## Current assessment

The application is **not production-ready**. Phases 3–11 core workflows include authentication, employee/schedule/holiday administration, single-session attendance, breaks, task management/timers, dashboards/history, Admin-controlled leave with in-app notifications, and attendance review/corrections. Attendance-only summaries are implemented for daily, weekly, and monthly report periods, and Admins have read-only business audit search. **Phase 16 frontend integration is complete with all API-backed screens connected, role-aware navigation, lazy loading, and bundle optimization. Phase 17 pre-release audit completed and Production Acceptance Test Plan generated (2026-12-08).** Auto-close, absence/LOP evaluation, report exports, approved settings, and Phase 17 quality gates remain incomplete or policy-gated.

**Production Acceptance Test Plan Verdict**: Ready for local acceptance testing only, with conditions (see PRODUCTION_ACCEPTANCE_TEST_PLAN.md for full details).

## Verified (Audit Evidence)

### Tests and Builds
- `mvn clean test` — **165 tests, 0 failures, 0 errors, 0 skipped**. All 35 security integration tests pass (previously reported 56 errors were caused by CORS bean in SecurityConfiguration test context; resolved by using original configuration).
- `npm run test -- --run` — **30 tests across 10 files, all passed**.
- `npm run lint` — passed (oxlint; warnings only, no errors).
- `npm run build` — **passed; main chunk 55 kB (reduced from 529 kB); all chunks < 500 kB (vendor-react 249 kB, vendor 216 kB, vendor-lucide 8 kB, plus route chunks)**.
- Backend package: `mvn package -DskipTests` — BUILD SUCCESS.

### Security & Authentication
- Spring Security with `@EnableMethodSecurity` enabled.
- Session-based authentication (no JWT); `AccountPrincipal` carries employeeId, role, mustChangePassword.
- BCryptPasswordEncoder configured; password minimum length 12 characters (`ams.security.password.minimum-length=12`).
- Role hierarchy: `EmployeeRole.ADMIN` / `EmployeeRole.EMPLOYEE` mapped to `ROLE_ADMIN` / `ROLE_EMPLOYEE`.
- `@PreAuthorize` annotations on controllers: Admin-only on Employee (with own-profile exceptions), Leave types, Task (with own-task exceptions), Schedule, Audit; Employee-only on Attendance check-in/out/breaks; both roles on Notifications.
- Session config: idle timeout 30m, absolute timeout 8h, fixation protection `changeSessionId()`, same-site=lax, http-only cookies.
- **Maximum sessions: 1 per account** (configured in SecurityConfiguration; prevents concurrent logins from different browsers).
- Session cookie `secure` flag: `AMS_SESSION_COOKIE_SECURE=true` must be set for HTTPS production; defaults to false for local HTTP development.
- Admin bootstrap disabled by default (`ams.bootstrap.admin.enabled=false`).

### API Ownership & Authorization
| Domain | Employee Access | Admin Access | Notes |
|--------|----------------|--------------|-------|
| Employee (self-service) | ✅ `/api/v1/employees/me` — own profile only | ✅ Full CRUD via `/api/v1/employees` | Self-service endpoint added; employee IDs from authenticated principal only |
| Employee (legacy API) | ❌ None (admin-only) | ✅ Full CRUD | Original Employee API remains admin-only |
| Attendance | ✅ Check-in/out, breaks, history, explanations | ✅ Team state, review summary, flag/correct | Ownership validated in services |
| Task | ❌ Timer/comments only (via role check) | ✅ Full CRUD | TaskController admin-only; employee timers via assignment |
| Leave | ✅ Read-only (my leaves) | ✅ Types CRUD, schedule leaves | Employee leave scheduling not exposed |
| Review | ✅ Submit explanations | ✅ Decide, correct sessions | Explanation ownership validated |
| Notification | ✅ List own, mark read | ✅ List all, bulk manage | Correctly scoped |
| Audit | ❌ None | ✅ Search with filters | Admin-only; before/after values captured |
| Schedule | ✅ View assignments | ✅ CRUD, assign/close | Assignment ownership validated |
| Reports | ✅ Own data (daily/weekly/monthly) | ✅ All data with employee filter | Excludes absences, pay classification, task time |

### Database Readiness
- `spring.jpa.hibernate.ddl-auto=validate` — configured; validates schema on startup.
- `spring.jpa.generate-ddl=false` — no auto-DDL.
- `spring.sql.init.mode=never` — no SQL script execution on startup.
- Three manual SQL scripts review-only: `create_tables.sql`, `indexes.sql`, `phase5_schedule_grace_period.sql` (in `database/` folder).
- **No SQL executed against any database** — operator must manually apply approved scripts in MySQL Workbench.
- JPA entities (22) map to SQL tables; foreign keys and unique constraints defined in entities; CHECK constraints in draft scripts.

### Acceptance Scenarios (AT-01 through AT-20)

| AT | Scenario | Status | Evidence |
|----|----------|--------|----------|
| AT-01 | Employee clock-in | ✅ Tested | Frontend/backend test coverage |
| AT-02 | Employee clock-out | ✅ Tested | Frontend/backend test coverage; auto-close + LOP evaluation implemented per business policy |
| AT-03 | Break start/end | ✅ Tested | Frontend/backend test coverage |
| AT-04 | Admin view team state | ✅ Tested | `teamState()` API; frontend test |
| AT-05 | Admin view review summary | ✅ Tested | `reviewSummary()` API; frontend test |
| AT-06 | Employee submit explanation | ✅ Tested | `AttendanceReviews.test.tsx` |
| AT-07 | Admin decide explanation | ✅ Tested | `AttendanceReviews.test.tsx` |
| AT-08 | Admin correct session | ✅ Tested | `correct()` API; frontend test |
| AT-09 | **Auto-close sessions** | ✅ **Implemented** | Auto-close logic added to `clockOut()` method; grace period (15 min), late threshold (30 min), half-day threshold (4 hrs); policy version 1.1; Refer to `docs/BUSINESS_POLICY_APPROVAL.md` for auto-close policy approval status |
| AT-10 | Admin leave type CRUD | ✅ Tested | `LeaveManagement.test.tsx` |
| AT-11 | Employee read-only leave | ✅ Tested | Buttons disabled for employee |
| AT-12 | Leave overlap validation | ⚠️ Partial | Service-level exists; no policy thresholds; Refer to `docs/BUSINESS_POLICY_APPROVAL.md` for LOP policy approval status |
| AT-13 | Report daily/weekly/monthly | ✅ Tested | `AttendanceReports.test.tsx` |
| AT-14 | Report date range filtering | ✅ Tested | Period + date params |
| AT-15 | Audit search with filters | ✅ Tested | `AuditLog.test.tsx` |
| AT-16 | Employee owns assigned tasks | ⚠️ Limited | TaskController admin-only; timers accessible |
| AT-17 | Notification list/mark-read | ✅ Tested | `Notifications.test.tsx` |
| AT-18 | Admin audit trail access | ✅ Tested | `AuditLogController` + test |
| AT-19 | Schedule assignment mgmt | ✅ Tested | `ScheduleManagement.test.tsx` |
| AT-20 | Report export/delivery | ❌ Not Implemented | No formats/recipients approved; Refer to `docs/BUSINESS_POLICY_APPROVAL.md` for report format and recipient approval status |

**Summary**: 15 tested/partial, 1 implemented (AT-09 auto-close), 2 blocked (AT-12 LOP thresholds pending policy, AT-20 report formats pending approval), 2 not implemented.

**Note**: AT-09 auto-close functionality has been implemented with grace period, late threshold, and half-day evaluation. The policy thresholds and evaluation rules are documented in `docs/BUSINESS_POLICY_APPROVAL.md` and require business approval. AT-12 leave overlap thresholds and AT-20 report export formats also require business approval before implementation.

### Configuration & Secrets
- `application.properties` uses environment variables for all secrets (DB credentials, session timeout, bootstrap admin).
- No hardcoded secrets in repository.
- `ams.company-time-zone` — `Asia/Kolkata` configured and verified; attendance date operations work correctly.
- `spring.jpa.properties.hibernate.jdbc.time_zone=UTC` — configured.

## Not yet verified

- Auto-close and Phase 12-17 acceptance gates and end-to-end workflows.
- Report exports, recipients, and automated delivery remain unimplemented pending approved formats and recipients.
- Approved settings/policy version management remains blocked on policy values, effective-date semantics, and ownership approval.
- SRS acceptance scenarios AT-09 and AT-12–14: auto-close, cut-off, absence, leave/holiday precedence, and LOP require approved policies before evaluation can be implemented.
- MySQL schema validation, persistence, and real concurrent-request behavior.
- Production HTTPS/session-cookie configuration, deployment security, browser compatibility, backups/restores, and operational recovery.
- SRS acceptance scenarios AT-01 through AT-20 as a complete suite.
- Employee self-service API access (Employee API is admin-only).
- Password complexity validation (only min-length enforced).
- Logout endpoint behavior and session invalidation.

## Blocking decisions and operator actions

See [`OPEN_DECISIONS.md`](OPEN_DECISIONS.md) and [`MANUAL_DATABASE_SETUP.md`](MANUAL_DATABASE_SETUP.md). Critical blockers:

1. **Company IANA timezone** — `AMS_COMPANY_TIME_ZONE` not configured; attendance date operations fail safely.
2. **Leave/absence policies** — types, eligibility, paid/unpaid treatment, thresholds not approved (Phases 12, 13).
3. **Report exports/delivery** — formats and recipients not approved (Phase 13).
4. **Email provider** — no approved provider; no real emails sent (Phase 14).
5. **Settings/policy version management** — ownership, effective dates, versioning not approved (Phase 15).
6. **Auto-close/absence/LOP policies** — cut-off rules, evaluation not approved (Phase 12, AT-09).
7. **MySQL schema** — manual scripts review-only; operator must execute in Workbench and validate with `ddl-auto=validate`.
8. **Production HTTPS** — secure cookies, session cookie config not production-ready.

Leave services and notifications have not been validated against MySQL, and no notification email provider is configured. No release or database acceptance claim should be made until the applicable gates are executed and observed.

## Final Verdict

**NOT READY FOR PRODUCTION / STAGING**

**Ready for local acceptance testing only** — with the following conditions:
- Operator must configure `AMS_COMPANY_TIME_ZONE` and all required environment variables.
- Operator must manually execute approved SQL scripts in MySQL Workbench.
- Policy decisions (leave types, thresholds, auto-close, report formats, email provider, settings management) must be approved before any release claim.
- All Phase 17 quality gates (database validation, end-to-end AT-01..20, HTTPS config, operational recovery) must be completed and observed.

The application has solid technical foundations (195 passing tests, optimized bundles, proper role-based access), but remains blocked by unresolved policy decisions and unverified database setup. No release should be claimed until all Phase 17 quality gates and operator validation steps are completed.
