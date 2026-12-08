# Decisions and Constraints Register

**Status:** Initial record from user-provided instructions and SRS v1.1. Items marked “proposed” are not approval.

| ID | Decision / constraint | Source and status |
|---|---|---|
| D-001 | One employee may have only one attendance session per scheduled workday, with one Clock In and one Clock Out. No split sessions. | Explicit absolute business rule; mandatory baseline. |
| D-002 | Login/logout are separate from attendance and must not create, close, or alter attendance. | Explicit user rule and SRS FR-AUTH-12 / FR-ATT-06. |
| D-003 | Multiple sequential breaks may occur within the same active attendance session; only one break is active at a time; break duration is excluded from net work. | SRS v1.1; policy limits still require decision. |
| D-004 | Task time is an analytical subset of attendance work and is not added to attendance totals; one active task timer; break pauses and Clock Out stops it. | SRS v1.1, Sections 4, 6, 8. |
| D-005 | Leave is Admin-controlled; employee self-service leave requests are outside SRS v1.1 first-release scope. | SRS v1.1 Sections 1.3, 2, 10; overrides the older master-prompt request unless changed through approved requirements. |
| D-006 | The baseline roles are Admin and Employee; do not add roles without approval. | SRS v1.1 Section 2. |
| D-007 | Payroll calculation and direct payroll integration are outside the first release. Payroll-ready export is unresolved and must not be assumed included. | SRS v1.1 Sections 1.3 and 17. |
| D-008 | MySQL is locally managed through MySQL Workbench; any schema scripts are manually reviewed/executed. Hibernate uses `ddl-auto=validate`; never create/update schema automatically. | Explicit user technical constraints. |
| D-009 | No Docker, Docker Compose, Flyway, Liquibase, `schema.sql`, or `data.sql` database-recreation workflow. | Explicit user technical constraints. |
| D-010 | Credentials/secrets belong outside source control and logs; datasource password should be environment-provided. | Explicit user rule and SRS security requirements. |
| D-011 | Store timestamp instants in UTC; use an explicitly configured company timezone for workday attribution/display. No timezone default is applied; attendance and schedule-date operations are unavailable until configured. | SRS v1.1; company timezone value remains unconfirmed. |
| D-012 | Do not invent grace periods, thresholds, cut-offs, auto-close time, leave entitlement/treatment, break enforcement, overtime, or report recipients. | Explicit SRS v1.1 Section 17 rule. |
| D-013 | Preserve the supplied visual reference; its static HTML is guidance rather than a functional app or authority for business rules. | User instruction and archive inspection. |
| D-014 | The initial workspace contained no implementation. Phase 0 documentation and Phase 1 schema draft exist; Phases 2–6 have subsequently been approved and implemented. | Workspace inspection and approval responses. |
| D-015 | The proposed SQL is for review only; it must not be executed against any database until the physical schema, target, and MySQL version are approved. | Explicit Phase 1 approval scope and manual Workbench requirements. |
| D-016 | Draft SQL targets MySQL 8.0.16+ because it uses enforced `CHECK` constraints; exact server version remains unconfirmed. | Schema design assumption; confirm before execution. |
| D-017 | Phase 2 backend baseline uses Java 21 and Spring Boot 3.5.16; frontend scaffold uses the available Node/npm toolchain and current Vite React TypeScript template. | Phase 2 approval; toolchain versions inspected locally and Spring Boot 3.5.16 confirmed in Maven Central metadata. |
| D-018 | Authentication uses server-side HTTP sessions with 30-minute idle and 8-hour absolute expiry. Login does not clock in; logout does not clock out. | User-confirmed Phase 3 security decisions. |
| D-019 | Five consecutive failed logins lock an account for 15 minutes; password minimum is 12 characters and BCrypt is used. Temporary passwords require a first-login change. | User-confirmed Phase 3 security decisions. |
| D-020 | Logout invalidates the session. Password changes invalidate the user's sessions; authentication events are separate from business audit logs and exclude passwords, session IDs, and tokens. | User-confirmed Phase 3 security decisions. |
| D-021 | Release 1 has no Admin MFA; email password recovery is deferred. Admin bootstrap is an explicit, one-time, disabled-by-default command using environment-provided details and a MySQL advisory lock. | User-confirmed Phase 3 security decisions and implementation. |
| D-022 | Admin supplies an employee's initial temporary password at account creation; it is BCrypt-hashed, never returned or audited, and must be changed at first sign-in. | User-confirmed Phase 4 credential-provisioning choice. |
| D-023 | Schedule weekdays use ISO numbering (Monday=1 through Sunday=7); fixed schedules cannot cross midnight. | Existing draft schema/SRS constraint; implemented in Phase 5. Overnight shifts remain open. |
| D-024 | Schedule assignment date ranges are inclusive. Employee overlaps are rejected, and an employee row lock serializes assignment writes. | Phase 5 API behavior; audited and unit-tested, but not verified against MySQL. |
| D-025 | Grace period is optional and nullable; no default or company threshold is inferred. | Phase 5 implementation choice consistent with the open policy decision; the Admin may leave it unset. |
| D-026 | Phase 5 supports direct employee assignments and global/employee holiday scope; group-target APIs are deferred. | Scope limitation: employee-group administration is not implemented. Review whether group support is required before expanding calendar workflows. |
| D-027 | A schedule definition cannot be edited after it has assignment history; create a new schedule for changed hours. | Phase 5 history-preservation guardrail. Review whether versioned schedule editing is preferred. |
| D-028 | Assignment closure is one-time and audited, and cannot end before the current date in the configured company timezone. The inclusive end date may be today or future. If the timezone is unset or invalid, closure is refused. | Implemented with Phase 6; prevents backdating without assuming a company timezone. |

## Pending approvals

The user approved the proposed architecture, Phase 1 design baseline, Phase 2 project/configuration preparation, and Phases 3–6. The physical schema remains a draft pending review; all database execution remains unapproved. Phase 5 implementation choices D-023–D-027 should be reviewed before later schedule-dependent work. Remaining management decisions are tracked in `OPEN_QUESTIONS.md`. Record changes here with an owner/source and date when confirmed; do not silently infer approval from illustrative UI content.
