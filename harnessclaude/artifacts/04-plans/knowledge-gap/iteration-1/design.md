---
module: knowledge-gap
iteration: 1
date: 2026-12-09
---

# Design: knowledge-gap — Iteration 1

Master: `artifacts/04-plans/knowledge-gap/design.md`
Spec: `artifacts/03-modules/knowledge-gap/spec.md` (approved; not edited by this plan)

## Open decisions — all decided (user decision 09/12)

Eight questions, all answered by the user on 09/12: every recommendation was accepted (OD1-A, OD2-A, OD3-A,
OD4-C, OD5-A, OD6-A, OD7-A, OD8-A). Each section keeps its options and recommendation as the record. None of the
chosen options edits the spec.

### OD1 — The two gap events do not exist on `main` — decided

**Decided: option A (user decision 09/12).** The options below are kept as the record.

`ChatbotKnowledgeGapEvent` (chatbot AC-018.1–018.6) and `TriageKnowledgeGapEvent` (triage AC-011.1–011.3) are
specified but not in the code: chatbot and triage publish no event at all (checked on `main` `28a33fa6` and every
remote branch). Both are owned by Trần Hải Anh.

- **A) This module adds the two records now** — exactly as the specs declare them, in
  `vn.tsolve.chatbot.answer.event` and `vn.tsolve.triage.event`, with no publishing code. The listeners and the
  AC-001.1 / AC-001.2 tests use the real types; chatbot and triage later add only `publishEvent(…)`. Trần Hải Anh is
  told on the PR. Cost: two small files in another owner's package.
- B) Wait for chatbot WP-05 and triage STORY-011 to merge first; Tasks 5 and the signal parts of Task 6's IT are blocked
  until then.
- C) Build an internal `GapSignalService` only and let the chatbot / triage owners write the listeners in their
  modules. Cost: AC-001.1 / AC-001.2 tests move to their modules; the "neither calls this module" rule of module.md
  becomes "they call it" — a module.md / spec change.

**Recommendation: A.** No waiting, no contract change, and the records are fixed by the specs, so there is nothing to
guess.

### OD2 — `ProjectRoles` (card) or `ProjectMembershipLookup` (spec) for the scope — decided

**Decided: option A (user decision 09/12).** The options below are kept as the record.

The card asks the scope rules to use identity `ProjectRoles`. The approved spec names
`ProjectMembershipLookup.findProjects(userId)` with `roleInProject` `PROJECT_MANAGER` (AC-003.2, AC-008.1).
`ProjectRoles` answers per Project (`projectManagers(projectId)`, `isProjectManager(account, project)`); this module
needs "the Departments of the Projects a user manages", which only `findProjects` gives in one call (with
`departmentId`). Both read the same identity rows.

- **A) Follow the spec: `ProjectMembershipLookup.findProjects`** for AC-003.2 and AC-008.1–008.3.
- B) Use `ProjectRoles` — needs a list of Projects per Department, which no port offers; spec change.

**Recommendation: A.** It is what the approved spec says and needs no new port.

### OD3 — A signal whose job was never queued stays ungrouped forever — decided

**Decided: option A (user decision 09/12).** The options below are kept as the record.

AC-001.7 logs an ERROR when queueing fails (Jobs database down, or a process with neither the worker nor
`TSOLVE_WORKER_WEB_JOBS_ENABLED`). The signal is stored, but no job ever groups it, and AC-002.9 hides ungrouped
signals. The spec has no catch-up.

- **A) Accept it for iteration 1** (spec as written): the ERROR line is the only trace; local dev must run with the
  worker or web-jobs flag to see topics.
- B) Add a recurring worker job that queues `knowledge-gap.group` for signals ungrouped for more than N minutes
  (like `search`'s `EmbeddingCatchUpJob`) — spec change (a new criterion in STORY-002), one more task.
- C) When no queue exists, group in-process right after the store (dev convenience) — spec change (AC-001.3 says a
  worker job).

**Recommendation: A** now, B as a change request if staging shows lost signals. Staging runs both flags, so a loss
needs the Jobs database to be down at the moment of a signal.

### OD4 — How the Close dialog finds the Solution or Wiki page to link — decided

**Decided: option C (user decision 09/12).** The options below are kept as the record.

AC-005.1 / AC-010.6 take `linkType` and `linkId`, but the spec gives the web app no way to find an id. Existing
endpoints: `GET /api/v1/search/tickets` (roles Ticket Resolver, Project Manager — not a Knowledge Manager alone) and
`GET /api/v1/wiki/documents/search` (every signed-in user).

- A) Search only: the dialog searches Solutions with `search/tickets` and Wiki documents with
  `wiki/documents/search`; a Knowledge Manager without PM / TR sees only the Wiki tab.
- B) Paste a link only: the user pastes a T-Solve link (`/tickets/<id>` or `/wiki/documents/<id>`); the app reads the
  type and id from it; the server checks it (`MSG_NEW_KG_3`).
- **C) Both: search where the user's roles allow it, plus "Paste a link"** for anything else.

