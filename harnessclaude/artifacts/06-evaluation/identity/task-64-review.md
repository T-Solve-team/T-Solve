---
module: identity
feature: department-names-read
task: 64
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
iteration: 2
---

# Review: identity — Task 64: department-names-read

## Summary
`DepartmentNames`/`DepartmentNamesImpl` plus `UserListRepository.namesByPublicIds` meet every clause of AC-015.11 and AC-015.6. Range 9e53c041..68c2832d. No blocking findings.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Any status incl. DELETED (SQL has no status filter); unknown ids omitted; null/empty/only-null set -> `Map.of()`; unbound Workspace -> `tenantScope.currentWorkspaceId()` is called first, even for a null/empty set (DepartmentNamesImpl.java:22-24); read-only (SELECT, `@Transactional(readOnly = true)`); no id logged. |
| Completeness | pass | All AC-015.11 clauses and AC-015.6 are covered by tests (below). |
| Correctness | pass | DepartmentNamesImplTest 3/3, DepartmentNamesIT 3/3 (real databases, two tenants), 0 failures. |
| Integration | pass | Bean shape `Map<UUID,String> names(Set<UUID>)` matches the spec contract and knowledge-gap's `GapDepartmentNames`; identity does not depend on knowledge-gap. |

Tenant isolation: database-per-Workspace via TenantScope routing. The IT seeds the same public id in both tenants with different names and checks each Workspace sees only its own. SQL is a named-parameter `IN (:ids)` with a bound list, no concatenation; an empty list never reaches the query.

## Traceability
`sdd.ts trace identity STORY-015`:
- AC-015.6: covered (incl. DepartmentNamesImplTest)
- AC-015.11: DepartmentNamesImplTest.java, DepartmentNamesIT.java

Test names carry the AC ids (`_AC_015_11`, `_AC_015_11_AC_015_6`).

## Issues (informational, non-blocking)
1. UserListRepository.java:117 — `@Transactional(readOnly = true)` sits on a repository; backend/AGENTS.md puts transaction boundaries on `service/impl`. Fix: move it to `DepartmentNamesImpl.names` after the Workspace check.
2. DepartmentNamesImpl.java:25-35 and UserListRepository.java:119-123 — null ids are filtered twice. Harmless; drop one.
3. DepartmentNamesIT — the "logs no id" check can only fail if the code logs, which it never does; acceptable.

## Test Report
Reviewer run: `mvn test -Dtest=DepartmentNamesImplTest,KnowledgeGapDepartmentNamesAdapterTest,GapPortsTest` exit 0; failsafe `DepartmentNamesIT,GapPortsBootIT` exit 0 (3/3 and 4/4). Developer's local run: 316 tests across identity + knowledge-gap, 0 failures. Full verify (spotless) not re-run.
