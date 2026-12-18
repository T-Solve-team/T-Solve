---
module: notification
feature: module (all 10 features)
task: KAN-557
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
---

# Review: notification — whole-module evaluation (KAN-557)

## Summary

All 50 acceptance criteria have a test that names them, the module's backend tests (106) and frontend tests (96) pass,
frontend `typecheck` and `lint` pass, and each criterion I checked against the code on `main` is implemented. Two
Medium findings remain, both with a workaround and neither a Critical/High: BUG-459 (known, open) and a new one
(BUG-468 proposed, see below). Verdict **pass**, on condition that the user decides both before the module goes to
`completed` (fix now, or accept and keep them open).

Scope read: spec, module.md, design, the 9 existing task/PR reviews, `backend/.../vn/tsolve/notification/**`, the
sender bridges in `vn/tsolve/{integration,ticket,identity,project}`, and `frontend/src/features/notifications/**`.
Full `mvn verify` and the full frontend suite were not run (the card limits the run to the module's tests); the
frontend vitest run covered the notification feature, the route table and the event-stream transport.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-001.1–008 behave as the spec says in code: store per distinct Active recipient, after-commit write in own transaction, dedupe by event key, validation order (empty set first), 255-char title cut with "…", failure logged without ids/text, SSE with 25 s heartbeat, `pg_notify` with account ids only, retention job per Workspace, 401/404/400 mapping. One gap: Knowledge gap links (Finding 2) |
| Completeness | pass | 50/50 criteria traced; no criterion without implementation except the two findings; `.env.example:232` has `NOTIFICATION_RETENTION_DAYS=90`; the nine sender classes call `NotificationService` (DoD stand-ins replaced) |
| Correctness | pass | Backend 106 tests, 0 failures/errors/skips; frontend 96 tests in 6 files, 0 failures; typecheck and lint exit 0 |
| Integration | pass with findings | Interfaces match the spec (`notify` signature, 6 endpoints, channel `notification_changed`, table). The bridge of Issue Assist drops blank-key notices (BUG-459); the Knowledge gap link stays disabled although its screen shipped (Finding 2) |

## Traceability

`bun harnessclaude/hooks/sdd.ts trace notification` → **50/50 acceptance criteria have a test** (AC-001.1–001.8,
002.1–002.10, 003.1–003.9, 004.1–004.4, 005.1–005.10, 006.1–006.3, 007.1–007.6). No criterion without a test.
Informational line of the tool: `ids in tests but not in the spec: AC-016.2, AC-016.4, AC-018.2, AC-020.4, AC-020.5`
— these are ids of other modules named in sender tests or comments (for example `NotificationSenderPortsIT.java:1108`,
"assignee rules of AC-018.2"); not a defect.

Check of what the tests assert, not only their names, for the criteria with a known weakness:

| AC | Test checks it? |
|----|-----------------|
| AC-005.9 | Renderer test checks the email without "Open in Jira" for a blank key. The bridge never reaches the renderer for a blank key (BUG-459); `NotificationSenderPortsIT` asserts only "no email queued" there |
| AC-004.4 | `NotificationLinks.test.tsx:139` asserts "no link for a Knowledge gap" — the test is green, but it now locks in behaviour that AC-004.1 contradicts (Finding 2) |

## Issues

Ranked. No Critical, no High.

### Medium

1. **BUG-459 (known, open, not re-logged)** — `backend/src/main/java/vn/tsolve/integration/IssueAssistNotificationBridge.java:46-52`:
   with a blank or null Jira issue key the bridge logs and returns, so no notification and no email exist, while
   AC-005.9 says the email is still composed without "Open in Jira". Needs a spec decision (skip, or send with a
   fallback target) before code changes; the spec is also unclear because an Issue target is identified by the key
   (spec "Targets and links"), so a blank key leaves no target id (AC-001.5 would throw). Suggested spec fix: reword
   AC-005.9 to say a blank key means no notification is sent and drop "or the issue key is blank" from the email
   condition, or name the fallback.

2. **BUG-468 (new; row text below — not appended to `docs/bug-log.md`, see Notes)** —
   `frontend/src/features/notifications/components/notification-text.ts:29-34` (`TARGETS_WITHOUT_SCREEN`) and
   `NotificationLinks.test.tsx:139`: Knowledge gap notifications (KNOWLEDGE_GAP_ASSIGNED, KNOWLEDGE_GAP_REOPENED) show
   as plain text and are not marked read on click, but the screen exists (`paths.knowledgeGapDetail`,
   `features/knowledge-gap/routes.ts`, `KnowledgeGapDetailPage`, registered in `app/router/feature-routes.ts:37`).
   AC-004.4 applies only "before the knowledge-gap module is built"; AC-004.1 requires navigation to
   `/knowledge-gaps/<uuid>`. The code comment itself says to remove the entry when the screen ships.
   Fix: make `TARGETS_WITHOUT_SCREEN` empty, update the AC-004.4 test to expect the link and the read mark, then
   reword AC-004.4 through a spec change.

### Low

3. `backend/.../notification/dto/NotificationLinks.java:11-17` and `frontend` link use — the target id is placed in the
   path without URL encoding. Today it is a Jira key or a UUID, so no exposure; encode it if a sender ever passes a
   free-form id.
4. `NotificationEmailRenderer.java:30` — the email time uses the stand-in zone `Asia/Ho_Chi_Minh` with the fixed text
   "(GMT+7)" instead of the Workspace time zone (AC-005.3 "in the Workspace's time zone"). The spec accepts the
   stand-in ("`WorkingHours`, stand-in"); track it so the label does not stay wrong once the Workspace zone is served.

## Test Report

See `module-test-report.md`: backend 106 tests (unit 35, integration 71), 0 failed; frontend 96 tests, 0 failed;
typecheck and lint pass.

## Notes

- BUG-468 was appended to `docs/bug-log.md` by the main session (the reviewer's edit guard blocked a shell write):
  `docs/bug-log.md`, and no edit tool was available to me. The main session should append this row at the bottom of
  `docs/bug-log.md` (next free id on `main` is BUG-468; highest is BUG-467):

  `| BUG-468 | 2026-12-14 | Claude review (tsolve-code-reviewer, notification module evaluation, KAN-557) | Review | Phạm Tùng Dương | frontend · features/notifications/components/notification-text.ts (TARGETS_WITHOUT_SCREEN), NotificationLinks.test.tsx | Medium | A Knowledge gap notification shows without a link and is not marked read on click, although the Knowledge gap detail screen has shipped (/knowledge-gaps/:gapId). AC-004.4 covers only a target with no screen yet; AC-004.1 now applies. | Open the bell or /notifications with a KNOWLEDGE_GAP_ASSIGNED notification and click it · expected (AC-004.1): marked read and opens /knowledge-gaps/<uuid> · actual: plain text, no click target (notification-text.ts:29-34); the AC-004.4 test expects this | Open | KAN-557 | — | — | Empty TARGETS_WITHOUT_SCREEN, update the AC-004.4 test, reword AC-004.4 by spec change |`

- Spec's `Definition of Done` boxes are unticked in `spec.md`; ticking them is the main session's step with the
  module status change (not done here, per the card).
- Judgment calls: (1) verdict pass although two Medium findings are open, because the rules block only Critical/High,
  failing tests or uncovered criteria; (2) Finding 3 and 4 are Low and not logged as bugs.
- Not checked: Caddy timeout exemption for the stream (`platform`, outside this module's code); live SMTP delivery.
