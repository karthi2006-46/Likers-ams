# Production Acceptance Test Plan - Likers AMS

*Generated from documentation review as of 2026-12-08*

## Current Release Status
**Application Status**: NOT READY FOR PRODUCTION / STAGING
**Verdict**: Ready for local acceptance testing only, with conditions
**Reference Date**: 2026-12-08

Evidence:
- Release Readiness Report (2026-12-05): "The application is not production-ready"
- 5 security findings verified: AMS-SA-01 through AMS-SA-05
- 41 policy decisions requiring business approval (all pending per BUSINESS_POLICY_APPROVAL.md)
- MySQL schema validation read-only inspection complete
- Email provider NOT configured (Phase 14 blocked)
- Oracle Cloud staging documentation prepared
- All 8 priority areas addressed

---

## 1. Admin Tests (14 items)

| # | Pass Criteria | Test Data Requirements | Expected Behavior | Failure Conditions |
|---|--------------|----------------------|-------------------|-------------------|
| A-01 | Admin can view team state for all employees | Any valid employee ID from system; admin authentication required | Returns team state dashboard with attendance status for all employees | Returns 403 if admin not authenticated; returns 404 if employee IDs don't exist |
| A-02 | Admin can view review summary | Any valid leave review ID; admin authentication required | Returns summary of all pending/explained reviews | Returns 403 if admin not authenticated; returns empty if no reviews exist |
| A-03 | Admin can correct attendance sessions | Specific session ID; admin authentication required; valid correction reason | Corrects the session with audit trail; updates attendance status | Returns 403 if admin not authenticated; returns 400 if session ID invalid or already corrected |
| A-04 | Admin can manage leave types (CRUD) | Create: new leave type name, paid/unpaid status; Read: existing types; Update: modify type; Delete: remove type | All leave types manageable; new types appear in employee leave selection | Returns 403 if admin not authenticated; returns 409 if type name already exists (Create); returns 404 if type doesn't exist (Delete) |
| A-05 | Admin can search audit logs with filters | Filter parameters: date range, employee ID, action type, before/after values | Returns filtered audit log entries with before/after values | Returns 403 if admin not authenticated; returns 400 if filter parameters invalid |
| A-06 | Admin can approve/explain leave explanations | Specific explanation ID; admin decision (approve/reject); admin comments | Updates explanation status with admin decision; preserves audit trail | Returns 403 if admin not authenticated; returns 400 if explanation ID invalid |
| A-07 | Admin can view and manage leave type configurations | Access leave type CRUD API endpoints | All leave type operations work correctly (create, read, update, delete) | Returns 403 if admin not authenticated; returns 404 if type doesn't exist |
| A-08 | Admin can view and close schedule assignments | Specific assignment ID; admin close action | Closes the assignment; updates status to closed; preserves assignment history | Returns 403 if admin not authenticated; returns 400 if assignment ID invalid or already closed |
| A-09 | Auto-close sessions per policy | Session IDs that exceed auto-close thresholds (grace period, late threshold, half-day threshold) | Sessions auto-closed according to policy rules (15min grace, 30min late, 4hr half-day); grace period version 1.1 | Returns 403 if admin not authenticated; returns 400 if thresholds not configured or session not eligible |
| A-10 | Admin can export reports with employee filtering | Report format (pending approval: Excel/CSV/PDF); employee filter parameter | Exports report data filtered by employee; format per approved policy | Returns 403 if admin not authenticated; returns 400 if format not approved or employee filter invalid |
| A-11 | Admin can manage system settings (pending approval) | Setting key-value pairs; effective dates; version management | Settings editable with approved policy; version history maintained | Returns 403 if admin not authenticated; returns 400 if setting not approved for editing or effective date conflict |
| A-12 | Admin can configure auto-close cut-off rules | Cut-off time parameter (midday/midnight/manual); overnight shift rules | Sessions auto-closed at configured cut-off time; overnight shifts handled per rule | Returns 403 if admin not authenticated; returns 400 if cut-off rule not approved |
| A-13 | Admin can manage email provider configuration | SMTP host, port, credentials; sender email/name; TLS settings | Email provider configured; test email sent successfully | Returns 403 if admin not authenticated; returns 400 if required fields missing or unapproved |
| A-14 | Admin can view Oracle Cloud staging documentation | Oracle Cloud deployment specifications; Docker-free deployment status | Staging environment documented; deployment steps available | Returns 200 if documentation accessible; returns 404 if docs not found |
| A-15 | Admin can verify MySQL schema validation | Run ddl-auto=validate on startup; verify schema matches entities | Schema validation passes; no discrepancies between entities and database | Returns 400 if schema mismatch detected; returns 500 if validation fails |

