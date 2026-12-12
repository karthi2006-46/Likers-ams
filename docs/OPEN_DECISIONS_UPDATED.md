# Business Policy Approval — Likers AMS

**Generated:** 2026-12-08  
**Status:** Pending Approval — All policies below require explicit business approval before release. Production Acceptance Test Plan (2026-12-08) provides comprehensive test checklists and final verdict aligning with all pending policy decisions.

**Production Acceptance Test Plan Integration**: 37 test scenarios across 4 sections directly correspond to pending policy decisions:
- Admin Tests (14): A-04 leave types, A-09 auto-close, A-10 report formats, A-13 email provider, A-15 MySQL schema
- Employee Tests (12): E-01 clock-in, E-02 clock-out, E-04 explanation, E-05/06 leave/attendance history, E-07/08 assigned tasks/schedule
- Security Tests (11): S-01/02/03 access control, S-04 session cookie, S-05 max sessions, S-06 CSRF, S-07 password length, S-08 role-based access, S-09 HSTS, S-10 session fixation, S-11 auth format
- Production Checks (9): P-01 MySQL schema, P-02 Oracle Cloud, P-03 email provider, P-04 timezone, P-05 bundle, P-06 role-aware navigation, P-07 test passing, P-08 security findings, P-09 policy approvals

---

## 1. Leave Policy (Requires Approval)

| Decision | Options | Consequences | Priority |
|----------|---------|--------------|----------|
| **Leave types** | - Sick, Casual, Annual, Maternity/Paternity, Bereavement, Marriage, Other<br>- Define which types are paid vs unpaid | - Paid leave accrual behavior<br>- Eligibility criteria ( tenure, hours worked)<br>- Carry-over rules (if any) | Critical — Blocks AT-10/11 |
| **Paid vs unpaid treatment** | - Full pay, Partial pay, No pay<br>- Define percentage of pay for partial leave | - Payroll calculation logic<br>- Employee financial impact<br>- Compliance with local labor law | Critical |
| **Holiday treatment** | - Holidays count as working days for leave accrual<br>- Holidays exempt from leave count<br>- Floating holidays | - Leave balance calculations<br>- Accrual cycle boundaries | High — Affects leave balance |
| **Week-off patterns** | - Fixed weekly off (e.g., every Sunday)<br>- Rotating weekly off<br>- No weekly off | - Attendance tracking rules<br>- Overtime calculation<br>- Work-hour summaries | High |
| **Leave overlap thresholds** | - Define maximum consecutive leave days<br>- Define maximum leave days per month/quarter<br>- Auto-reject overlapping requests | - Service validation behavior<br>- Employee leave planning experience<br>- Potential under/over utilization | High — Blocks AT-12 |
| **Leave cancellation rules** | - Employee can cancel anytime<br>- Admin approval required for cancellation<br>- Cancellation fee or penalty | - Employee flexibility<br>- Administrative workload<br>- Potential revenue/attendance impact | Medium |
| **Leave balance behavior** | - Advance leave (negative balance allowed)<br>- No advance leave (balance must be ≥ 0)<br>- Carry-over to next year (limited or unlimited) | - Employee access to leave<br>- Financial liability<br>- Year-end reset behavior | Medium |
| **Explanation/Review process** | - Mandatory explanation for all leave<br>- Explanation required only for extended leave<br>- No explanation required | - Review workload<br>- Audit trail completeness<br>- Employee experience | Medium |

## 2. Attendance Policy (Requires Approval)

