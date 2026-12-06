---
module: platform
feature: catalog-company-name
task: 27
verdict: pass
attempt: 1
date: 2026-12-06
reviewer: tsolve-code-reviewer
---

# Review: platform — Task 27: Company name and first Admin in the catalog; count and list every Workspace

## Summary
Diff `main...feat/KAN-520-platform-catalog-company-name` (PR #420) matches Task 27. C003, `WorkspaceSummary.companyName`, `findAll()`, `countByStatus()` and the adopt script follow the spec. No blocking finding. Developer verify (3631 unit tests, 32+32 ITs, registry-adopt.test.sh) and GitHub CI were taken from the card and not re-run.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | C003: nullable add, backfill from site_name, NOT NULL, CHECK char_length(btrim) 1-200, first_admin_account_id UUID NULL, unique index on google_domain in one changeset (rolls back on duplicates). findAll orders by lower(company_name), site_name, both statuses. countByStatus seeds an EnumMap with 0 for both. |
| Completeness | pass | AC-001.17, AC-001.35, AC-004.30 covered; AC-004.18 kept (no connection field in WorkspaceSummary; IT extended). Edges #93, #94 tested. No scope creep (other changes are fixture/constructor follow-ups). |
| Correctness | pass | Per card: unit and IT runs green, CI green. |
| Integration | pass | Interface in spec matches `WorkspaceCatalog`; calls bind no Workspace (IT asserts with and without a bound tenant). |

## Traceability
AC-001.17 (RegistryChangelogIT, registry-adopt.test.sh), AC-001.35 (same), AC-004.18 and AC-004.30 (WorkspaceCatalogIT) each show a test.

## Issues (non-blocking)
1. RegistryRepository.java countByStatus: fills a map from inside a RowMapper that returns null and calls `.list()`. Works, but reads oddly; iterate the returned rows instead.
2. C003-registry-company-name.sql: backfill copies site_name with no length guard; a site_name over 200 characters fails the CHECK loudly (acceptable). Edge #93 test asserts only `google_domain` in the failure text (decision Q2 A).

## Test Report
Not re-run (card forbids the full verify). See the card's developer result and `gh pr checks 420`.
