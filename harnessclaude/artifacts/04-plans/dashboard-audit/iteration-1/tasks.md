---
module: dashboard-audit
date: 2026-10-31
total_tasks: 11
owner: Dev
---

# Tasks: dashboard-audit

Spec: artifacts/03-modules/dashboard-audit/spec.md
Master: artifacts/04-plans/dashboard-audit/design.md

## Task 1: View and filter audit log (KAN-153)

**Story:** STORY-001
**Feature:** audit-log
**Description:** Deliver the complete frontend-only screen on MSW in three sequential verification
stages. V1: define the OpenAPI proposal and generate types, then tests-first date/filter helpers and
scoped mock responses. V2: failing page tests, toolbar and query/table implementation. V3: all frontend
checks, deterministic regeneration, browser verification and code review. Cover AC-001.1–AC-001.17
and every High risk in master design rows 1–24. One code commit after user agreement, plus harness commit.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`
- Regenerate: `frontend/src/shared/api/generated/**`
- Modify: `frontend/src/features/audit-log/pages/AuditLogPage.tsx`
- Modify: `frontend/src/features/audit-log/mocks/handlers.ts`
- Create: `frontend/src/features/audit-log/components/AuditLogToolbar.tsx`
- Create: `frontend/src/features/audit-log/components/AuditLogToolbar.module.css`
- Create: `frontend/src/features/audit-log/hooks/useAuditLog.ts`
- Create: `frontend/src/features/audit-log/hooks/audit-filters.ts`
- Create: `frontend/src/features/audit-log/mocks/data.ts`
- Test: `frontend/src/features/audit-log/hooks/audit-filters.test.ts`
- Test: `frontend/src/features/audit-log/mocks/handlers.test.ts`
- Test: `frontend/src/features/audit-log/pages/AuditLogPage.test.tsx`
**Dependencies:** approved spec/design; existing frontend foundations. No real backend is required.
**Estimated size:** medium (one screen, reused components, sequential V1–V3 checkpoints).

**Verification:** `sdd.ts trace dashboard-audit STORY-001`; frontend format:check, lint, typecheck,
test and build; generate:api twice with no second-run differences; real browser checks.

---

## Task 2: Record audit entries (KAN-152)

**Story:** STORY-002
**Feature:** audit-writer
**Description:** Changeset 018 (drop `audit_event`, create append-only `audit_log_entry`); `common/audit`
`AuditAction`, `AuditService`, `impl/AuditServiceImpl` (JdbcTemplate, caller's transaction, actor from
`TSolveUser`); `TicketDecisionServiceImpl.decide` and `ImportConfirmServiceImpl.importRows` call `record` on success;
existing tests that build those services get an `AuditService`. Tests first.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/018-audit-log-entry.sql`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Create: `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java`, `AuditService.java`, `impl/AuditServiceImpl.java`
- Modify: `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketDecisionServiceImpl.java`, `ImportConfirmServiceImpl.java`
- Modify (constructor/imports only): tests that build those two services
- Test: `backend/src/test/java/vn/tsolve/analytics/AuditLogEntryIT.java` (AC-002.1–AC-002.6, AC-002.11),
  `backend/src/test/java/vn/tsolve/analytics/AuditRecordingIT.java` (AC-002.7–AC-002.10)
**Covers:** AC-002.1–AC-002.11; edge cases 28–33
**Dependencies:** approved spec
**Estimated size:** medium

---

## Task 3: Serve the audit log (KAN-152, for KAN-153)

**Story:** STORY-003
**Feature:** audit-log-api
**Description:** `analytics` read side of `GET /api/v1/audit-events` per the contract: entity, repository with
Specifications, service with filter parsing (MSG39 / MSG06), MapStruct mapper, controller (Admin). Contract
description updated (no longer "MSW only"); `npm run generate:api` rerun and checked.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/analytics/{entity/AuditLogEntry, repository/AuditLogEntryRepository,
  service/AuditLogService, service/impl/AuditLogServiceImpl, dto/AuditEntryResponse, mapper/AuditEntryMapper,
  exception/InvalidAuditFilterException, controller/AuditLogController}.java`
- Modify: `frontend/openapi/tsolve-api.yaml` (description only); regenerate `frontend/src/shared/api/generated/**`
- Test: `backend/src/test/java/vn/tsolve/analytics/AuditLogServiceImplTest.java` (AC-003.2, 003.6, 003.7),
  `AuditLogControllerTest.java` (AC-003.6–003.8 rendering, 401/403), `AuditLogIT.java` (AC-003.1–003.5)
**Covers:** AC-003.1–AC-003.8; edge cases 34–38
**Dependencies:** Task 2 (table)
**Estimated size:** medium

---

## Task 4: Dashboard contract, scope and period (KAN-150)

**Story:** STORY-004
**Feature:** dashboard-api
**Jira:** KAN-150 · branch `feat/KAN-150-dashboard-metrics-api` (from `main`, carries this plan)
**Description:** Contract first: `getKnowledgeDashboard` and `KnowledgeDashboard` in `frontend/openapi/tsolve-api.yaml`
(additive) and `npm run generate:api`. Backend: `DashboardController`, `DashboardService` / `impl`, scope and period
parsing, filter options, and an empty-figures response skeleton (zeros, null rates) that Tasks 5–6 fill.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/analytics/{controller/DashboardController, service/DashboardService,
  service/impl/DashboardServiceImpl, service/impl/DashboardScope, service/impl/DashboardPeriod,
  repository/DashboardRepository, dto/KnowledgeDashboardResponse}.java` (nested records allowed in the DTO)
- Modify: `frontend/openapi/tsolve-api.yaml`; regenerate `frontend/src/shared/api/generated/**`
- Test: `backend/src/test/java/vn/tsolve/analytics/DashboardControllerTest.java` (AC-004.1, 004.3, 004.7, 004.14),
  `DashboardServiceImplTest.java` (AC-004.2, 004.3, 004.4, 004.5, 004.6), `DashboardIT.java` (AC-004.13, 004.15)
**Covers:** AC-004.1–AC-004.7, AC-004.13–AC-004.15; edge cases D1, D2, D4
**Dependencies:** none
**Estimated size:** medium

---

## Task 5: Solution outcomes and coverage (KAN-150)

**Story:** STORY-004
**Feature:** dashboard-outcomes
**Jira:** KAN-150 · branch `feat/KAN-150-dashboard-metrics-api`
**Description:** The outcomes and coverage queries of the design, per day / per Project / per Department.
**Files:**
- Modify: `…/analytics/repository/DashboardRepository.java`, `…/analytics/service/impl/DashboardServiceImpl.java`
- Test: `backend/src/test/java/vn/tsolve/analytics/DashboardOutcomesIT.java` (AC-004.8, 004.9)
**Covers:** AC-004.8, AC-004.9; edge cases D3, D6
**Dependencies:** Task 4
**Estimated size:** medium

---

## Task 6: Feedback, knowledge gaps and suggestion results (KAN-150)

**Story:** STORY-004
**Feature:** dashboard-reuse-gaps
**Jira:** KAN-150 · branch `feat/KAN-150-dashboard-metrics-api`
**Description:** The feedback, gaps and suggestions queries of the design.
**Files:**
- Modify: `…/analytics/repository/DashboardRepository.java`, `…/analytics/service/impl/DashboardServiceImpl.java`
- Test: `backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java` (AC-004.10, 004.11, 004.12)
**Covers:** AC-004.10–AC-004.12; edge case D5
**Dependencies:** Task 4
**Estimated size:** medium

---

## Task 7: Dashboard page, filters and states (KAN-151)

**Story:** STORY-005
**Feature:** dashboard-page
**Jira:** KAN-151 · branch `feat/KAN-151-dashboard-page` (stacked on `feat/KAN-150-dashboard-metrics-api` for the
generated client)
**Description:** Replace the placeholder: filters in the URL, period and custom range validation, one request,
loading / error / retry, the MSW handler.
**Files:**
- Create: `frontend/src/features/knowledge-dashboard/{api/useKnowledgeDashboard.ts, hooks/useDashboardFilters.ts,
  components/DashboardFilters.tsx}` and their tests
- Modify: `frontend/src/features/knowledge-dashboard/{pages/KnowledgeDashboardPage.tsx, mocks/handlers.ts}`
- Test: `…/knowledge-dashboard/**/*.test.tsx` (AC-005.1, 005.2, 005.3, 005.4, 005.5, 005.7, 005.10)
**Covers:** AC-005.1–AC-005.5, AC-005.7, AC-005.10; edge case D7
**Dependencies:** Task 4 (contract)
**Estimated size:** medium

---

## Task 8: Dashboard sections and charts (KAN-151)

**Story:** STORY-005
**Feature:** dashboard-sections
**Jira:** KAN-151 · branch `feat/KAN-151-dashboard-page`
**Description:** The five sections with antd `Statistic`, `Progress`, `Table` and CSS bars; MSG04 per empty section;
ticket links for Project Managers only.
**Files:**
- Create: `frontend/src/features/knowledge-dashboard/components/{OutcomesSection, CoverageSection, FeedbackSection,
  GapsSection, SuggestionsSection, BarList}.tsx` and their tests
- Modify: `frontend/src/features/knowledge-dashboard/pages/KnowledgeDashboardPage.tsx`
- Test: `…/knowledge-dashboard/components/*.test.tsx` (AC-005.6, 005.8, 005.9)
**Covers:** AC-005.6, AC-005.8, AC-005.9
**Dependencies:** Task 7
**Estimated size:** medium

---

## Task 9: Jira questions in the knowledge gaps (KAN-294)

**Story:** STORY-004
**Feature:** jira-questions-gap
**Description:** AC-004.11: the `NO_SOURCE` Chatbot questions of the period include the Jira App's (no user); a
Department scope counts a question by its asker's Department or, without an asker, by the Department of its
`project_id`. The query joins `app_user` and `project` with outer joins and uses the first Department found.
**Files:** Modify `backend/src/main/java/vn/tsolve/analytics/repository/DashboardRepository.java`; test the query in the
dashboard repository IT (CI).
**Estimated size:** small

---

## Task 10: Knowledge source change audit action (KAN-499)

**Story:** STORY-002
**Feature:** knowledge-source-audit-action
**Description:** AC-002.16: `AuditAction` gains `KNOWLEDGE_SOURCE_CHANGE`; a new changeset replaces the
`ck_audit_log_entry_action` constraint with the same list plus `KNOWLEDGE_SOURCE_CHANGE`; the contract's `AuditAction`
enum and the Audit Log action filter label "Knowledge source change" follow. The target type `WIKI_SPACE` needs no
change: `target_type` is a `VARCHAR` with no constraint. The Workspace time zone of AC-004.2/004.3 waits for tracker's
`WorkingHours`; its default stays `Asia/Ho_Chi_Minh`, so the dashboard keeps its current zone until then.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java`
- Create: `backend/src/main/resources/db/changelog/changes/060-audit-knowledge-source-change.sql`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/model/auditAction.ts` (generated)
- Modify: `frontend/src/features/audit-log/hooks/audit-filters.ts`
- Test: `backend/src/test/java/vn/tsolve/analytics/AuditLogEntryIT.java` (AC-002.16: a `KNOWLEDGE_SOURCE_CHANGE`
  entry with target type `WIKI_SPACE` is stored), `frontend/src/features/audit-log/hooks/audit-filters.test.ts`
  (AC-002.16 label)
**Covers:** AC-002.16
**Dependencies:** approved spec
**Estimated size:** small

## Task 11: `TenantAuditLog` for the Workspace restore (KAN-531)

**Story:** STORY-002
**Feature:** tenant-audit-log
**Description:** AC-002.12–AC-002.15 (platform WP-11), master design "Change 2026-12-09 — KAN-531". Create the port
`vn.tsolve.platform.service.TenantAuditLog` (`void record(String action, String actor, Map<String, Object> detail)`,
user decision A). `TenantAuditLogImpl` (`@Service`, no `@Profile`): checks (bound Workspace, `AuditAction` name,
non-blank actor, JSON-serialisable detail) then one INSERT into `audit_log_entry` in its own `REQUIRES_NEW`
transaction — `actor_id` null, `actor_email` the actor, target type `WORKSPACE`, target id the bound Workspace id,
`details` the detail, `created_at` now UTC. `AuditAction.WORKSPACE_RESTORED`; a changeset replacing
`ck_audit_log_entry_action` with the current list plus `WORKSPACE_RESTORED`; the contract enum and the filter label
"Workspace restored". Test-first, test names with the AC ids; edge cases 39–44.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/TenantAuditLog.java`,
  `backend/src/main/java/vn/tsolve/common/audit/impl/TenantAuditLogImpl.java`
- Create: `backend/src/main/resources/db/changelog/changes/NNN-audit-workspace-restored.sql` (next free number at merge)
- Modify: `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java`,
  `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Modify: `frontend/openapi/tsolve-api.yaml`; generate only: `frontend/src/shared/api/generated/**`
- Modify: `frontend/src/features/audit-log/hooks/audit-filters.ts`
- Test: `backend/src/test/java/vn/tsolve/analytics/TenantAuditLogImplTest.java` (AC-002.13: edge cases 39–41),
  `backend/src/test/java/vn/tsolve/analytics/TenantAuditLogIT.java` (AC-002.12, AC-002.14: row columns, own
  transaction, two Workspaces, constraint accepts `WORKSPACE_RESTORED`; AC-002.15: the bean in a context with the
  `ops` profile), `frontend/src/features/audit-log/hooks/audit-filters.test.ts` (AC-002.14 label)
**Covers:** AC-002.12, AC-002.13, AC-002.14, AC-002.15
**Dependencies:** approved spec; `TenantContext.runIn` and the routing data source (on `main`). Platform Task 35 then
calls the port.
**Estimated size:** small
**Verification:** `sdd.ts trace dashboard-audit`; in `backend/`, `mvn verify`; in `frontend/`, format:check, lint,
typecheck, test, build, `generate:api` with no diff. Report before committing.

## Task 12: Issue Assist, Chatbot and Knowledge figures on the dashboard endpoint (KAN-549)

**Story:** STORY-006
**Feature:** issue-assist-figures
**Jira:** KAN-549 · branch `feat/KAN-549-dashboard-audit-issue-assist-figures`
**Description:** AC-006.1–AC-006.21, master design "Change 2026-12-11 — KAN-549". Contract first
(`KnowledgeDashboard` groups, `Rate`), then the service and repository reads, ports with stand-ins.
**Files:** `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**` (generated),
`backend/src/main/java/vn/tsolve/analytics/**`; tests in `backend/src/test/java/vn/tsolve/analytics/**`.
**Test:** unit tests per AC id (`_AC_006_n`); one IT for the SQL reads over real tables.
**Covers:** AC-006.1–AC-006.21
**Dependencies:** none (stand-ins for missing ports)
**Estimated size:** large

## Task 13: Nightly read model of Jira Issues and Chatbot deflection (KAN-549)

**Story:** STORY-007
**Feature:** dashboard-read-model
**Jira:** KAN-549 · same branch
**Description:** AC-007.1–AC-007.10: changeset for the three read-model tables, `TrackerIssueHistory` port with a
failing stand-in, the nightly tenant job on `worker`, the daily deflection count.
**Files:** `backend/src/main/resources/db/changelog/**`, `backend/src/main/java/vn/tsolve/analytics/**`; tests.
**Test:** unit tests per AC id; one IT (shared container) for a run that stores Issues and day counts, and a failed
Project keeping its rows.
**Covers:** AC-007.1–AC-007.10
**Dependencies:** Task 12 (shared read model types)
**Estimated size:** medium

## Task 14: Show the redesign figures with their formulas (KAN-549)

**Story:** STORY-008
**Feature:** dashboard-formulas-ui
**Jira:** KAN-549 · same branch
**Description:** AC-008.1–AC-008.11 in `features/knowledge-dashboard`, layout from variant C (chosen by the user on 2026-12-11): the four outcomes as one stacked bar, baseline-vs-now MTTR bars with hours saved as the headline, numerator ÷ denominator always visible, and the formula list in a collapse under each card — `harnessclaude/artifacts/assets/dashboard-audit/issue-assist-figures-variants.html#C`, built only from the T-Solve theme tokens and `shared/ui` cards.
**Files:** `frontend/src/features/knowledge-dashboard/**` (components, hooks, catalog, mocks, tests).
**Test:** component tests named with the AC ids.
**Covers:** AC-008.1–AC-008.11
**Dependencies:** Task 12 (contract)
**Estimated size:** medium

## Task 15: Count the review decisions of Update tickets as Solution outcomes (BUG-460, KAN-547)

**Story:** STORY-004
**Feature:** outcomes-update-source
**Jira:** KAN-547 · branch `fix/KAN-547-dashboard-update-outcomes`
**Description:** AC-004.8 (reworded 2026-12-16). In `DashboardRepository.findOutcomeCounts` the decisions part counts
the APPROVED, REJECTED and CHANGES_REQUESTED decisions on tickets of source `SOLUTION_FORM` or `UPDATE` (the reviewed
sources, `TicketSource.isReviewed`), and the imports part counts as approved by `created_at` only tickets of source
`JIRA_IMPORT`, `CSV` or `MANUAL`. Nothing else changes: per-day and per-Project rows, the approval rate and the
current Pending review and Expired counts stay as they are.
**Files:** `backend/src/main/java/vn/tsolve/analytics/repository/DashboardRepository.java`
**Test:** `backend/src/test/java/vn/tsolve/analytics/DashboardOutcomesIT.java`: a v2 Ticket of source UPDATE rejected in
the period counts one REJECTED on the review day and no APPROVED on its creation day
(`countsReviewDecisionsOfUpdateTicketsAndNoImport_AC_004_8_BUG_460`); the existing AC-004.8 tests keep passing.
**Covers:** AC-004.8
**Dependencies:** none
**Estimated size:** small

## Task 16: Show the snapshot time and consent reference of a restore (BUG-560, KAN-622)

**Story:** STORY-003
**Feature:** restore-summary
**Jira:** KAN-622 · branch `fix/KAN-622-dashboard-audit-restore-summary`
**Description:** AC-003.9 (2026-12-25). `AuditLogEntry` maps `details`; `AuditEntryMapper` builds `summary` for a
`WORKSPACE_RESTORED` entry and keeps `null` for any other action. The Audit Log screen already shows `summary`, so the
contract and the frontend do not change.
**Files:** `backend/src/main/java/vn/tsolve/analytics/entity/AuditLogEntry.java`,
`backend/src/main/java/vn/tsolve/analytics/mapper/AuditEntryMapper.java`
**Test:** `backend/src/test/java/vn/tsolve/analytics/AuditLogIT.java`
(`showsSnapshotTimeAndConsentReferenceOfARestore_AC_003_9_BUG_560`, and the cases with a missing value).
**Covers:** AC-003.1, AC-003.9
**Dependencies:** none
**Estimated size:** small

## Task 17: Show the dashboard to a Project Manager with no Department (BUG-608, KAN-651)

**Story:** STORY-004, STORY-005
**Feature:** manager-without-department
**Jira:** KAN-651 · branch `fix/KAN-651-dashboard-audit-manager-without-department`
**Description:** AC-004.16 (2026-12-26). `DashboardScope` takes a set of own Departments: the user's Department, else the
Departments of the Active Projects they manage. The page gives such a user the Department and Project choices that an
Admin already has, filled from the response.
**Files:** `backend/src/main/java/vn/tsolve/analytics/service/impl/DashboardScope.java`,
`backend/src/main/java/vn/tsolve/analytics/service/impl/DashboardServiceImpl.java`,
`backend/src/main/java/vn/tsolve/analytics/repository/DashboardRepository.java`,
`frontend/src/features/knowledge-dashboard/pages/KnowledgeDashboardPage.tsx`,
`frontend/src/features/knowledge-dashboard/components/DashboardFilters.tsx`, `frontend/openapi/tsolve-api.yaml`
**Test:** `DashboardIT`, `DashboardServiceImplTest` and `KnowledgeDashboardPage.test.tsx`, named with BUG-608.
**Covers:** AC-004.4, AC-004.5, AC-004.7, AC-004.13, AC-004.16, AC-005.4
**Dependencies:** none
**Estimated size:** small

## Task 18: Several own Departments and one Chatbot figure (KAN-676)

**Story:** STORY-004, STORY-005, STORY-006, STORY-007, STORY-008
**Feature:** dashboard-several-departments
**Acceptance criteria:** AC-004.4, AC-004.5, AC-005.4, AC-005.11, AC-006.13, AC-007.5, AC-007.7, AC-008.12
**Description:** A Project Manager gets the figures of all their own Departments and can choose one. The Chatbot deflection
counts the whole company for everyone: one row per day without a Department; older rows are summed.
**Files:**
- Modify: `analytics/repository/{Dashboard,DashboardReadModel}Repository.java`, `analytics/service/impl/{DashboardScope,DashboardServiceImpl}.java`, `frontend/src/features/knowledge-dashboard`
- Test: `DashboardServiceImplTest.java`, `DashboardReadModelIT.java`, `DashboardIssueAssistTest.java`, `KnowledgeDashboardPage.test.tsx`
**Dependencies:** identity Task 73
**Estimated size:** medium

## Task 19: Name the Target in the Audit Log (BUG-821, KAN-714)

**Story:** STORY-001, STORY-003
**Feature:** audit-target-name
**Description:** `GET /api/v1/audit-events` returns `resourceName`, looked up for the page of entries with one query per
target type (design, Change 2026-12-31). The Target column shows the readable type and the name.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/analytics/repository/AuditTargetNameRepository.java`
- Modify: `backend/src/main/java/vn/tsolve/analytics/{dto/AuditEntryResponse,mapper/AuditEntryMapper,service/impl/AuditLogServiceImpl}.java`,
  `frontend/openapi/tsolve-api.yaml` and the generated client, `frontend/src/features/audit-log/{pages/AuditLogPage.tsx,mocks/data.ts,mocks/handlers.ts}`
- Test: `AuditLogIT`, `AuditLogServiceImplTest` and `AuditLogPage.test.tsx`, named with BUG-821; the BUG-735 tests change with AC-001.18
**Covers:** AC-001.18, AC-003.1, AC-003.10
**Dependencies:** none
**Estimated size:** medium
