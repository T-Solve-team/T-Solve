# Handoff: Issue Assist redesign — spec work packages

Date: 05/12/2026 · Product owner (PO): Hiếu · Source of truth: `02-discovery/issue-assist-redesign.md` (the brief)

## 1. Goal

Every module touched by the Issue Assist redesign gets an **approved spec** (and, for modules already approved, a
design and tasks) so that implementation can run in parallel. One person = one work package = **one module**, in its
own Claude session, on its own branch.

## 2. State today

| Done (spec approved 05/12) | Version |
|----------------------------|---------|
| ticket-repository — STORY-011..013 | 7d3b93cc |
| ticket-review — STORY-016..019 | 2667ec04 |
| triage — STORY-006..010 | de790503 |
| tracker — STORY-016..021 | bfa439c4 |

Shared inputs, read-only for every work package:
- the brief `02-discovery/issue-assist-redesign.md` (problem, 107 user stories, implementation decisions,
  "Modules touched", testing seams, out of scope);
- the glossary `03-modules/glossary.md`;
- ADRs `docs/adr/0004` (review-first, Needs update, Update Solution), `0005` (one-way sync, no write-back),
  `0006` (Platform Console returns);
- the four approved specs above — their **"Required from other modules"** tables are the contracts the other modules
  must provide (section 5).

## 3. Step 0 — before anyone starts (PO)

1. Commit the shared inputs and the four approved specs on `docs/KAN-499-harnessclaude-issue-assist-specs-base` (Jira KAN-499) and push it — done 05/12.
2. Every work package branches **from that branch** (not from `main`):
   `docs/KAN-<m>-<module>-issue-assist-spec`, one Jira issue per work package.
3. Fill in the owner column of section 4 and create the Jira issues.

## 4. Work packages

Owners = the module's owner in its `module.md` (for `tracker` and `import-ticket-list`, whose `module.md` names none, the
assignee of the module's Jira issues); new modules chosen by the PO on 05/12. Jira issue per WP: see the table in section 9.

All packages of one wave run in parallel. Wave A has no dependency between packages: where a module needs another,
the consumer already declared the port with a stand-in, and the provider adopts that name (section 5).

### Wave A — change an existing spec (HarnessClaude Change Mode, steps 1–4)

| WP | Module | What changes (from the brief) | Must provide (contracts) | Owner |
|----|--------|------------------------------|--------------------------|-------|
| WP-01 | jira-app | Issue Panel: Possible duplicate, outcome, review feedback; Ask T-Solve unchanged | — (consumes tracker `IssueOutcomes`, triage) || Đặng Tấn Bình |
| WP-02 | ai | Draft on resolve with the no-draft cases (story 30), merge suggestion at similarity ≥ 0.9 (32), secret/PII scan (33); batch AI fill for import | a batch "AI fill" operation that `import-ticket-list` calls || Trần Hải Anh |
| WP-03 | import-ticket-list | AI fill on the preview (background batch per preview); "N AI-drafted rows not opened" warning | — (consumes WP-02) || Đặng Nhật Minh |
| WP-04 | search | One Solutions screen merging search, list and "mine"; Solution scope and Needs update warning in results | — || Trần Hải Anh |
| WP-05 | chatbot | "Create issue" only for users matched to a Jira account; questions without a source become Knowledge gap signals | — (publishes gap events for WP-13) || Trần Hải Anh |
| WP-06 | dashboard-audit | The Dashboard numbers and formulas of the brief (solved automatically, Closed for no response, handed to a person, MTTR, MTTR reduction, Needs update count); settle the "changed since approval" state from #275 first | — || Trần Hải Anh |
| WP-07 | project-integration | Project Detail fields: Assist on/off, confidence threshold (0.50–0.95, default 0.7), automatic closing (on/off, X, Y with X ≥ 2, X + Y ≤ 40), default Resolver, the four Needs update thresholds; Project discovery and activation; hand-over | `AssistSettings` (triage), `AutoCloseSettings` + `ProjectResolvers` (tracker), `NeedsUpdateThresholds` (ticket-review) || Đặng Tấn Bình |
| WP-08 | workspace | Working hours (hours, weekdays, time zone; default 08:00–17:00 Mon–Fri Asia/Ho_Chi_Minh) in setup and settings; Suspended state readable | `WorkingHours`, "is Suspended" (tracker) || Đặng Tấn Bình |
| WP-09 | identity | Jira user / role / group sync; Resolver and Project Manager roles per Project as the other specs use them | users and roles for `ProjectResolvers` (with WP-07) || Phạm Tùng Dương |
| WP-10 | wiki | Confluence as a Knowledge source: a linked Space is read-only, read from Confluence | — || Đặng Nhật Minh |
| WP-11 | platform | Sign-up, approval, Workspace table, suspend/reactivate, Grafana, Operator Audit; tenant metrics labelled by Workspace | `WorkspaceProvisioning` shared with WP-12 || Trần Trung Hiếu |

