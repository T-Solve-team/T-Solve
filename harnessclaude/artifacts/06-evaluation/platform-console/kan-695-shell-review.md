---
module: platform-console
feature: none (quick change, KAN-695 shell PR)
task: KAN-695
verdict: pass
attempt: 1
date: 2026-12-28
reviewer: Claude (tsolve-code-reviewer)
---

# Review: platform-console — KAN-695 PR 1 (Console shell)

## Summary
Approve. Uncommitted changes on top of 62b2a4dab. Styling only: labels, routes, menu entries, Grafana links and Sign out behave as before. No CRITICAL finding. The after screenshots match the mockup's shell (224 px sider, logo, menu icons, H1 in the header, drawer below 992 px). Page bodies (tables, stat cards on a phone) are PR 2 and were not judged.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-011.9 (Sign out, in the sider and the drawer), AC-011.10 and AC-011.11 (Grafana links) hold |
| Completeness | pass | The "Shell PR" notes of the mockup hand-off are all done |
| Correctness | pass | All area tests pass on re-run except one slow test, which passes with a longer timeout and is slow on main too (see the test report) |
| Integration | pass | usePageTitle moved unchanged to shared/routing, the logo to shared/ui/LogoMark with the same markup and CSS; app/layout, app/router and guidelines tests 116/116 |

Security: short inline check instead of the security-review skill. The guard (useConsoleSignInGuard) and the sign-out handler are unchanged; external links keep rel="noreferrer"; no new input, HTML or dependency.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace platform-console STORY-011`: 11/11 acceptance criteria have a test. AC-011.9 is in ConsoleLoginPage.test.tsx; AC-011.10 and AC-011.11 are in ConsoleLayout.test.tsx. The "ids in tests but not in the spec" warning (AC-001.61, AC-008.4, AC-013.x) is not from this change.

## Issues
None blocks. Informational:
1. frontend/guidelines/01-project-structure.md:22 still lists usePageTitle under app/router. Fix: list it under shared/routing.
2. frontend/src/features/platform-console/pages/WorkspacesPage.test.tsx:183 — the test is close to or over the 30 s limit on this machine, also on main, and I found no row for it in docs/bug-log.md. Fix: add a row (test timing).
3. docs/bug-log.md:743-745 — the PR column says "KAN-695 shell PR". Fix: put the PR number after gh pr create.
4. frontend/src/features/platform-console/components/ConsoleLayout.module.css:25 — 22 px is a pixel font size outside the exception of guideline 07 U3. Deliberate per the mockup (name on one line). Fix: none needed unless the FE Lead objects.
5. frontend/src/features/platform-console/components/ConsoleLayout.module.css:1 — shell CSS (and the drawer logic in the TSX) is a copy of AppShell, so the two can drift. Fix: a shared shell if both change again.

Not checked: the Workspace app's shell was compared by code and tests, not by screenshot. The reviewer ran nothing in a browser.

## Test Report
See kan-695-shell-test-report.md.
