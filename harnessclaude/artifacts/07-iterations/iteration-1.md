---
iteration: 1
start: 2026-10-17
end: 2026-10-30
demo: 2026-10-30
status: planned
---

# Iteration 1

## Goal

KAN-31: a Project Manager can import resolved tickets from a CSV file. The backend API and the OpenAPI contract are complete (module import-ticket-list, STORY-001..006).

The Report3 base: the module map, the web app foundation (`fe-foundation`), the backend foundation
(`be-foundation`) and the review flow (`ticket-review`), so feature modules start on the right model; the
Knowledge Chatbot screen on mocks (`chatbot`, KAN-48).

## Planned Deliverables

### fe-foundation

| Task | Assignee | Status |
|------|----------|--------|
| 1 · Five roles, multi-role session, logout, mock users, test helpers (KAN-59) | Trần Trung Hiếu | pending |
| 2 · Guards, landing page, Workspace Setup redirect, menus (KAN-60) | Trần Trung Hiếu | pending |
| 3 · Route map with the new screens as placeholders (KAN-61) | Trần Trung Hiếu | pending |
| 4 · Report3 message catalog and triage status tags (KAN-62) | Trần Trung Hiếu | pending |
| 5 · Frontend guidelines for Report3 (KAN-63) | Trần Trung Hiếu | pending |
| 6 · Placeholders only while a screen is not built (change request, KAN-71) | Trần Trung Hiếu | pending |
| 7 · Catalog synced to the System_Messages of 25/10; 9.3 Audit Entry Detail removed (KAN-204) | Trần Trung Hiếu | pending |
| 8 · Workspace from the Workspace site, central sign-in, MSG123, background header (KAN-206) | Trần Trung Hiếu | pending |
| 9 · Route tree chosen by host (Platform Console host) (KAN-207) | Trần Trung Hiếu | pending |
| 10 · Ids are UUID strings in the /me contract (KAN-205) | Trần Trung Hiếu | pending |

### be-foundation

| Task | Assignee | Status |
|------|----------|--------|
| 1 · Errors as ProblemDetail with a message code (fixes BUG-001) | Anh Tran Hai | pending |
| 2 · Five roles, deny-by-default security and CSRF | Anh Tran Hai | pending |
| 3 · The session endpoint `/me` | Anh Tran Hai | pending |
| 4 · Audit events (append-only, Testcontainers) | Anh Tran Hai | pending |

### chatbot

| Task | Assignee | Status |
|------|----------|--------|
| 1 · Ask a question and show the answer, with the API contract and mocks (KAN-71) | Trần Trung Hiếu | pending |
| 2 · Citations of an answer (KAN-73) | Trần Trung Hiếu | pending |
| 3 · Session conversations (KAN-72) | Trần Trung Hiếu | pending |
| 5 · Ids are UUID strings (KAN-205) | Trần Trung Hiếu | pending |

### platform

The platform spec changed on 4/11 (multi-tenant HLA, KAN-98) and the user must approve it again before any code. Tasks 3–5 also wait on Trần Hải Anh's answer about the
`workspaces` reshape changeset (design decision P1).

| Task | Assignee | Status |
|------|----------|--------|
| 1 · Local data plane: PostgreSQL roles and databases, Redis, Garage (KAN-94) | Trần Trung Hiếu | pending |
| 2 · Backend CI and images on GHCR (KAN-6, KAN-8, KAN-9) | Trần Trung Hiếu | pending |
| 3 · Registry database (KAN-98) | Trần Trung Hiếu | pending |
| 4 · WorkspaceCatalog (KAN-98) | Trần Trung Hiếu | pending |
| 5 · Tenant changelog, row guard, convention guard test (KAN-98) | Trần Trung Hiếu | pending |
| 6 · Tenant routing: TenantContext and `runIn` (KAN-99) | Trần Trung Hiếu | pending |
| 7 · Provisioning service (KAN-240) | Trần Trung Hiếu | pending |
| 8 · Invitation job queue (KAN-240) | Trần Trung Hiếu | pending |
| 9 · Ops script: create, suspend, reactivate a Workspace (KAN-240) | Trần Trung Hiếu | pending |
| 10 · Tenant Resolver of the web app and the isolation test (KAN-99) | Trần Trung Hiếu | pending |
| 11 · Local stack behind Caddy on `*.localhost` (KAN-94) | Trần Trung Hiếu | pending |
| 12 · Demo seed: the two Workspaces (KAN-97) | Trần Trung Hiếu | pending |
| 13 · Application VPS and the staging stack (KAN-10, KAN-11, KAN-12) | Trần Trung Hiếu | pending |
| 14 · Main Caddy, Cloudflare DNS, wildcard certificates (KAN-13, KAN-95) | Trần Trung Hiếu | pending |
| 15 · Deploy staging on merge with the smoke test (KAN-14, KAN-200) | Trần Trung Hiếu | pending |
| 16 · File storage per Workspace (KAN-96) | Đặng Nhật Minh | pending |
| 17 · Signed-URL route on a Workspace site (KAN-96) | Đặng Nhật Minh | pending |
| 18 · Link a Jira site to a Workspace (KAN-98) | Trần Trung Hiếu | pending |
| 19 · Forge Invocation Token verifier (KAN-105) | Trần Trung Hiếu | pending |
| 20 · Forge security chain on `api.` (KAN-105) | Trần Trung Hiếu | pending |
| 21 · Tenant Resolver of the Jira App and the lifecycle endpoint (KAN-101) | Trần Trung Hiếu | pending |
| 22 · AI VPS with Ollama behind WireGuard (KAN-203) | Trần Trung Hiếu | pending |