### Wave A — new spec from scratch

| WP | Module | What | Owner |
|----|--------|------|-------|
| WP-12 | platform-console | Status `decomposed` → **plan** skill: write the full spec (ADR-0006); calls `WorkspaceProvisioning` from WP-11 || Đặng Tấn Bình |
| WP-13 | knowledge-gap | Status `decomposed` (module.md written 05/12) → **plan** skill: write the spec. Topics from Chatbot questions without a source and Issues without a suggestion, joined at similarity ≥ 0.8, reopened on 3 new signals in 14 days; listens to gap events of `chatbot` and `triage` | Trần Trung Hiếu |
| WP-14 | notification | Status `decomposed` (module.md written 05/12) → **plan** skill: write the spec. In-app bell and list, action emails through the `worker` outbox; `NotificationService` implements the "tell a person" ports of tracker, ticket-review and ticket-repository; settle the shared event table with dashboard-audit, ticket-review and tracker (TR8 `issue_assist_event`) | Phạm Tùng Dương |

### Wave B — design and tasks for the approved modules (Change Mode step 5)

Can start right after step 0, in parallel with wave A.

| WP | Module | What | Owner |
|----|--------|------|-------|
| WP-15 | ticket-repository | design.md + tasks.md for STORY-011..013; `sdd.ts feature … pending` || Đặng Nhật Minh |
| WP-16 | ticket-review | design.md + tasks.md for STORY-016..019 || Phạm Tùng Dương |
| WP-17 | triage | design.md + tasks.md for STORY-006..010 || Trần Hải Anh |
| WP-18 | tracker | design.md + tasks.md for STORY-016..021 || Đặng Tấn Bình |

## 5. Contracts between packages

- The **consumer names the port** (already done in the four approved specs). The provider uses that exact name and
  shape in its "Exposed by this module" section; if it needs a different shape, it tells the PO and the consumer's
  owner instead of changing it silently.
- Pairs that must agree on one contract while both are being written — talk once at the start:
  WP-02 ↔ WP-03 (batch AI fill), WP-07 ↔ WP-09 (who owns Project roles), WP-11 ↔ WP-12 (`WorkspaceProvisioning`),
  WP-05 and WP-17 ↔ WP-13 (gap event shape), WP-14 ↔ WP-06, WP-16, WP-18 (shared event table).

## 6. Rules for every session (quality bar)

1. Start the session by reading `harnessclaude/skill.md`, `manifest.yaml`, `progress.json`, then this handoff, the
   brief, the glossary and the ADRs. Change only `harnessclaude/artifacts/03-modules/<your module>/`.
2. **Do not edit shared files**: the brief, the glossary, ADRs, other modules' specs, `artifact-index.md`. A needed
   change goes in the PR description under "Proposed shared changes"; the PO applies it.
