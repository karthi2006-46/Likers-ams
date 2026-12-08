# Open Decisions and External Blockers

Updated: 2026-12-05 (Phase 17 Pre-Release Audit Complete)

These are decisions the implementation must not infer. The fuller historical register is in [`../OPEN_QUESTIONS.md`](../OPEN_QUESTIONS.md).

## Company Policy (Unresolved — Blocking Release)

- Confirm company IANA timezone; attendance date operations fail safely until configured (`AMS_COMPANY_TIME_ZONE`).
- Confirm working days, weekly-off patterns, shifts, and schedule policy for applicable teams.
- Approve late/early grace, Present/Half Day thresholds, absence evaluation cut-off, and whether auto-close is enabled and when (blocks AT-09, Phase 12).
- Approve break limits/enforcement and whether auto-closing a break is ever allowed.
- Define leave types, eligibility, paid/unpaid treatment, and applicable limits. Leave scheduling remains Admin-controlled (blocks AT-10/11, Phase 10/13).
- Define overtime and absence/Half Day pay treatment; payroll calculation remains excluded.
- Confirm what final attendance status and pay treatment should follow an accepted or rejected employee explanation. The implemented review decision records and closes the review but deliberately leaves policy classification unset.
- Confirm whether overnight shifts and employee groups are in release scope.
- Confirm which report formats and recipients are approved. Payroll-ready export remains excluded until explicitly approved (blocks AT-20, Phase 13).
- Define which application settings are editable, who owns them, their effective-date/version semantics, and how historical policy versions are approved. The implementation must not expose unapproved settings as mutable policy (blocks Phase 15).

## Infrastructure and Data (Unresolved — Blocking Release)

- Confirm whether a target MySQL database already exists, its schema and MySQL version, and whether the reviewed draft schema is approved for the intended environment.
- Operator must create/select the database and manually review/execute approved scripts in MySQL Workbench. No connection or SQL execution has occurred.
- Approve email provider and delivery configuration before enabling email. No real emails are sent by this application yet (blocks Phase 14).
- Determine hosting/HTTPS termination, backup ownership, recovery objectives, monitoring, privacy, and retention.
- The supplied SRS PDF and UI ZIP are not present in this workspace; the existing root documentation retains the historical Phase 0 summary of those assets.

## Completed (Phase 16 — Verified in Audit)

- ✅ Frontend bundle optimization: manualChunks vendor splitting implemented (vendor-react 249 kB, vendor 216 kB, vendor-lucide 8 kB); main chunk reduced from 529 kB → 55 kB; all chunks < 500 kB.
- ✅ Route-level code splitting via React.lazy/Suspense in place for all major screens.
- ✅ All API-backed screens integrated with role-aware navigation.
- ✅ Loading, error, empty, and success states implemented across all screens.
- ✅ 165 backend tests passing; 30 frontend tests passing; lint clean; build successful.

## Phase 17 Audit Findings (New Blockers Identified)

### Authorization Gaps
- **Employee API is admin-only** — employees cannot read their own data via `/api/v1/employees/{id}`; no self-service endpoint implemented.
- **TaskController is admin-only** — employee task access limited to timer/comments via role check in service; no dedicated employee task view API.
- **Employee-owned resource validation** — no `@PreAuthorize` expressions for "employee can only access own resources" (e.g., `#employeeId == authentication.principal.employeeId`).

### Security Gaps
- **Session-based auth only** — no JWT implementation; no refresh tokens; logout endpoint behavior not verified.
- **Password policy incomplete** — only minimum length (12 chars) enforced; no complexity rules (uppercase, lowercase, number, special char); no old password verification on change.
- **Production HTTPS config not ready** — `secure` flag on session cookies defaults to false; no HSTS, CSP, or secure headers configured.
- **Admin bootstrap disabled** — `ams.bootstrap.admin.enabled=false`; no admin creation mechanism for production.

### Acceptance Scenario Gaps (AT-01..20)
| Scenario | Status | Blocker |
|----------|--------|---------|
| AT-09 Auto-close sessions | ❌ Blocked | No approved auto-close policy or cut-off rules |
| AT-12 Leave overlap thresholds | ⚠️ Partial | Service validation exists; no policy-approved thresholds |
| AT-20 Report export/delivery | ❌ Not implemented | No formats/recipients approved; payroll-ready excluded |

### Database Readiness
- Three manual SQL scripts review-only (`database/create_tables.sql`, `database/indexes.sql`, `database/phase5_schedule_grace_period.sql`).
- `ddl-auto=validate` and `spring.sql.init.mode=never` correctly configured.
- **No SQL executed** — operator must validate schema in MySQL Workbench before any release claim.
- CHECK constraints in draft scripts not yet validated against live DB.

## Remaining Blockers (Policy/Infrastructure Required)

### Policy Approvals Required
- Phase 12: Absence/LOP evaluation rules, thresholds, cut-offs, policy versioning, auto-close (AT-09).
- Phase 13: Report exports/delivery formats and recipients (AT-20).
- Phase 14: Email provider configuration.
- Phase 15: Approved settings/policy version management (ownership, effective dates, versioning).

### Infrastructure Actions Required
- Phase 17: Database validation (manual MySQL setup in Workbench), release review, end-to-end acceptance.
- MySQL schema validation, persistence, and real concurrent-request behavior.
- Production HTTPS/session-cookie configuration, deployment security, browser compatibility, backups/restores, operational recovery.
- Configure `AMS_COMPANY_TIME_ZONE` and all required environment variables.
- Approve and configure email provider for notification delivery.

### Authorization Enhancements Recommended (Not Blocking)
- Add employee self-service endpoints (GET `/api/v1/employees/me`).
- Add `@PreAuthorize` for employee-owned resource access.
- Implement JWT with refresh tokens for stateless scaling (if required).
- Add password complexity validation.
- Implement proper logout/session invalidation.

No attendance or leave thresholds, email credentials, database schema changes, or payroll behavior will be fabricated to clear these blockers.
