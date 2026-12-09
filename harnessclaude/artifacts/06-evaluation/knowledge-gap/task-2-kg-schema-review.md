---
module: knowledge-gap
feature: kg-schema
task: 2
verdict: pass
attempt: 2
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 2: Schema, entities, repositories and settings

## Summary
Attempt 2, commit `24f1845f` on top of `59f0a9a4` (PR 479). The changeset matches the master design Data Model, is
included after `073` and before the `053` installer, and has a single-line `--rollback` (no `$$`, no `-- Rollback`
comment). The guard policy comes from the installer; the IT checks RLS plus one PERMISSIVE ALL `tenant_guard` policy on
both tables in both tenant databases. Properties, yml and `.env.example` keys match the design. No logger and no
question text in any main class. All five attempt-1 findings are fixed; no new finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Columns, CHECKs, FK, UNIQUE (source_group, source_ref), generated `source_group`, 2 indexes as designed; `centre`, `vector`, `source_group` unmapped; entity has intention methods, no setters, no dead constructor. |
| Completeness | pass | Task 2's ACs (AC-001.5, 001.6, 001.9, 002.8, 006.6) each have a test; the lock is proven by `findByIdForUpdateLocksTopicRowUntilCommit`. |
| Correctness | pass | My run (`mvn verify`, selected classes, exit 0): KnowledgeGapPropertiesTest 16, GapVectorsTest 3, KnowledgeGapSchemaIT 5, 0 failures. |
| Integration | pass | Properties are picked up by `@ConfigurationPropertiesScan`; no other module touched. |

## Traceability
`sdd.ts trace knowledge-gap STORY-001 STORY-002 STORY-006` after the rename: the false marks on AC-002.2 and AC-006.1 are
gone (they belong to Tasks 6 and 12). Task 2's own ACs are covered; the other uncovered criteria belong to Tasks 4–15.

## Issues
Attempt 1, all fixed in `24f1845f`:
1. IT renamed to `mapsEntitiesAndTenantIsolation`, no AC-002.2 / AC-006.1 id.
2. Public constructor of `KnowledgeGapTopic` removed.
3. Extra finders and counters removed; the signal repository is now empty, the topic repository keeps `findByIdForUpdate`.
4. Lock test uses a second connection with `FOR UPDATE NOWAIT` (SQLState 55P03), then succeeds after commit.
5. AC id last in every test name.

Noted, not findings: no test that the yml keys and env names bind (only record defaults and `withPropertyValues`).

## Test Report
Run by me at 23:21 with `D:\apache-maven-3.9.9\bin\mvn.cmd -B -q verify -Dtest=KnowledgeGapPropertiesTest,GapVectorsTest
-Dit.test=KnowledgeGapSchemaIT`: exit 0, reports show 16 + 3 unit and 5 IT, 0 failures, 0 skipped.