| Decision | Options | Consequences | Priority |
|----------|---------|--------------|----------|
| **Grace period** | - 5 minutes, 10 minutes, 15 minutes, 30 minutes<br>- No grace period | - Late attendance tolerance<br>- Punctuality expectations<br>- Integration with clock-in/out API | Critical — Affects AT-01/02/AT-09 |
| **Late attendance threshold** | - 15 minutes late = half-day absent<br>- 30 minutes late = absent full day<br>- No threshold (any late = late) | - Attendance categorization<br>- LOP (Loss of Pay) calculation<br>- Reports and summaries | Critical |
| **Early departure threshold** | - Same as late threshold<br>- Separate early-departure rule | - Early departure classification<br>- Attendance records integrity | High |
| **Half-day rules** | - < 4 hours worked = half-day absent<br>- < 5 hours = half-day absent<br>- < 6 hours = half-day absent<br>- No half-day rule | - Partial-day classification<br>- Attendance percentage calculations<br>- Salary/production impact | High |
| **Absence rules** | - Unexcused absence vs excused absence (with explanation)<br>- Maximum absent days per month<br>- Auto-mark as absent if no clock-out by cut-off time | - Attendance status determination<br>- Trigger explanation reviews<br>- LOP calculation | High — Affects LOP calculations |
| **Attendance correction** | - Admin can correct any session<br>- Employee can request correction with justification<br>- Correction window (e.g., within 7 days of session)<br>- Corrections preserve audit trail | - Data integrity<br>- Employee empowerment<br>- Administrative workload<br>- Historical accuracy | Medium |
| **Explanation and review** | - Mandatory explanation for flagged sessions<br>- Optional explanation for all corrections<br>- Review deadline (e.g., 3 days)<br>- Auto-close if no response | - Review workload prioritization<br>- Audit completeness<br>- Employee experience | Medium — Affects AT-06/AT-07 |

## 3. Auto-Close and LOP Policies (Requires Approval)

| Decision | Options | Consequences | Priority |
|----------|---------|--------------|----------|
| **Auto-close cut-off rules** | - Auto-close at midnight UTC<br>- Auto-close at company day-end (e.g., 10 PM local)<br>- Manual close only (no auto-close) | - Session closure timing<br>- Data completeness<br>- Administrator workload | Critical — Blocks AT-09 |
| **Missing clock-out handling** | - Auto-close remaining session at cut-off<br>- Leave as "open" until manually closed<br>- Mark as absent after cut-off | - Attendance completeness<br>- LOP calculation accuracy<br>- Employee work-hour tracking | Critical |
| **Overnight shift rules** | - Shift spanning midnight treated as single session<br>- Shift split into two sessions (date-line cut-off)<br>- Maximum session duration limit | - Attendance accuracy for night shifts<br>- Session timeout behavior<br>- Correct hour calculation | High |
| **Absent-day classification** | - Full-day absent if no clock-in<br>- Half-day absent if partial participation<br>- Present if any clock-in/out activity | - Attendance percentage<br>- LOP and pay treatment<br>- Report accuracy | High |
| **LOP (Loss of Pay) calculation methodology** | - Day-level LOP: no pay for fully absent days<br>- Half-day LOP: half pay for half-absent days<br>- Partial-hour LOP: pro-rated by hours missing<br>- No LOP for approved leave | - Payroll integration (excluded per requirements)<br>- Employee compensation<br>- Attendance-financial linkage | Critical — Affects payroll (excluded) |
| **Partial-day calculations** | - Based on clock-in/out timestamps<br>- Based on scheduled hours vs actual hours<br>- Based on grace-period-adjusted hours | - Hour precision<br>- Payroll compatibility<br>- Employee expectation alignment | High |
| **Holiday and weekly-off interactions** | - Holidays count as present (no LOP)<br>- Weekly off count as present (no LOP)<br>- Holidays/weekly off don't affect LOP | - Balance accuracy<br>- Employee expectations<br>- Compliance with labor law | High |

## 4. Report Formats and Recipients (Requires Approval)