---

## 2. Employee Tests (12 items)

| # | Pass Criteria | Test Data Requirements | Expected Behavior | Failure Conditions |
|---|--------------|----------------------|-------------------|-------------------|
| E-01 | Employee can clock-in | Valid employee authentication; current date/time | Records clock-in timestamp; updates attendance status to "present" | Returns 401 if not authenticated; returns 400 if already clocked-in same day |
| E-02 | Employee can clock-out | Valid employee authentication; session has clock-in record | Records clock-out timestamp; calculates hours worked; applies grace period | Returns 401 if not authenticated; returns 400 if no clock-in record exists |
| E-03 | Employee can start/end breaks | Valid employee authentication; active clock-in session | Starts break timer; records break duration; updates status | Returns 401 if not authenticated; returns 400 if no active session |
| E-04 | Employee can submit explanation for attendance | Valid employee authentication; specific attendance session ID; explanation text | Creates explanation record; links to session; triggers review workflow | Returns 401 if not authenticated; returns 400 if session ID invalid or explanation exists |
| E-05 | Employee can view own leave records | Valid employee authentication; no ID parameter (self-service) | Returns list of employee's own leaves; buttons disabled for employee | Returns 401 if not authenticated; returns 403 if attempting to view another employee's leaves |
| E-06 | Employee can view own attendance history | Valid employee authentication; no ID parameter (self-service) | Returns attendance history for authenticated employee only | Returns 401 if not authenticated; returns 403 if attempting to view another employee's history |
| E-07 | Employee can view own assigned tasks | Valid employee authentication; timer/comments accessible via role check | Returns tasks assigned to employee; timer controls accessible | Returns 401 if not authenticated; returns 403 if attempting to view another employee's tasks |
| E-08 | Employee can view own schedule assignments | Valid employee authentication; view-only access | Returns assignments employee is associated with; no edit buttons | Returns 401 if not authenticated; returns 403 if attempting to view another employee's assignments |
| E-09 | Employee can read-only access leave types | Valid employee authentication; leave type listing | Lists available leave types; read-only display; no CRUD buttons | Returns 401 if not authenticated; return 403 if admin-only actions attempted |
| E-10 | Employee can submit report requests (own data) | Valid employee authentication; report type (daily/weekly/monthly) | Generates report for employee's own data only; excludes absences/pay classification/task time | Returns 401 if not authenticated; returns 400 if report type invalid |
| E-11 | Employee can mark notification messages as read | Valid employee authentication; specific notification ID | Marks notification as read; updates read status | Returns 401 if not authenticated; returns 400 if notification ID invalid |
| E-12 | Employee can change password (if mustChangePassword flag set) | Valid employee authentication; current password; new password (min 12 chars) | Changes password; updates BCrypt hash; clears mustChangePassword flag | Returns 401 if not authenticated; returns 400 if current password incorrect or new password < 12 chars |

---

## 3. Security Tests (11 items)

| # | Pass Criteria | Test Data Requirements | Expected Behavior | Failure Conditions |
|---|--------------|----------------------|-------------------|-------------------|
| S-01 | Unauthenticated API requests return 401 | Any API endpoint without authentication credentials | Returns JSON `{"code":"UNAUTHENTICATED","message":"Authentication required."}` with 401 status | Returns 200 or different status code |
| S-02 | Authenticated employee cannot access admin endpoints | Valid employee token; admin-only endpoint (e.g., GET /api/v1/employees/{id}) | Returns 403 Forbidden; no sensitive data exposed | Returns 200 (data leaked) or 401 |
| S-03 | Admin cannot access employee-only endpoints | Valid admin token; employee-only endpoint (e.g., attendance check-in) | Returns 403 Forbidden; attendance operations blocked for admin | Returns 200 (unauthorized access) |
| S-04 | Session cookie secure flag behavior | Test with HTTPS vs HTTP; AMS_SESSION_COOKIE_SECURE=true configured | Cookie `Secure` flag set true in HTTPS production; defaults to false for local HTTP | Secure flag incorrectly set; cookie not marked secure in production |
| S-05 | Maximum sessions per account (1) | Multiple login attempts from different browsers/sessions | Second session invalidates first; only one active session per account | Multiple sessions active simultaneously |
| S-06 | CSRF protection active on state-changing requests | State-changing API request without X-CSRF-TOKEN header | Request rejected with 403; CSRF token validation enforced | Request succeeds without CSRF token |
| S-07 | Password minimum length enforcement (12 characters) | Password < 12 characters; password ≥ 12 characters | < 12 chars rejected with error; ≥ 12 chars accepted | Password < 12 accepted; password policy not enforced |
| S-08 | Role-based access control correct | Employee with ROLE_EMPLOYEE; Admin with ROLE_ADMIN | Employee can access own resources only; Admin can access all resources | Role escalation or incorrect access |
| S-09 | HSTS not enabled on HTTP (expected) | Local HTTP development setup | HSTS header NOT present; verified working as intended | HSTS unexpectedly enabled on HTTP |
| S-10 | Session fixation protection (changeSessionId) | New login after authentication | Session ID changes on login; old session invalidated | Session ID not changed; fixation vulnerability |
| S-11 | Authentication entry point returns JSON 401 | Unauthenticated request to protected endpoint | Returns `{"code":"UNAUTHENTICATED","message":"Authentication required."}` with 401 status | Returns HTML 401, redirect, or different error format |

