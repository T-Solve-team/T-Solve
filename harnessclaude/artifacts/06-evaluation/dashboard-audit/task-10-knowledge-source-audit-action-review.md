---
module: dashboard-audit
feature: knowledge-source-audit-action
task: 10
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer (independent subagent)
iteration: 1
currentIteration: 1
---

# Review: dashboard-audit — Task 10: knowledge-source-audit-action

## Summary

Located through squash `16a07474` (PR #431), judged on `main` (`e320f057`). AC-002.16 requires
`KNOWLEDGE_SOURCE_CHANGE` in the database constraint, the contract's enum and as the label "Knowledge source change"
in the Audit Log action filter, and target type `WIKI_SPACE` accepted.

- `AuditAction.java:17` has `KNOWLEDGE_SOURCE_CHANGE`.
- Changeset `060-audit-knowledge-source-change.sql` drops and re-adds `ck_audit_log_entry_action` with the previous 13
  values plus the new one, with a rollback that restores the old list; registered in `db.changelog-master.xml:83`.
  The later changesets `071` and `072` (other modules' tasks) rebuild the constraint and both keep
  `KNOWLEDGE_SOURCE_CHANGE`, so the current constraint still accepts it.
- `frontend/openapi/tsolve-api.yaml:4577` and generated `auditAction.ts` list the value; `audit-filters.ts:18` labels
  it "Knowledge source change". `ACTION_LABELS` is `Record<AuditAction, string>`, so the compiler forces the label.
- `target_type` is `VARCHAR(50) NOT NULL` with no constraint (changeset 018), so `WIKI_SPACE` is accepted; the IT stores one.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | An entry with action `KNOWLEDGE_SOURCE_CHANGE` and target type `WIKI_SPACE` is stored and read back (`AuditLogEntryIT.storesKnowledgeSourceChangeOnWikiSpace_AC_002_16`); the DB constraint is the real one (Testcontainers + Liquibase). |
| Completeness | pass | AC-002.16 has a backend test (`AuditLogEntryIT`) and a frontend label test (`audit-filters.test.ts`); contract, generated model and constraint all updated. |
| Correctness | pass | PR #431 CI green (all backend shards, frontend-checks, frontend-tests 1-4, gitleaks, pr-title); `main` CI green. Constraint list is an exact superset of the old list; rollback restores it. |
| Integration | pass | Contract enum, generated TypeScript and filter label match the Java enum. Wiki AC-009.16 can write the action (no further change needed). Time zone default of AC-004.2/004.3 unchanged, as the task states. |

## Traceability

```
  ✓ AC-002.1   AuditServiceImplTest, AuditLogEntryIT
  ✓ AC-002.2   AuditServiceImplTest, AuditLogEntryIT
  ✓ AC-002.3   AuditServiceImplTest, AuditLogEntryIT
  ✓ AC-002.4   AuditLogEntryIT
  ✓ AC-002.5   AuditLogEntryIT
  ✓ AC-002.6   AuditLogEntryIT
  ✓ AC-002.7 .. AC-002.10   AuditRecordingIT
  ✓ AC-002.11  AuditLogEntryIT
  ✗ AC-002.12, AC-002.13, AC-002.14, AC-002.15   no test under this module's paths (other tasks, KAN-531, not judged here)
  ✓ AC-002.16  backend/src/test/java/vn/tsolve/analytics/AuditLogEntryIT.java
  ✗ AC-002.17  no test under this module's paths (another task, not judged here)
trace dashboard-audit (STORY-002): 12/17 acceptance criteria have a test
```

Covered by this task: AC-002.16 only, which is traced (`AuditLogEntryIT`; the frontend label test also names it). The five
untested criteria are outside this task.

## Issues

None blocking. Observation: the review of the 060 changeset cannot show the final constraint alone; the current list
lives in `072`. Not a defect of this task.

## Assumptions made

- AC-002.16 says "target type WIKI_SPACE SHALL be accepted". Because `target_type` has no constraint, I judged the
  IT that stores a `WIKI_SPACE` entry as sufficient evidence; no allow-list exists to extend.
- The enum on `main` also has `SOLUTION_UPDATE` and `ASSIGN_UPDATE` while AC-002.17 names `SOLUTION_VERSION_CHANGE` and
  `UPDATE_ASSIGNED`. That belongs to AC-002.17 (another task), so I did not judge it, but the owner should reconcile it.

## Test Report

Tests not run locally (user rule). Verified on CI: PR #431 checks all pass; `main` CI green. See
`task-10-knowledge-source-audit-action-test-report.md`.