**Recommendation: C.** Every closer can close (a KM pastes a Solution link), with search for the common case. No spec
change: the server contract stays `linkType` + `linkId`. The tab and field labels ("Solution", "Wiki page", "Paste a
link") are not in the spec — the user confirms them with this answer.

### OD5 — The Department name of a topic whose Department is no longer Active — decided

**Decided: option A (user decision 09/12).** The options below are kept as the record.

The list and detail return `department {id, name}` (AC-003.1). A Project Manager's own Departments come with names
from `findProjects`; for a Knowledge Manager the only name source on `main` is identity's
`UserListService.departments()`, which returns **Active** Departments only. A Department deleted after its topics were
made has no name there; the spec puts "moving topics of a Department that is deleted" Out of Scope but does not say how
they are shown.

- **A) identity gains a read of names including Deleted Departments** (`departmentNames(Set<UUID>)`, a small method in
  identity, which the user co-owns); knowledge-gap uses it for every name. Until it exists, a declared port
  `GapDepartmentNames` whose inline default (no bean) is `UserListService.departments()`.
- B) Topics of a non-Active Department are left out of lists, detail, the Departments filter and the counts — spec
  change (AC-003.2, AC-009.1/009.2).
- C) Store the name on the topic when it is created (`department_name` column) — spec change (Interface Contracts
  table) and a stale name after a rename.

**Recommendation: A.** No spec change; the name is always current; the identity method is one query.

### OD6 — Which Departments `GET /knowledge-gaps/departments` offers a Knowledge Manager — decided

**Decided: option A (user decision 09/12).** The options below are kept as the record.

AC-003.7: "the Departments of AC-003.2 the user may filter by, by name, and No Department only for a Knowledge
Manager". For a Project Manager these are the Departments of the Projects they manage; for an assignee, the
Departments of the topics assigned to them. For a Knowledge Manager, who sees every topic, the spec does not say
whether that is every Department or only those with topics.

- **A) Every Active Department** (plus No Department), whether or not it has a topic — a stable filter list.
- B) Only the Departments that have at least one topic (plus No Department) — a shorter list that changes as topics
  arrive; also covers a Deleted Department that still has topics.

**Recommendation: A**, union with the Departments of the topics assigned to the user and, for a PM, their managed
Departments; ordered by name.

### OD7 — Where `GapSolutionLinks` lives (conflict with ticket-repository's plan) — decided

**Decided: option A (user decision 09/12).** The options below are kept as the record.

This spec declares `GapSolutionLinks` in `vn.tsolve.knowledgegap.service` ("consumer names the port", handoff §5);
wiki's spec agrees for `GapWikiLinks` (`vn.tsolve.knowledgegap.service.GapWikiLinks`). ticket-repository's approved
plan, Task 40 (`solution-uses`), creates `T/service/GapSolutionLinks.java` in `vn.tsolve.ticket.service` — a second
interface with the same name.

- **A) Keep the spec: the interface in `vn.tsolve.knowledgegap.service`**. ticket-repository's Task 40 does not
  create its own `GapSolutionLinks`; its Solution read is wired to this port as OD8 decides. Đặng Nhật Minh is told;
  it is a one-line change to his Task 40.
- B) Use ticket-repository's interface and drop this module's. This is a spec change here (Interface Contracts), and
  knowledge-gap would then depend on ticket-repository, which module.md does not list.

**Recommendation: A.** It matches both specs.
**Merge order:** knowledge-gap Task 3 (the port interfaces only) goes in its own small PR and merges first. Under
OD8-A this rule binds only the **adapter author** (knowledge-gap Tasks 22–24): an adapter is written after Task 3 and
after the owner's read it calls. ticket-repository Task 40, the wiki plan and the identity plan do **not** implement
a knowledge-gap port and are not ordered by it; Task 40 only drops its own `T/service/GapSolutionLinks.java` and
exposes its Solution read under its own name. (Under OD8-B the rule would bind Task 40 itself.)

### OD8 — Who implements the ports: the owner modules, or adapters in `vn.tsolve.integration` — decided

**Decided: option A (user decision 09/12).** The options below are kept as the record.

The spec says identity, ticket-repository and wiki "implement" `KnowledgeGapAssignees`, `GapSolutionLinks` and
`GapWikiLinks` (identity AC-015.8, ticket-repository AC-014.6, wiki AC-001.13). `module-map.md` has no arrow from those
three modules to `knowledge-gap`; all three are upstream of it (identity directly; ticket-repository and wiki through
search, triage and chatbot). A class in `vn.tsolve.identity`, `vn.tsolve.ticket` or `vn.tsolve.wiki` that implements a
`knowledgegap.service` interface makes that module depend on knowledge-gap. That is a module-level cycle, which
`backend/AGENTS.md` §1 forbids.

- **A) Adapters in `vn.tsolve.integration`**, e.g. `integration/TicketGapSolutionLinks implements GapSolutionLinks`.
  Each calls the owner's own service (ticket-repository's Task 40 read, wiki's view check, identity's Account search).
  The owners expose those reads in their own packages; no module imports `knowledgegap`. This is the rule notification
  design D1 already uses ("bridges that would create a reverse dependency"). No spec text changes: "implements" is met
  through the owner's service.
