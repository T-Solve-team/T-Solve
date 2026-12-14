---
module: knowledge-gap
task: 21
feature: kg-web-live
date: 2026-12-14
verdict: partial
attempt: 1
reviewer: claude (live run)
---

# Task 21 — Web against the real API (kg-web-live)

The web app ran with `VITE_API_MOCKING=false` against a real backend, as Alice (Admin, Knowledge Manager), in the
dev Workspace `acme`. Staging (`bluefin`) was tried first, but it holds no Knowledge gap and none could be made:
`POST /api/v1/chatbot/answers` answers 503 `MSG06` because the AI server is unreachable, so no signal is stored.

## Setup

- Branch `docs/KAN-552-knowledge-gap-web-live` at `a11b74c1` (main). Backend `mvn spring-boot:run`, profile `dev`;
  Docker Compose project `kglive` (db, db-init, redis, keycloak, fake-google); frontend `vite` on `acme.localhost:5173`.
- Local only: the Keycloak client `tsolve-web` also allows the 5173 callback; the Workspace was set up with the
  team's Jira site; data inserted by SQL: Department "Customer Support", roles KNOWLEDGE_MANAGER and PROJECT_MANAGER on
  Alice, three Knowledge gaps (3, 1 and 2 signals; one with No Department), Project `KGT` in "Customer Support" and a
  Published Company-wide Solution "Reset a VPN token".

## Contract

`npm run api:pull` rewrites the whole YAML (the committed file is the hand-written contract; springdoc omits a 200
response when error responses are annotated, everywhere). The knowledge-gap operations were compared semantically
(paths, parameters, request bodies, the 200 schemas): they match. Differences are generator detail only — `int32` /
`int64` formats, `required` and `nullable` marks springdoc does not emit, `format: email` on `AssigneeOption.email`.
No code change is needed; the YAML was not changed.

## Results

| # | Check | Result | Evidence |
|---|-------|--------|----------|
| 1 | List, Open (AC-010.1, AC-010.2) | Pass — 3 rows, Department, status, counts | `01-km-list-open.jpg` |
| 2 | Department filter options and No Department (AC-010.3) | Pass — `?departmentId=none` → 1 row | `02-…`, `03-filter-no-department.jpg` |
| 3 | Detail with examples (AC-010.4) | Pass | `04-detail.jpg` |
| 4 | Rename (AC-010.5) | Pass — title saved in the database | `05-rename-dialog.jpg`, `06-renamed.jpg` |
| 5 | Close with a pasted Solution link (AC-010.6, AC-005.1) | Pass — Closed at / by and the Solution link shown | `07-…`, `08-closed-detail.jpg` |
| 6 | Close refused while the Solution is not openable | Pass — MSG_NEW_KG_3 (AC-005.1: only a Solution the caller can open) while the Project had no Active Department | No screenshot (the dialog error was read on screen) |
| 7 | Closed filter | Pass | `09-list-closed.jpg` |
| 8 | Assigned to me (AC-010.3) | Pass — gap assigned in the database shows alone (the Department select is greyed only while its lookup loads: `KnowledgeGapFilters` disables it on pending or error) | `11-assigned-to-me.jpg` |
| 9 | Assign (AC-004.x) | **Blocked** — `GET /knowledge-gaps/assignees` answers `[]` (no `KnowledgeGapAssignees` bean until `kg-adapter-identity`, waiting for identity AC-015.8). Same on staging, which has PM, KM and Resolver accounts. | `10-assign-no-assignees.jpg` |
| 10 | Solution picker search | Not shown locally — the Solution inserted by SQL is not in the search index and the AI server is absent | — |
| 11 | PM scope and an assignee who is not a KM | Not run — no second signed-in account in `acme`; covered by `GapScopeResolver` and the list/detail ITs | — |
| 12 | Second Workspace sees none | **Not testable in `dev`** — the dev profile connects as the owner role on one database, which skips the row policies; needs the Registry mode (staging) | — |

Staging, same day: list page loads for the Knowledge Manager (empty), Departments filter returns 4 Departments and
No Department, an unknown gap answers 404 `MSG04` and the page shows "No results found", `departmentId=abc` answers 400.

## Bugs

- BUG-469 (Low, Open): the shared `DataTable` reads "Total 1 items" for one row.

## Verdict

Partial. Everything a Knowledge Manager does except Assign works against the real API and the contract matches.
`kg-web-live` stays `in-progress` until Assign (after `kg-adapter-identity`) and the Workspace separation (on staging,
once its AI server answers) are run.