3. **No guessing.** A value or rule the brief does not give → `[NEEDS CLARIFICATION: …]`, then ask the PO one
   question at a time with 2–3 options and a recommendation, before writing that part.
4. Every new or changed acceptance criterion: an id `AC-<story>.<n>` (never reuse a removed id), EARS form, a failure
   path (IF … THEN) for every WHEN story, one testable statement. Glossary terms only (Solution, Issue, Reporter,
   Resolver, Needs update…; never "ticket" for a Solution in prose).
5. One Changelog row per change, with the reason and "user decision dd/mm" where the PO decided.
6. `bun harnessclaude/hooks/sdd.ts check <module>` passes with no error before review.
7. **Review before approval**: open a PR to the base branch; the PO reads the spec diff (`sdd.ts diff <module>`);
   only after the PO agrees, run `sdd.ts approve <module>` (the PO confirms) and commit `approvals.json` with it.
8. Git: team rules (README "Branching and conventions"): header `docs(<module>): … (KAN-<m>)`, body
   `STORY-…`, trailer `Co-Authored-By:`; never `--no-verify`, never force-push, never merge into `main`.
9. Expected conflicts only in `harnessclaude/approvals.json`, `events/events.jsonl` and `progress.json`; resolve by
   keeping both sides' entries.

## 7. Definition of Done per work package

- [ ] Spec (or design + tasks for wave B) covers every item of its row in section 4
- [ ] Every port listed under "Must provide" is in "Exposed by this module" with the consumer's name
- [ ] No `[NEEDS CLARIFICATION]` left; PO answers recorded in the Changelog
- [ ] `sdd.ts check` clean; PO reviewed; approved; committed; PR open to the base branch

## 8. Prompt to start a session

```
Work package WP-<nn>: <module> — Issue Assist redesign.
Read harnessclaude/skill.md, manifest.yaml, progress.json, then
harnessclaude/artifacts/02-discovery/issue-assist-spec-handoff.md (sections 4–7 are your rules),
the brief issue-assist-redesign.md, 03-modules/glossary.md and docs/adr/0004–0006.
Write the spec change for <module> only, following HarnessClaude Change Mode.
Ask me open decisions one at a time (2–3 options + recommendation) before writing them.
Stop after `sdd.ts check` passes and show me the diff for review.
```

## 9. Jira issues (created 05/12/2026)

Branch of each package: `docs/KAN-<n>-<module>-issue-assist-spec` from the base branch.

| WP | Jira | Module | Owner |
|----|------|--------|-------|
| WP-01 | KAN-500 | jira-app | Đặng Tấn Bình |
| WP-02 | KAN-501 | ai | Trần Hải Anh |
| WP-03 | KAN-502 | import-ticket-list | Đặng Nhật Minh |
| WP-04 | KAN-503 | search | Trần Hải Anh |
| WP-05 | KAN-504 | chatbot | Trần Hải Anh |
| WP-06 | KAN-505 | dashboard-audit | Trần Hải Anh |
| WP-07 | KAN-506 | project-integration | Đặng Tấn Bình |
| WP-08 | KAN-507 | workspace | Đặng Tấn Bình |
| WP-09 | KAN-508 | identity | Phạm Tùng Dương |
| WP-10 | KAN-509 | wiki | Đặng Nhật Minh |
| WP-11 | KAN-510 | platform | Trần Trung Hiếu |
| WP-12 | KAN-511 | platform-console | Đặng Tấn Bình |
| WP-13 | KAN-512 | knowledge-gap | Trần Trung Hiếu |
| WP-14 | KAN-513 | notification | Phạm Tùng Dương |
| WP-15 | KAN-514 | ticket-repository (design + tasks) | Đặng Nhật Minh |
| WP-16 | KAN-515 | ticket-review (design + tasks) | Phạm Tùng Dương |
| WP-17 | KAN-516 | triage (design + tasks) | Trần Hải Anh |
| WP-18 | KAN-517 | tracker (design + tasks) | Đặng Tấn Bình |