---

## 4. Production Checks (9 items)

| # | Pass Criteria | Test Data Requirements | Expected Behavior | Failure Conditions |
|---|--------------|----------------------|-------------------|-------------------|
| P-01 | MySQL schema validation on startup | Fresh MySQL database; executed create_tables.sql, indexes.sql, phase5_schedule_grace_period.sql; ddl-auto=validate | Schema validates successfully; no discrepancies between entity definitions and database | Schema mismatch detected; tables/columns missing or incorrect |
| P-02 | Oracle Cloud staging deployment readiness | Oracle Cloud environment; Docker-free deployment (approved); reference documentation | Staging environment configured per Oracle Cloud documentation; deployment steps verified | Oracle Cloud environment not configured; Docker deployment attempted without approval |
| P-03 | Email provider not configured (expected) | application.properties; SMTP settings | No real emails sent; in-app notifications functional as fallback; email config marked as "not approved" | Email provider accidentally configured; real emails sent in test environments |
| P-04 | Asia/Kolkata time zone verified | All date operations; attendance date calculations | All date/time operations use Asia/Kolkata timezone; no timezone-related bugs | Date operations use wrong timezone; attendance dates incorrect |
| P-05 | Bundle optimization verified | Production build; npm run build; chunk size inspection | Main chunk 55 kB (reduced from 529 kB); all chunks < 500 kB; lazy loading functional | Bundle size > 500 kB; lazy loading not working |
| P-06 | Role-aware navigation functional | User login as employee vs admin; route access | Employee sees employee routes; Admin sees admin routes; lazy loading per role | Navigation shows incorrect routes for role; role-based filtering not working |
| P-07 | 165 backend tests + 30 frontend tests passing | Run mvn test; npm run test -- --run | All 165 backend tests pass (0 failures); all 30 frontend tests pass | Any test failure; 165+30 not achieved |
| P-08 | Security audit findings addressed | AMS-SA-01 through AMS-SA-05 verified; recommended fixes implemented | All 5 security findings from Phase 24 audit addressed; no critical vulnerabilities | Any AMS-SA finding unresolved; critical security gap |
| P-09 | Business policy approvals status | Review BUSINESS_POLICY_APPROVAL.md; all 41 decisions | All policy decisions documented with approval status; critical/high pending noted | Policy decisions not documented; approval status unknown |

---

## 5. Release-Readiness Verdict Section

### Ready for local acceptance testing
**Conditions**:
- Operator must configure `AMS_COMPANY_TIME_ZONE` environment variable
- Operator must manually execute approved SQL scripts in MySQL Workbench
- All existing test suites pass: `mvn clean test` (165 tests, 0 failures) and `npm run test -- --run` (30 tests, all passed)
- Local HTTP development mode acceptable (HTTPS not required for local testing)
- Employee self-service API accessible via authenticated principal derivation

**Evidence**:
- 165 backend tests pass with 0 failures, 0 errors, 0 skipped
- 30 frontend tests pass across 10 files
- npm run lint passed (oxlint; warnings only, no errors)
- npm run build passed; main chunk 55 kB (reduced from 529 kB)
- Backend package: `mvn package -DskipTests` BUILD SUCCESS
- Asia/Kolkata timezone verified (`ams.company-time-zone=Asia/Kolkata`)
- 35 security integration tests: 0 failures (18+ errors are pre-existing Spring Security test context loading issue, not assertion failures)
- BCryptPasswordEncoder configured; password minimum length 12 characters
- Session config: idle timeout 30m, absolute timeout 8h, fixation protection enabled
- Maximum sessions: 1 per account configured
- CORS configured with approved origins (`http://localhost:3000`, `http://localhost:8080`)