- B) The owners implement the interfaces directly, as the specs read literally. `module-map.md` then gains arrows
  `knowledge-gap → identity / ticket-repository / wiki` and the graph is no longer acyclic. That needs a decompose
  change approved by the user.
- C) Move the three interfaces to `vn.tsolve.common` (as workspace's `WorkingHours` in `vn.tsolve.common.workspace`).
  No cycle, but it is a `common/` change and a spec change (the package named in Interface Contracts).

**Recommendation: A.** It keeps the graph acyclic, follows the existing bridge pattern, and needs no spec edit. Each
owner is told which read their adapter calls.

## Tell teammates

- **Trần Hải Anh** (chatbot, triage), OD1: knowledge-gap Task 5 adds the records `ChatbotKnowledgeGapEvent` and
  `TriageKnowledgeGapEvent` exactly as your specs declare them, with no publishing code. Your side adds only
  `publishEvent(…)` (chatbot AC-018.1, triage AC-011.1).
- **Đặng Nhật Minh** (ticket-repository), OD7 and OD8: Task 40 drops its `T/service/GapSolutionLinks.java` and keeps the
  Solution read (AC-014.6) under ticket-repository's own name. knowledge-gap Task 23's adapter calls that read.
- **identity owners** (Phạm Tùng Dương, Trần Trung Hiếu), OD5 and OD8: knowledge-gap Task 22 waits for two identity
  reads in identity's own package. The first is the Account search for PM, TR and KM (AC-015.8). The second is
  Department names including Deleted ones.
- **wiki owner** (Đặng Nhật Minh), OD8: knowledge-gap Task 24 waits for a read of the title of a Wiki document the
  Account can view (AC-001.13), in wiki's own package.

## Scope of iteration 1

Iteration 1 implements the whole module: STORY-001 to STORY-010, Tasks 1–24 in `tasks.md` (22–24: the OD8-A adapters). Every section of the
master design applies unchanged — architecture, signal sources, data model, grouping, scope rules, REST API, ports and
fail-closed port defaults, notifications, hand-over, dashboard count, configuration, jobs, frontend, key decisions K1–K10, file
structure, edge cases 1–40 and the builder check. Read the master; this file only adds the open decisions and marks
the scope.

## Key technical decisions for this iteration

K1 advisory lock per Workspace · K2 pgvector `<=>` nearest topic, ties by `created_at` · K3 `avg(vector)` centre ·
K4 `ON CONFLICT DO NOTHING` dedupe on a generated `source_group` · K5 `TenantJobService` or `WebJobQueue` · K6
module events + `integration/KnowledgeGapNotifier` · K7 vectors stay in SQL · K8 `GapWorkspaceZone` default
Asia/Ho_Chi_Minh · K9 JPQL subquery for "signals of the last 30 days" · K10 = OD1. Details and alternatives: master
design, "Key Decisions".

## Dependencies on other modules

| Needed | Owner | On `main` | Until it ships |
|--------|-------|-----------|----------------|
| `ChatbotKnowledgeGapEvent` published (chatbot AC-018.1) | chatbot, Trần Hải Anh | No | Record per OD1; no Chatbot signals in a running system |
| `TriageKnowledgeGapEvent` published (triage AC-011.1) | triage, Trần Hải Anh | No | Record per OD1; no Issue signals |
| `ProjectHandedOver` | identity | Yes | — |
| `ProjectMembershipLookup`, `AccountDirectory` | identity | Yes | — |
| `KnowledgeGapAssignees` (identity AC-015.8) | identity | No | No bean: no assignee found, every assignment 400 MSG06 |
| `GapSolutionLinks` (ticket-repository AC-014.6, its Task 40) | ticket-repository, Đặng Nhật Minh | No | No bean: every Solution link `MSG_NEW_KG_3`; OD7 |
| `GapWikiLinks` (wiki AC-001.13) | wiki, Đặng Nhật Minh | No | No bean: every Wiki link `MSG_NEW_KG_3` |
| `WorkingHours` (workspace AC-018.1) | workspace, Đặng Tấn Bình | No | `GapWorkspaceZone` default Asia/Ho_Chi_Minh |
| `TenantJobService`, `TenantJobHandler`, `WebJobQueue` | worker | Yes | — |
| `NotificationService.notify`, `KNOWLEDGE_GAP_ASSIGNED`, `KNOWLEDGE_GAP_REOPENED`, target `KNOWLEDGE_GAP`, link `/knowledge-gaps/<id>` | notification | Yes | — |
| `KnowledgeGapTopics` consumer (dashboard-audit AC-006.15) | dashboard-audit, Trần Hải Anh | No (consumer side) | This module ships the interface; dashboard-audit wires it |
| Paths, menu entry, catalog `MSG_NEW_KG_1`–`4`, route table | fe-foundation, Trần Trung Hiếu (FE Lead review) | No | Added by Task 16 with FE Lead review |
| Issue Assist detail path `/issue-assist/<key>` (triage AC-012.3) | triage | No route on the web app yet | `paths.issueAssistDetail` added by Task 16; the link 404s until triage builds the page |
