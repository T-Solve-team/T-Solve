---
module: notification
feature: pr-524 (needs-update-batch)
task: KAN-557
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
---

# Review: notification — PR #524 (KAN-557), Needs update notices read in batches

Range: `origin/main...HEAD` (1 commit, 3d5875a6). Verdict: APPROVE. No blocking findings; 3 informational.

## Summary
`NeedsUpdateNoticesImpl.of` replaces 3 queries per Ticket with 3 queries per call. The result is the same as before for every case asked about. Judged by reading and the card's run (unit 4445, ITs 58); I did not re-run Maven.

## Query comparison

| New query | Replaces | Same result? |
|-----------|----------|--------------|
| `TicketRepository.findProjectKeys` (`TicketRepository.java:~70`) | `findProjectKey` (`:46`) | Yes |
| `TicketRepository.findProjectManagerIdsByProjectIds` (`:~88`) | `findProjectManagerIds` (`:54`) | Yes |
| `TicketDecisionRepository.findNewestNeedsUpdateReasons` (`:~78`) | `findNewestNeedsUpdateReason` (`:61`) | Yes |

- **Id forms (BUG-213).** The old `where public_id = :id or lpad(to_hex(project_id),32,'0')::uuid = :id` is split into two branches joined by UNION, each with the same predicate and `in (:ids)`. The row's `projectId` is the id form that matched, i.e. the exact value the Ticket stores, so `projectKeys.get(ticket.getProjectId())` finds it for either form. Two Tickets of one Project with different id forms both resolve. The manager query keeps the same `join project p on p.public_id = m.project_id` in both branches as the old one.
- **Duplicates.** UNION removes duplicate (project, key) and (project, user) rows; the old manager list was put into a `HashSet` anyway. The old key query returned `Optional` and would throw on 2 rows; the new one uses `putIfAbsent`, so it is more tolerant, never different where the old one worked.
- **Ties in `decided_at`.** The `not exists` clause is copied unchanged (`n.decided_at > d.decided_at or (equal and n.ticket_decision_id > d.ticket_decision_id)`), correlated on `n.ticket_id = d.ticket_id`. At most one row per Ticket can survive because the id breaks the tie. A null `decided_at` behaves as before (the comparison is unknown in both).
- **Newest decision not NEEDS_UPDATE.** The `d.decision = 'NEEDS_UPDATE'` filter and the `not exists` over all decisions of the Ticket are kept, so an older NEEDS_UPDATE shadowed by a newer decision of another type yields no row, and the reason stays null, as before.
- **Null reason / null key.** Old: `Optional` of a null column is empty, `.orElse(null)` gives null. New: rows with null feedback / key are skipped, `map.get` gives null. Same. A null `ticket.getProjectId()` gives null key and no managers in both (old `= null` matched nothing; new skips it, and `get(null)` on a `HashMap` / `emptyMap` is safe).
- **Empty input collection.** `of` returns `List.of()` when no Ticket is NEEDS_UPDATE, and skips the project queries when `projectIds` is empty. `needsUpdateIds` is non-empty at the third call. No query runs with an empty `in ()`. `findAllById` with empty ids is unchanged.
- **Order.** The output follows the `findAllById` result filtered by status, the same stream as before. The maps are lookups only, so order does not depend on query row order. The manager set is now `Set.copyOf` (immutable; null users are filtered earlier); the old one was a mutable `HashSet`. The only reader is `NeedsUpdateNotifier`.
- **Column types.** `as "projectId"` (quoted alias) matches the camel-case getter; `lpad(...)::uuid` and `public_id` both return `uuid`, as in the `HistoryRow` projections already in this module.
- **Event.** `TicketsNeedUpdateEvent` now does `List.copyOf` and `requireNonNull(movedAt)`. The only publisher (`TicketTransitions.java:38`) passes `move`'s `ids` (never null, no null elements, non-empty) and its `at`, which the PR 520 review showed is a real instant. Behaviour changes only for null input.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | PASS | Same notices as before for all cases above. |
| Completeness | PASS | Only `NeedsUpdateNoticesImpl` is switched. The old queries stay because `SolutionNotifier:57,78` and `UpdateAssignedNoticesImpl:28` still use them. |
| Correctness | PASS (not re-run by me) | Card gives unit 4445, ITs 58 pass. New tests in `NeedsUpdateNoticesImplTest`, `TicketReportApiIT`, `NeedsUpdateNotifierTest`, `TicketsNeedUpdateEventTest` cover the batch, both id forms and the shadowed reason. |
| Integration | PASS | Internal interface only; no REST or OpenAPI change. |

## Traceability
Refactor with no acceptance criterion change; the existing Needs update notice criteria (see the PR 520 review) still apply. No new AC.

## Issues

Informational (does not block):
- `TicketRepository.java:~70-100`, `TicketDecisionRepository.java:~78` — `backend/AGENTS.md:118-119` says "native SQL only for pgvector / full-text"; three more native queries are added. They are needed (`to_hex` / `::uuid` cast of the legacy id, as the old ones), but note in the PR that the exception is BUG-213. Fix: PR note or short comment.
- `NeedsUpdateNoticesImpl.java:~85-100` — `putIfAbsent` hides a data problem the old `Optional` query would have thrown on. Harmless for a notice. Fix: none needed.
- `TicketRepository.java:~62,~78` — projection interfaces are nested in the repository, consistent with `HistoryRow`. Fix: none needed.

## Test Report
Not re-run by the reviewer (the card states unit 4445, ITs 58 pass, and the task said not to run Maven ITs). `git status` was clean at 3d5875a6, so no code changed after that run.
