---
module: fe-foundation
feature: quick-KAN-679
task: 0
verdict: pass
attempt: 2
date: 2026-12-27
reviewer: tsolve-code-reviewer
---

# Review: fe-foundation — Quick change KAN-679 (app shell restyle), PR #889

## Attempt 2 (eac8c56a2, finding 1 only)
Verdict **pass**. Finding 1 is fixed: `ConsoleLayout.tsx:42,47` sets the item and selected classes, and `ConsoleLayout.module.css:22-38` draws a white ring inside a blue margin on the selected item. `focus-console.png` and `focus-app.png` show it (developer's shots, headless Chrome on mocks; not reproduced by the reviewer). Findings 2, 3 and 5 are also closed; finding 4 (1 px scroll at 375) stays, informational. No new finding. The rest of the PR was not reviewed again.

No new test: jsdom cannot show a CSS focus ring. No bug-log row: the defect never reached main (open for the user to decide otherwise).

- Developer's verify: format, lint, typecheck, build, generate:api clean; vitest 11 passed.
- Reviewer: `vitest run src/app/layout src/features/platform-console` — 12 files, 98 passed.
- `gh pr checks 889` at eac8c56a2: all pass (frontend-checks, frontend-tests 1–4, frontend, sonar, gitleaks, pr-title); backend-tests and infra skipped.

---

# Attempt 1 (verdict: fail)

## Summary
Reviewed `git diff origin/main...HEAD` at 9c6fd553d (8f3cd4a68, the bug row 0b290aa39, a merge of main). The measurements on the card match the code, and CI is green. Fail: the new Menu tokens also restyle the Platform Console menu, where keyboard focus on the selected item can no longer be seen.

## Criteria
| Criterion | Result |
|-----------|--------|
| Functionality | fail — focus on the Console's selected item (finding 1). Labels, routes and behaviour are unchanged; the AC-004.6 drawer test passes |
| Completeness | pass — menu 224 / 44 / square / 500, selected 600 white on blue, hover #F4F6FD, logo 72 + mark, header 72 and 28/16, bell label, square avatar, content 24/28/32, drawer 284, title wrap |
| Correctness | pass — CI green, BUG-688 test present (it fails with `ellipsis` restored, because antd adds the class it checks) |
| Integration | pass — no hex outside `theme.ts`, no new `.ant-*` override, no other 64/88 px shell offset left |

## Traceability
No STORY ids: a styling-only quick change, no criterion changed, so `sdd.ts trace` was not run.

## Issues
CRITICAL:
1. `frontend/src/app/theme/theme.ts:109` — `itemSelectedBg: PRIMARY` also applies to `features/platform-console/components/ConsoleLayout.tsx:39`. Tab and the arrow keys focus the `<a>` inside the item, whose ring is blue (`colorPrimaryBorder`); on the solid blue selected item it does not show, and antd styles only `li:focus-visible`. Before this change the background was light blue. Found by reading the CSS, not in a browser.
   Fix: in `ConsoleLayout`, add `classNames={{ item: styles.item }}` and `.item.item.item.item:has(:focus-visible) { outline: var(--ant-line-width-focus) solid var(--ant-color-primary); outline-offset: 1px; }`, then check it with Tab.

Informational:
2. Screenshots `KAN-679-shots/after-1366-focus-selected.png` and `-focus-2.png` are the same file and show the ring of the whole menu, so the white ring on the app's selected item (`AppShell.module.css:35`) has no picture. The CSS selector and specificity are right.
3. `AppShell.module.css:28` — a focused item shows two rings (the item's and the link's).
4. `AppShell.module.css:93` — a two-line title makes the header 73.5 px at 375, so the chatbot page scrolls 1 px.
5. `ConsoleLayout.module.css:1` — the comment "Same frame as the Workspace app shell: Sider 252" is now out of date.

## Test Report
- Developer's verify: format, lint, typecheck, build, generate:api clean; vitest 4 areas 3 failed / 233 passed.
- Reviewer: `vitest run src/app/layout src/features/notifications` — 6 files, 25 passed.
- Reviewer: TrashTable + chatbot conversations — the same 3 failed, 9 passed, locally.
- `gh pr checks 889` at 9c6fd553d: frontend-checks, frontend-tests 1–4, sonar, gitleaks, pr-title pass. The 3 local failures are therefore local only, not from this diff.
