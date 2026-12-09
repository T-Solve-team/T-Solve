---
module: knowledge-gap
feature: kg-schema
task: 2
verdict: fail
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 2: Schema, entities, repositories and settings

## Summary
Range `e320f057..HEAD` (PR 479). The changeset matches the master design Data Model line for line, is included after
`073` and before the `053` installer, has a single-line `--rollback` (no `$$`, no `-- Rollback` comment), and the guard
policy comes from the installer (the IT checks RLS plus one PERMISSIVE ALL `tenant_guard` policy on both tables in both
tenant databases). Properties, yml and `.env.example` keys match the design. No logger and no question text in any main
class. No blocking defect in the production code. Verdict is fail only because two ACs are credited to a test that does
not test them (the trace gate is falsely green), plus one dead and misleading constructor. All fixes are small.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Columns, CHECKs, FK, UNIQUE (source_group, source_ref), generated `source_group`, 2 indexes as designed; `centre`, `vector`, `source_group` unmapped; entity has intention methods, no setters. |
| Completeness | fail | AC-002.2 and AC-006.1 are shown covered by an entity-mapping test (issue 1); the lock is never shown to lock (issue 4). |
| Correctness | pass | Unit 19/19 (`backend/target/surefire-reports`), `KnowledgeGapSchemaIT` 4/4 (`target/failsafe-reports`); the reports are newer than the last code edit. I could not re-run: `mvn` is not on the PATH of this shell. |
| Integration | pass | Properties are picked up by `@ConfigurationPropertiesScan`; no other module touched. |

## Traceability
`sdd.ts trace knowledge-gap STORY-001 STORY-002 STORY-006`: 7/24. Task 2's own ACs AC-001.5, 001.6, 001.9, 002.8, 006.6 are
genuinely tested; AC-002.2 and AC-006.1 show ✓ only through the mislabeled test (issue 1). The other 15 ✗ belong to
Tasks 4–15 (listeners, grouping, reopen), not to this task.

## Issues
1. MEDIUM `KnowledgeGapSchemaIT.java:214` — `AC_002_2_AC_006_1_mapsEntities…` tests entity mapping, tenant isolation and
   intention methods, not "join at >= threshold" (AC-002.2) or the reopen rule (AC-006.1). It makes `trace` show both
   as covered and hides the gap until Tasks 6 and 12. Fix: rename it without those AC ids (Tasks 6 and 12 cite them).
2. MEDIUM `KnowledgeGapTopic.java:88-97` — the public constructor takes an `id` on a `@GeneratedValue` field and cannot
   persist anything: `centre` is NOT NULL and unmapped, so a JPA `save` fails at runtime. Topics are created by native
   SQL (design) and no test uses the constructor. Dead and misleading (AGENTS §9). Fix: remove it until a task needs it.
3. LOW `KnowledgeGapTopicRepository.java:21-26`, `KnowledgeGapSignalRepository.java:11` — `countByStatus`,
   `countByStatusAndDepartmentIdIn`, `findByDepartmentIdAndAssigneeIdAndStatus`, `findByTopicIdOrderBy…` are not in
   Task 2's list and have no caller. Fix: keep `findByIdForUpdate` now; add the rest in the tasks that use them.
4. LOW `KnowledgeGapSchemaIT.java:244-251` — the test calls `findByIdForUpdate` but never proves `PESSIMISTIC_WRITE`
   (design: a Close and a reopen run one after the other). Fix: while one transaction holds the row, a second one's
   `SELECT … FOR UPDATE NOWAIT` (or `lock_timeout`) must fail.
5. LOW test names (`KnowledgeGapPropertiesTest.java:22,40,46,71,78`, `GapVectorsTest.java:11,28,42`,
   `KnowledgeGapSchemaIT.java:69,143,172,214`) — the AC id is the prefix; AGENTS §2 puts it last
   (`rejectsEditWhenPublished_AC_003_2`; 2618 tests use that form, 242 the prefix). Fix: `…_AC_002_8`.

Noted, not findings: no test that the yml keys and env names bind (only record defaults and `withPropertyValues`);
`GapVectors.literal` uses `Float.toString` (can emit `1.0E-5`, which pgvector accepts) but no test uses a tiny component.

## Test Report
Unit: KnowledgeGapPropertiesTest 16, GapVectorsTest 3, 0 failures. IT: KnowledgeGapSchemaIT 4, 0 failures. Taken from
the developer's fresh reports; not re-run (no `mvn` in this shell).
