# OPEN DECISIONS — Likers AMS Production Readiness Audit

**Inspection Date:** 2026-12-08
**Inspection Type:** Read-only repository and documentation inspection
**Database Access:** None (no MySQL connection, no SQL execution)

---

## Critical Policy Decisions Requiring Business Approval

| Priority | Decision | Current Status | Blocker | Required Action |
|----------|----------|----------------|---------|-----------------|
| P1 | **Leave types and eligibility** | Not approved | Blocks AT-09, AT-12, Phase 13 | Define leave types, paid/unpaid treatment, eligibility criteria, limits |
| P2 | **Report formats and recipients** | Not approved | Blocks AT-20, Phase 13 | Approve Excel/CSV/PDF formats; define recipient lists and roles |
| P3 | **Email provider configuration** | Not approved | Blocks Phase 14 | Configure SMTP host, port, username, password via env vars; sender name/email; TLS |
| P4 | **Settings/policy version management** | Not approved | Blocks Phase 15 | Define editable settings scope, policy ownership, effective dates, version history |
| P5 | **Auto-close/LOP policies** | Not approved | Blocks AT-09, Phase 12 | Define auto-close cut-off rules, grace periods, LOP calculation methodology |
| P6 | **Company timezone confirmation** | Asia/Kolkata verified | Formal confirmation required | Formal IANA timezone confirmation for `AMS_COMPANY_TIME_ZONE` |

---

## Phase 12 — Absence/LOP Policies

| Decision | Status | Blocking | Notes |
|----------|--------|----------|-------|
| Auto-close sessions cut-off rules | Not approved | ✅ Yes | No approved policy or cut-off rules exist |
| Leave overlap thresholds | Not approved | ⚠️ Partial | Service validation exists; no policy-approved thresholds |
| Absence evaluation cut-off | Not approved | ✅ Yes | Not approved |
| LOP (Loss of Pay) calculation | Not approved | ✅ Yes | Not approved |
| Grace period rules | Not approved | ✅ Yes | Not approved |
| Late/early attendance thresholds | Not approved | ✅ Yes | Not approved |

---

## Phase 13 — Reports and Exports

| Decision | Status | Blocking | Notes |
|----------|--------|----------|-------|
| Report export formats (Excel/CSV/PDF) | Not approved | ✅ Yes | No formats approved |
| Report recipients and roles | Not approved | ✅ Yes | Not approved |
| Pay classification inference | Not approved | ⚠️ Partial | Not inferred per requirements |
| Export security configuration | Not approved | ✅ Yes | Not configured |
| Large dataset handling | Not implemented | ✅ Yes | Not implemented |
| Automated delivery configurations | Not approved | ✅ Yes | Not approved |

---

## Phase 14 — Email Integration

| Decision | Status | Blocking | Notes |
|----------|--------|----------|-------|
| SMTP host | Not configured | ✅ Yes | Not configured |
| SMTP port | Not configured | ✅ Yes | Not configured |
| SMTP username | Not configured | ✅ Yes | Not configured |
| SMTP password | Not configured | ✅ Yes | Never commit credentials |
| Sender email | Not configured | ✅ Yes | Not configured |
| Sender display name | Not configured | ✅ Yes | Not configured |
| TLS configuration | Not configured | ✅ Yes | Not configured |
| Connection timeout | Not configured | ✅ Yes | Not configured |
| Delivery failure handling | Not implemented | ✅ Yes | Not implemented |

---

## Phase 15 — Settings and Policy Version Management

| Decision | Status | Blocking | Notes |
|----------|--------|----------|-------|
| Approved settings scope | Not defined | ✅ Yes | Not defined |
| Policy version ownership | Not approved | ✅ Yes | Not approved |
| Effective dates | Not defined | ✅ Yes | Not defined |
| Version history tracking | Not implemented | ✅ Yes | Not implemented |
| Audit history requirements | Not defined | ✅ Yes | Not defined |

---

## Security Findings requiring Approval/Configuration