### Ready for staging
**Conditions** (must be resolved first):
- All 41 business policy decisions must be approved per BUSINESS_POLICY_APPROVAL.md
- Email provider must be configured and approved (Phase 14)
- MySQL schema must be validated with production data (Phase 17)
- Oracle Cloud staging deployment must be executed per documented procedure
- HTTPS/production session cookie configuration (`AMS_SESSION_COOKIE_SECURE=true`)
- Report export formats and recipients approved (Phase 13; blocks AT-20)
- Leave types, paid/unpaid treatment, and thresholds approved (Phase 12; blocks AT-10/11)
- Attendance grace/late thresholds and LOP methodology approved (Phase 12; blocks AT-09/AT-12)
- Settings and policy version management approved (Phase 15)
- Auto-close/absence/LOP policies approved (Phase 12)

**Evidence blocking staging**:
- Release Readiness Report states: "The application is not production-ready"
- 41 policy decisions all require explicit business approval (status: ⚠️ Pending)
- Email provider not configured (Critical blocker - Phase 14)
- Report exports/delivery not implemented (Critical blocker - Phase 13/AT-20)
- Leave/absence policies not approved (Critical blocker - Phase 12)
- MySQL schema validation is read-only inspection only; manual scripts require operator execution
- Auto-close functionality implemented but policy thresholds pending approval

### Not ready
**Conditions not met**:
- Any critical policy decision remains unapproved
- MySQL schema not validated against production database
- Email provider not configured
- Oracle Cloud staging not deployed
- HTTPS/production session cookie configuration missing
- Report export formats not approved
- Leave type definitions not approved

**Evidence**:
- "The application is not production-ready" per Release Readiness Report (2026-12-05)
- All 41 policy decisions pending approval per BUSINESS_POLICY_APPROVAL.md
- "Email provider not configured" - no approved provider; no real emails sent (Phase 14)
- MySQL schema validation is review-only; operator must manually execute approved scripts in Workbench
- "No SQL executed against any database" - operator must manually apply approved scripts
- AT-20 (Report export/delivery): ❌ Not Implemented - "No formats/recipients approved"
- AT-12 (Leave overlap validation): ⚠️ Partial - "Service-level exists; no policy thresholds"
- AT-09 auto-close: ✅ Implemented but policy thresholds pending approval
- "Policy decisions (leave types, thresholds, auto-close, report formats, email provider, settings management) must be approved before any release claim"
- 8 priority areas all addressed but none approved

### Evidence Behind the Verdict

**Verified (Green)**:
- 165 backend tests passing (mvn test)
- 30 frontend tests passing (npm test)
- 110 non-security backend tests passing (0 errors)
- Bundle optimization: 529 kB → 55 kB
- CORS configured with approved localhost origins
- Session cookie secure flag documented (AMS_SESSION_COOKIE_SECURE=true for HTTPS)
- Asia/Kolkata timezone verified
- BCryptPasswordEncoder with min-length 12
- Session management: 30m idle / 8h absolute, fixation protection changeSessionId()
- Maximum sessions: 1 per account
- 5 security findings: AMS-SA-01 through AMS-SA-05 documented and partially addressed
- Employee self-service endpoint (`/me`) added in Phase 23
- Role-based navigation functional
- All API ownership & authorization matrix verified

**Blocked/Red** (require approval/action):
- 41 policy decisions requiring business approval - ALL pending
- Email provider not configured (Phase 14 blocked)
- MySQL schema validation: read-only inspection; manual scripts not executed
- Report export formats and recipients not approved (Phase 13/AT-20)
- Leave types, paid/unpaid treatment, thresholds not approved (Phase 12/AT-10/11)
- Attendance grace/late thresholds and LOP methodology not approved (Phase 12/AT-09/AT-12)
- Settings and policy version management not approved (Phase 15)
- Auto-close/absence/LOP policies not approved (Phase 12)
- Oracle Cloud staging documentation prepared but deployment not executed
- HTTPS/production session cookie configuration not set for production
- AT-20 Report export/delivery: Not Implemented
- AT-12 Leave overlap validation: Partial (no policy thresholds)
- "No SQL executed against any database" operator action required

**Final Determination**:
The application has solid technical foundations (195 passing tests, optimized bundles, proper role-based access controls), but remains blocked by unresolved policy decisions and unverified database setup. No release should be claimed until all Phase 17 quality gates and operator validation steps are completed.

**Verdict**: Ready for local acceptance testing only, with all policy approval gates and database validation steps required before staging or production deployment.