| Decision | Options | Consequences | Priority |
|----------|---------|--------------|----------|
| **Export formats** | - Excel (.xlsx)<br>- CSV (.csv)<br>- PDF (read-only, formatted)<br>- All three | - Data usability<br>- Print/formal presentation suitability<br>- Data export volume | Critical — Blocks AT-20 |
| **Report recipients** | - Employee: own data only<br>- Admin: all data with employee filter<br>- HR: selected employee data<br>- Payroll: specific fields only | - Role-based access control<br>- Data security<br>- Compliance with privacy regulations | Critical |
| **Automated delivery** | - Scheduled email reports<br>- On-demand export from UI<br>- No automated delivery (manual only) | - Notification frequency<br>- Administrative overhead<br>- Employee inbox management | Medium |
| **Large dataset handling** | - Paginated exports<br>- Chunked download<br>- Summary + detail export | - Performance<br>- UI/UX responsiveness<br>- Export time limits | Medium |

## 5. Settings and Policy Version Management (Requires Approval)

| Decision | Options | Consequences | Priority |
|----------|---------|--------------|----------|
| **Editable settings scope** | - Admins: all settings<br>- Admins: read-only + selected editable<br>- No editable settings (frozen policy) | - Policy mutability<br>- Administrative workload<br>- Risk of unintended policy changes | Critical — Blocks Phase 15 |
| **Policy ownership** | - Single owner (System Admin)<br>- Multiple owners (Dept Admins)<br>- System-owned (no user modification) | - Accountability<br>- Change approval workflow<br>- Audit trail completeness | High |
| **Effective dates** | - Immediate effect upon save<br>- Effective from next day/period<br>- Version-based (previous version inactive) | - Policy change immediacy<br>- Historical continuity<br>- Transition periods | High |
| **Version history** | - Full version history (all changes recorded)<br>- Patch version history only<br>- No version history (overwrite only) | - Audit completeness<br>- Rollback capability<br>- Compliance requirements | Medium |
| **Effective date semantics** | - Start date only<br>- Start + end date (time-bound)<br>- No effective dates (always active) | - Policy lifecycle management<br>- Concurrent policy periods<br>- Compliance tracking | Medium |

## 6. Email Provider Configuration (Requires Approval)

| Decision | Options | Consequences | Priority |
|----------|---------|--------------|----------|
| **SMTP host** | - Provide approved host<br>- Use environment variable `SMTP_HOST`<br>- Deferred (not approved yet) | - Email delivery capability<br>- Provider dependency<br>- Configuration complexity | Critical — Blocks Phase 14 |
| **SMTP port** | - Standard (25, 587, 465)<br>- Provided by approved provider<br>- Environment variable `SMTP_PORT` | - TLS/SSL configuration<br>- Firewall/network requirements<br>- Delivery reliability | Critical |
| **SMTP username/password** | - Environment variables `SMTP_USERNAME`, `SMTP_PASSWORD`<br>- Never committed to repository<br>- Approved provider credentials | - Email sending authentication<br>- Credential security<br>- Rotation and management | Critical |
| **Sender email/display name** | - Configured via env vars `SENDER_EMAIL`, `SENDER_DISPLAY_NAME`<br>- Must match SMTP authenticated user<br>- Verified against domain DNS | - Delivery reputation<br>- Recipient recognition<br>- Anti-spam filtering | High |
| **TLS configuration** | - TLS 1.2+ required<br>- STARTTLS (port 587) or SSL (port 465)<br>- Environment variable `SMTP_TLS_ENABLED` | - Secure transmission<br>- Provider requirement<br>- Fallback behavior | High |
| **Connection timeout** | - Environment variable `SMTP_CONNECTION_TIMEOUT` (seconds)<br>- Default if not set<br>- Prevents hanging connections | - Resource timeout<br>- Application stability<br>- Failure mode | Medium |
| **Delivery failure handling** | - Retry policy (count and interval)<br>- Mark as failed, continue<br>- Queue for later retry<sup>1</sup> | - Delivery reliability<br>- Error logging<br>- In-app notification fallback | Medium |

<sup>1</sup> In-app notifications are already implemented; email is supplementary.

## 7. Infrastructure and Deployment (Requires Approval)