### search

Frontend only, on MSW mocks. Spec: `artifacts/03-modules/search/spec.md` · Design:
`artifacts/04-plans/search/iteration-1/design.md` (master: `artifacts/04-plans/search/design.md`).

| Task | Assignee | Status |
|------|----------|--------|
| 1 · Ticket List, 6.2 (KAN-227) | Trần Hải Anh | passing |
| 2 · Search Published tickets, 6.1 (KAN-145) | Trần Hải Anh | pending |
| 3 · Give Feedback popup, 8.1 (KAN-148) | Trần Hải Anh | pending |

### triage (added 2026-11-02)

Frontend only on MSW; the current iteration remains 1 in `progress.json` even though its
original date window has passed. Spec: `artifacts/03-modules/triage/spec.md`; active plan:
`artifacts/04-plans/triage/iteration-1/tasks.md`.

| Task | Assignee | Status |
|------|----------|--------|
| 1 · Suggestion History list and detail popup, 10.1–10.2 (KAN-149) | Trần Hải Anh | evaluating |
### ticket-repository (added 2026-11-07)

| Task | Assignee | Status |
|------|----------|--------|
| 1 · OpenAPI contract for Jira import and Drafts (KAN-45) | Đặng Nhật Minh | pending |
| 2 · Schema, entities, repositories, Project Jira key (KAN-45) | Đặng Nhật Minh | pending |
| 3 · Jira client — JiraIssueSource (KAN-45) | Đặng Nhật Minh | pending |
| 4 · Pull from Jira (KAN-45) | Đặng Nhật Minh | pending |
| 5 · Preview — Solutions and remove (KAN-45) | Đặng Nhật Minh | pending |
| 6 · Finish — publish the Tickets (KAN-45) | Đặng Nhật Minh | pending |
| 7 · Drafts (KAN-45) | Đặng Nhật Minh | pending |
| 8 · Web — Import Tickets Jira tab and Drafts (KAN-45) | Đặng Nhật Minh | pending |
| 9 · Web — Import Preview and popup (KAN-45) | Đặng Nhật Minh | pending |
| 10 · Trace and end-to-end check (KAN-45) | Đặng Nhật Minh | pending |

### project-integration (added 2026-11-12)

KAN-127, UC-16: test/add/reconnect a Jira Project and list the caller's Department Projects on screen 3.1. Spec: `artifacts/03-modules/project-integration/spec.md`; tasks: `artifacts/04-plans/project-integration/iteration-1/tasks.md`. Tracker Task 19 is the read dependency; D47's separate MSG48 catalog quick change precedes the screen.

| Task | Assignee | Status |
|------|----------|--------|
| tracker 19 · jira-project-read — Read a Jira project and statuses (KAN-127) | Đặng Tấn Bình | pending |
| 5 · project-done-statuses-schema — Preserve legacy settings as JSONB (KAN-127) | Đặng Tấn Bình | pending |
| 6 · project-connection-test — Connection test and prefill (KAN-127) | Đặng Tấn Bình | pending |
| 7 · project-create — Project, membership and audit transaction (KAN-127) | Đặng Tấn Bình | pending |
| 8 · project-reconnect — Reconnect the retained Project and manager membership (KAN-127) | Đặng Tấn Bình | pending |
| 9 · project-list — Own Department Projects (KAN-127) | Đặng Tấn Bình | pending |
| 10 · jira-integration-projects-table — Department, table and states (KAN-127) | Đặng Tấn Bình | pending |
| 11 · jira-integration-add-project — Test and Save popup (KAN-127) | Đặng Tấn Bình | pending |
### workspace (added 2026-11-11)

