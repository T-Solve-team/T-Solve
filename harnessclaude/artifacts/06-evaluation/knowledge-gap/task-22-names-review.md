---
module: knowledge-gap
feature: kg-adapter-identity
task: 22
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 22 (Department-names half): kg-adapter-identity

## Summary
`KnowledgeGapDepartmentNamesAdapter` is a pure delegate from `GapDepartmentNames` to identity's `DepartmentNames`, in the `integration` package like the assignees adapter (#564). With it both halves of `kg-adapter-identity` exist. No blocking findings.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-003.1 needs the Department name of each topic; Deleted Departments are now named instead of dropped. GapPortsBootIT proves the real wiring: the adapter is the single `GapDepartmentNames` bean, and active + Deleted names return with an unknown id omitted. |
| Completeness | pass | Adapter, unit test and boot IT are in. |
| Correctness | pass | KnowledgeGapDepartmentNamesAdapterTest 2/2, GapPortsTest 12/12, GapPortsBootIT 4/4, 0 failures. |
| Integration | pass | See impact below. |

Impact of GapPorts using the adapter instead of the active-only fallback (GapPorts.java:76-88): the only behaviour change is that a DEACTIVATED/DELETED Department now resolves to its name (AC-003.1). Callers: KnowledgeGapQueryServiceImpl:232 and :310 (list/detail names; both still fall back to the managed-Department names, then "") and GapGroupingServiceImpl:152 (a Deleted Department now yields a name where it yielded null). Visibility (AC-003.2) uses project/role scope, not names, and is unchanged. The fallback in GapPorts is dead code in production now but is still covered by GapPortsTest; harmless.

## Traceability
`sdd.ts trace knowledge-gap STORY-003`: AC-003.1 covered by GapPortsTest, KnowledgeGapQueryServiceImplTest, KnowledgeGapControllerTest, KnowledgeGapDepartmentNamesAdapterTest, GapPortsBootIT. Test names carry the id (`_AC_003_1`).

## Issues (informational, non-blocking)
1. GapGroupingServiceImpl:152 — now receives Deleted Department names; confirm that is intended for grouping (no test asserts it). No fix needed if OD5-A means it.
2. KnowledgeGapDepartmentNamesAdapterTest is mock-only; real delegation is covered by GapPortsBootIT, which is enough.

## Test Report
Reviewer run: unit tests exit 0; `GapPortsBootIT` and `DepartmentNamesIT` via failsafe exit 0. Developer's local run: 316 tests, 0 failures. Full verify (spotless) not re-run.