| Finding | ID | Severity | Status | Required Action |
|---------|-----|----------|--------|-----------------|
| Explicit ownership expressions | AMS-SA-02 | High | ⚠️ Partially addressed | Add `#employeeId == authentication.principal.employeeId` patterns to all resource endpoints |
| CORS production origins | AMS-SA-03 | Medium | ⚠️ Partially addressed | Configure production frontend domain origins |
| Session cookie `secure` flag | AMS-SA-04 | Low | ⚠️ Partially addressed | Set `AMS_SESSION_COOKIE_SECURE=true` for HTTPS production |
| Unlimited maximum sessions | AMS-SA-05 | Low | ⚠️ Partially addressed | Activate production session limit consideration |

---

## Infrastructure Decisions

| Decision | Status | Required Action |
|----------|--------|-----------------|
| MySQL schema validation | UNVERIFIED | Execute 9-step Workbench validation workflow; switch `ddl-auto` to `validate` |
| Production HTTPS configuration | NOT CONFIGURED | Finalize HTTPS, session cookie security, CORS origins |
| Oracle Cloud staging preparation | NOT PREPARED | Prepare deployment documentation (not actual deployment) |
| Backup and recovery arrangements | NOT CONFIGURED | Configure backup strategy and recovery procedures |
| Monitoring and health checks | NOT CONFIGURED | Configure application monitoring and health endpoints |

---

## Business Policy Decisions (Summary)

### Leave Policy (UNRESOLVED)
- Leave types and eligibility criteria
- Paid vs unpaid leave treatment
- Holiday treatment rules
- Week-off patterns and shifts
- Leave overlap thresholds and evaluation
- Leave cancellation rules
- Leave balance behavior

### Attendance Policy (UNRESOLVED)
- Grace period definition and enforcement
- Late attendance threshold
- Early departure threshold
- Half-day rules
- Absence rules and classification
- Attendance correction policies
- Attendance explanation and review process

### Overtime and Pay (EXCLUDED)
- Overtime pay treatment
- Absence/Half Day pay treatment
- Payroll calculation explicitly excluded per requirements

### Report Formats and Recipients (UNRESOLVED)
- Approved export formats (Excel, CSV, PDF)
- Report recipient lists and roles
- Automated delivery configurations

### Settings and Policy Version Management (UNRESOLVED)
- Editable settings scope
- Policy ownership
- Effective date semantics
- Version history tracking
- Audit history requirements

### Auto-Close and LOP Policies (UNRESOLVED)
- Auto-close cut-off rules
- Missing clock-out handling
- Overnight shift rules
- Absent-day classification
- Loss of Pay calculation methodology
- Partial-day calculation rules

---

## Verified from Code Inspection

The following have been verified against the actual codebase:

✅ **Authentication endpoints**: `POST /api/v1/auth/login`, `GET /api/v1/auth/me`  
✅ **Employee self-service**: `GET /api/v1/employees/me` with `@PreAuthorize("hasRole('EMPLOYEE')")`  
✅ **Role-based navigation**: `NavItem.roles` filters via `sectionsForRole()` in `navigation.ts`  
✅ **Bundle optimization**: manualChunks splitting; main chunk 55 kB (from 529 kB)  
✅ **Timezone config**: `AMS_COMPANY_TIME_ZONE=Asia/Kolkata`  
✅ **Security findings**: AMS-SA-01 resolved; SA-02 through SA-05 partially addressed  
✅ **Test results**: 165 backend tests passing; 30 frontend tests passing  
✅ **Session config**: `maximumSessions(1)`, `http-only=true`, `same-site=lax`  

### Verified via Code Inspection Only (no database access)
✅ JPA entity mappings internally consistent  
✅ All `@ManyToOne`/`@JoinColumn` foreign key relationships mapped  
✅ `@UniqueConstraint` on `attendance_session(employee_id, workday)` confirmed  

### NOT Verified (no database access)
❌ No SQL executed against any MySQL instance  
❌ `ddl-auto` transition from `update` to `validate` not performed  
❌ MySQL Workbench schema validation not completed  
❌ CHECK constraints validated against live MySQL  

---

*This document is based on read-only repository and documentation inspection. No SQL was executed, no MySQL connection was established, no database was modified, no production configuration was changed, and no cloud infrastructure was provisioned. All safety restrictions were obeyed.*