UC-12 Create Department. Spec: `artifacts/03-modules/workspace/spec.md`; plan: `artifacts/04-plans/workspace/iteration-1/tasks.md`.

| Task | Assignee | Status |
|------|----------|--------|
| 1 · Create Department API, Space and audit (KAN-120) | Đặng Tấn Bình | pending |
| 2 · New Department on Workspace Settings (KAN-120) | Đặng Tấn Bình | pending |

### wiki (added 2026-11-13)

UC-38 to UC-50. Spec: `artifacts/03-modules/wiki/spec.md`; plan: `artifacts/04-plans/wiki/iteration-1/tasks.md`. Tasks 6 and 9 wait for `FileStorage` (KAN-96).

| Task | Assignee | Status |
|------|----------|--------|
| 1 · View rule, tables and retrieval ports (KAN-170) | Đặng Nhật Minh | pending |
| 2 · Browse, search and read API (KAN-170) | Đặng Nhật Minh | pending |
| 3 · Wiki Home and Wiki Document screens (KAN-170, KAN-171) | Đặng Nhật Minh | pending |
| 4 · Folder API (KAN-166, KAN-172, KAN-174) | Đặng Nhật Minh | pending |
| 5 · Folder popup and actions (KAN-166, KAN-172, KAN-174) | Đặng Nhật Minh | pending |
| 6 · Upload API and download (KAN-167, KAN-168, KAN-169) | Đặng Nhật Minh | pending |
| 7 · Indexing job (KAN-169) | Đặng Nhật Minh | pending |
| 8 · Upload Documents screen (KAN-167, KAN-168) | Đặng Nhật Minh | pending |
| 9 · Trash API (KAN-173, KAN-175 to KAN-177) | Đặng Nhật Minh | pending |
| 10 · Delete button and Trash tab (KAN-173, KAN-175 to KAN-177) | Đặng Nhật Minh | pending |
| 11 · Space permissions API (KAN-163 to KAN-165) | Đặng Nhật Minh | pending |
| 12 · Permissions tab (KAN-163 to KAN-165) | Đặng Nhật Minh | pending |

## Order — feedback first

1. fe-foundation Task 7 (KAN-204): catalog synced to System_Messages of 25/10; 9.3 Audit Entry Detail removed.
   You see: the screens on mocks show the 25/10 message texts; the Audit Entry Detail route is gone.
2. fe-foundation Task 10 + chatbot Task 5 (KAN-205), one PR: ids are UUID strings. You see: the same screens on
   mocks, with UUID ids in `/me` and the chatbot data.
3. fe-foundation Task 8 (KAN-206): workspace from the Workspace site, central sign-in, MSG123, background header.
   You see: sign-in from a Workspace site in the browser, on mocks.
4. fe-foundation Task 9 (KAN-207): route tree chosen by host. You see: the Platform Console host opens its own
   routes.
5. identity plan (design + tasks for STORY-001..003; each slice contract + mocks + screen first). You see: the
   plan, for review.
6. identity slices: My Profile (KAN-160) → Log out (KAN-106) → Login / landing (KAN-103, KAN-104); the backend
   after each screen. You see: each screen on mocks first, then on the real API.
7. platform Task 6 TenantContext and `runIn` (KAN-99); unblocks Đặng Nhật Minh's Task 16. You see: its tests.
8. platform Task 2 backend CI and images on GHCR (KAN-6, KAN-8, KAN-9). You see: CI checks on PRs and images on
   GHCR.
9. After Phase 1 (about 2026-10-28): platform Tasks 1 → 3 → 4 → 5 → 7 → 8 → 9 → 10 → 11 → 12 → 13 → 14 → 15, then 16 → 17, 18 → 19 → 20 → 21, and 22 (after 13). You see: after Task 12 the
   local stack with the two demo Workspaces in a browser; after Task 15 the staging stack; after Task 17 a signed-URL
   download; after Task 21 the Jira App calls; after Task 22 the AI VPS.
10. Iteration 2: platform Tasks 23–26.

### import-ticket-list
- import-ticket-list Tasks 1–12 (`artifacts/04-plans/import-ticket-list/iteration-1/tasks.md`): contract, schema, parser, validator, ProjectAccess stub + ProblemDetail errors, upload, preview rows, controller + template, confirm, cleanup job, performance check, retire the old snapshot import