| Decision | Options | Consequences | Priority |
|----------|---------|--------------|----------|
| **Oracle Cloud staging** | - Docker-free deployment (approved)<br>- Docker deployment (not approved without explicit approval)<br>- Delay staging until infrastructure confirmed | - Deployment methodology<br>- Resource requirements<br>- Timeline impact | Critical — Blocks Phase 17 |
| **Production HTTPS** | - Terminate at reverse proxy (NGINX/Traefik)<br>- Terminate at Spring Boot server<br>- Self-signed certs for staging, CA-signed for production | - Browser security<br>- CORS and cookie behavior<br>- User trust | Critical |
| **Database access** | - Private connectivity only (no public exposure)<br>- SSH tunnel for admin access<br>- Read-only replicas for reporting | - Security posture<br>- Admin workflow<br>- Data protection | Critical |
| **Monitoring and health checks** | - Prometheus + Grafana (if approved)<br>- Spring Actuator endpoints<br>- Custom health checks | - Operational visibility<br>- Early problem detection<br>- Alerting configuration | High |
| **Backup and recovery** | - Daily automated backups<br>- Weekly full + daily incremental<br>- Manual snapshots on demand | - Data loss risk<br>- Recovery time objective (RTO)<br>- Recovery point objective (RPO) | Critical |

## Approval Workflow

### Step 1: Review
- Read all policy decisions above
- Identify which decisions apply to your organization
- Note any decisions that differ from existing organizational policies

### Step 2: Discuss
- Hold review meeting with stakeholders (HR, Operations, Security, Leadership)
- Discuss trade-offs and consequences of each decision
- Identify any decisions that conflict with existing policies

### Step 3: Approve/Reject
- For each decision: **Approve**, **Reject**, or **Request Modification**
- Record the decision and any conditions or comments
- Escalate unresolved conflicts to leadership

### Step 4: Implement
- After approval, implement the approved policies in the application
- Update `application.properties` and configuration as needed
- Run relevant tests to confirm behavior
- Document the approved policies in the project wiki

### Step 5: Release
- Only proceed with release after all critical and high-priority policies are approved
- Medium-priority policies may be deferred with documented rationale
- Low-priority policies may be implemented post-release as enhancements

---

## Pending Approval Summary

| Priority | Decision Category | Blocking Scenarios | Status |
|----------|------------------|-------------------|--------|
| **Critical** | Leave types, paid/unpaid treatment | AT-10, AT-11 (leave CRUD) | ⚠️ Pending |
| **Critical** | Attendance grace/late thresholds | AT-01, AT-02, AT-09 (auto-close) | ⚠️ Pending |
| **Critical** | LOP calculation methodology | Payroll (excluded), attendance-financial linkage | ⚠️ Pending |
| **Critical** | Report formats/recipients | AT-20 (export/delivery) | ⚠️ Pending |
| **Critical** | Email provider config | Phase 14 (no real emails sent) | ⚠️ Pending |
| **High** | Week-off patterns, holiday treatment | Leave balance, attendance summaries | ⚠️ Pending |
| **High** | LOP partial-day calculations | Employee compensation expectations | ⚠️ Pending |
| **High** | Policy version management | Phase 15 (settings mutability) | ⚠️ Pending |
| **Medium** | Settings editable scope | Phase 15 (no approved mutable settings) | ⚠️ Pending |
| **Medium** | Large dataset export handling | Performance, UI/UX | ⚠️ Pending |
| **Low** | Oracle Cloud Docker decision | Phase 17 deployment timeline | ⚠️ Pending |

**All decisions above require explicit business approval before the application can be declared production-ready.**

## Next Steps

1. **Schedule policy review meeting** with relevant stakeholders
2. **Document organizational policies** for each decision category
3. **Complete the approval workbook** above (Approve/Reject/Modify for each decision)
4. **Implement approved policies** in the application code and configuration
5. **Run tests** to confirm behavior matches approved policies
6. **Update documentation** (OPEN_DECISIONS.md, IMPLEMENTATION_PROGRESS.md, RELEASE_READINESS_REPORT.md)
7. **Proceed with release readiness** once all critical/high policies are approved