## Demo Script

### platform
1. `mvn verify`: the tenant tests pass on Testcontainers as the application user — a native `SELECT` in Workspace A
   returns no row of B, and `ALTER TABLE … DISABLE ROW LEVEL SECURITY` is refused.
2. `docker compose up`: `curl -H 'Host: nosuch.localhost' localhost/api/v1/me` → 404 MSG151; on a seeded site
   `<site>.localhost` → 401 MSG07.
3. Merge to `main`: the `cd-staging` run shows pull, migrate, up, seed and the smoke test green;
   `https://<site>.staging.tsolve.io.vn` opens with a valid certificate (after basic auth); `https://www.staging…` → 404.
4. `infra-checks` workflow from a hosted runner: only 22/80/443 are open on the application VPS.

### fe-foundation
1. Mock mode: pick "Project Manager + Knowledge Manager" in the dev user switcher → lands on Review Queue; the menu
   shows the PM items, then Wiki and Knowledge Chatbot.
2. Pick "Employee" → lands on the Knowledge Chatbot placeholder; opening `/review-queue` shows the 403 page (MSG08).
3. Pick "Admin" with the Workspace not set up → sent to 2.1 Workspace Setup.
4. Log out → Login; signing in as another user shows nothing of the first one.

### import-ticket-list
1. Swagger UI as a stub Project Manager: download the CSV template.
2. Upload a file mixing valid rows, a duplicate ID, a missing Symptoms and a too-long title → preview counts + MSG30, error rows paged.
3. Remove one valid row, then Confirm → MSG32 (created / skipped); the tickets are in `ticket` as PUBLISHED with APPROVE decisions; the Import Batch is COMPLETED.
4. Upload the same file again → those IDs now fail with MSG31.
5. Upload a Windows-1258 file → MSG27; an 11 MB file → MSG28.

### be-foundation
1. `mvn verify` in `backend/`: every AC test passes, including the database tests on a Testcontainers PostgreSQL.
2. Run the backend; `curl /api/v1/me` with no session → 401 `application/problem+json` with `code` MSG07;
   `curl /actuator/health` → UP.
3. In `psql`, `UPDATE audit_event …` and `DELETE FROM audit_event` → refused (append-only).

### chatbot
1. Mock mode, "Employee": lands on Knowledge Chatbot with an empty "New conversation".
2. Ask "How do I connect to the VPN from home?" → answer with [1] a Wiki document link and [2] "Solution from a
   ticket"; Show expands the Solution.
3. Ask "Who won the match?" → MSG109. Ask an expense question → its Wiki citation shows MSG110.
4. New conversation, ask about leave; the list shows both, newest first; reopen the VPN one and ask a follow-up.
5. Reload → the conversations are still there. Log out and sign in again → none.

### search
1. Mock mode, "Ticket Resolver": open Ticket List → 20 tickets, Updated newest first; type "vpn" and press Enter,
   pick Department IT and status Published → the list narrows; reload → same list; sort by Title.
2. Open Search → empty results area; type "vpn" and press Enter → ranked cards with "N% helpful" (none on a ticket
   without Feedback); pick Source "Jira import" and a Resolved date range → results update; "zzz" → MSG04.
3. The popup has no screen until 5.5 Ticket Detail mounts it: `npm run test -- GiveFeedbackModal` runs its
   tests — Send with nothing → MSG01; Helpful, a comment, Send → MSG26.

### triage
1. Mock mode, Project Manager: open Triage History, filter to one managed Project, Solved and a date range; the list and URL match.
2. Open a result: the popup shows the full suggestion, Ticket source count, available Wiki links and reporter answer. Open a result without a suggestion: the popup shows a dash and No answer.
3. Open the route as an Employee: MSG08; a forged unmanaged Project or issue key returns no data.

### project-integration

1. Run `mvn verify` in `backend/`: migration IT upgrades legacy VARCHAR and NULL using the shared PostgreSQL server, with no range constraint; connection/create/reconnect/list ITs prove own-Department/Workspace scope, Jira outside the write transaction, one winner per race, membership preservation and complete membership/audit rollback. Existing Active-key lookup finds the committed public id.
2. Mock mode, sign in as Project Manager `manager@acme.test` and open Jira Integration. Confirm read-only IT Operations and the Projects table (including Removed OLD). Add project, enter a new key such as `NEW127`, Test connection → MSG47; settings are prefilled with Done-category ids and review range 3. Select a non-Done status if desired, Save → MSG05, popup closes and the new Active row appears through refreshed GET.
3. Add `SUP`, Test connection → MSG49 below Project key with the owning Department. Add `MISSING`, Test connection → corrected MSG48 inline (the service account Browse advice). Neither adds a row. A failed Save keeps entered settings; key edit hides tested settings.
4. Add `OLD`, Test connection → MSG47 with stored settings (or documented fallback), Save → MSG05/200; the same Project ID becomes Active, with existing members retained. Inspect backend IT evidence for replacement-manager and rollback cases, since the basic mock demo uses the same PM.
5. Demonstrate a held request prevents double click, edits and dismissal, and idle Cancel/reopen clears the form. Admin-only keeps the placeholder; Employee gets the existing MSG08 route guard. This is an MSW journey: real browser CSRF/Workspace binding and gateway Bearer support are separate prerequisites; stored statuses still need the GBR-04 Jira App follow-up. The external DDL owner updates its done_status line to JSONB.
### workspace
1. `mvn verify` in `backend/`: `DepartmentCreationIT` shows one Department, Space and audit entry per create; MSG43 for Active, Deleted, case-only and concurrent duplicates; and a rollback when the audit write fails.
2. Mock mode, Admin, Workspace Settings: New Department, Save empty shows MSG01; an existing name such as `it` shows MSG43; a new name closes the popup with MSG05. In mock mode the table does not gain the row; `WorkspaceSettingsPage.test.tsx` proves the refresh.

### wiki
1. `mvn verify` in `backend/`: `WikiAccessIT` shows who sees which Space and document (manager, own Department, Department and user permissions, deactivated user, Company-wide only for AI Solution Suggestion).
2. Mock mode, Employee: Wiki Home shows the Company-wide view, the viewable Spaces, a folder tree and search; a document opens with Download.
3. Mock mode, Knowledge Manager: create a folder (MSG85, MSG86 on errors), upload two files (MSG88, MSG89, MSG90 rows, MSG95), delete a document (MSG100, MSG101), restore it from the Trash tab (MSG102), grant and remove a Department (MSG106, MSG107 on the own Department).

## Actual Outcomes
<!-- filled at end of iteration, split by module -->

## Retro Notes
<!-- what went well, what to improve -->

## KAN-153 audit log addition — approved 2026-10-31

One feature, `audit-log`, implements the frontend-only Audit Log (STORY-001) with MSW and the proposed
OpenAPI contract. Plan: artifacts/04-plans/dashboard-audit/iteration-1/tasks.md. Demo: sign in as Admin,
open Audit Log, search Actor email, combine action/date filters, paginate and retry a failed query.
Backend recording and production tenant isolation are not part of this deliverable.

## KAN-162 SMTP delivery addition — approved 2026-11-06

The active HarnessClaude iteration adds one Worker feature, `review-notification-smtp` (STORY-001).
See [the task](../04-plans/worker/iteration-1/tasks.md). Run the backend integration tests to demonstrate
both messages in the local SMTP fixture. Worker job wiring and retries follow the queue work.

## KAN-119 workspace setup and settings addition — 2026-11-12
- Module `workspace`, tasks 1–8 of `artifacts/04-plans/workspace/iteration-1/kan-119/tasks.md`: Workspace table and token
  cipher, tracker service account check, Jira site rule and interim linker, Setup/read API, update API, service account
  for tracker, screens 2.1 and 2.2 (company information only).
- Demo: first Admin sign-in opens 2.1 with MSG60 → enter company, `https://<site>.atlassian.net`, service account →
  User List; 2.2 shows the read-only site and lets the Admin change the name or token.

## KAN-552 knowledge-gap addition — planned 2026-12-09 (awaiting approval)
- Module `knowledge-gap`, tasks 1–24 of `artifacts/04-plans/knowledge-gap/iteration-1/tasks.md`: contract, schema and
  settings, ports with fail-closed defaults, signal store and listeners, grouping on the worker, list / detail / assign / notify /
  close / reopen / rename / hand-over, the Dashboard count, and the Knowledge gaps screen (MSW first, then the real API).
  Open decisions OD1–OD8 in `artifacts/04-plans/knowledge-gap/iteration-1/design.md` were all decided by the user on 09/12 (recommended options).
- Demo: publish a Chatbot and an Issue gap event in two Workspaces → topics appear per Department on
  `/knowledge-gaps`; assign one (bell: "Knowledge gap assigned to you"), close it by a Wiki page, publish 3 more similar
  signals within 14 days → it reopens and the assignee is told; a Project Manager of another Department gets 404 on its
  link.
