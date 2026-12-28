# Task 12 — Issue Assist panel service

## 2026-12-15 · KAN-538 · STORY-012

### BUG-473 — Empty panel results rolled back

`mvn -q test '-Dtest=IssueAssistServiceImplTest#*BUG_473'` reproduced two `UnexpectedRollbackException` errors
through Spring proxies and one `NoSuchElementException` on the second read. The web service's unchecked 404
marked the shared transaction rollback-only. The panel now uses the same optional visibility lookup as the web
service and reads the checked row once. Only web detail translates absence to MSG04.

`AC_012_2_hiddenOrMissingPanelLookupCommits_BUG_473` verifies that Spring commits both empty lookups using
a JDBC transaction manager and a mocked connection. `AC_012_2_panelUsesTheVisibleRowWithoutASecondLookup_BUG_473`
checks that the panel needs no unfiltered read.

### BUG-474 — Assist off hid the prior Ask

With the reason fixed at ASSIST_OFF, `AC_012_1_assistOffPreservesStoredAskedFirst_BUG_474` expected true and
received false for a prior Ask. The panel now uses the read-only `suggestion_result.asked_before` mapping.
Both values passed.

### Verification

- `mvn spotless:apply` and `mvn spotless:check` passed for the nine affected Java files.
- `mvn -q test -Dtest='vn.tsolve.triage.**.*Test,TriagePropertiesTest'` passed 111 tests with zero failures, errors or skips,
  including all 10 unchanged `IssueAssistControllerTest` cases.
- `bun harnessclaude/hooks/sdd.ts trace triage STORY-007 STORY-012` found tests for 13/13 criteria. The existing
  AC-004.5 warning refers to fe-foundation in a frontend test comment.

## 2026-12-28 · KAN-686 · quick change: Issue Assist restyle (hand-off)

- done: Issue Assist restyled to the approved mockup (133743c3e); BUG-705 to 708 fixed; review pass; 3 review findings fixed (9aea03626).
- open: BUG-709 (outcome label cut at 1366 px); mockup and screens not yet seen by Hiếu.
- next: Hiếu checks the screens and merges PR #901 once CI is green.
- branch: feat/KAN-686-triage-issue-assist
- PR: #901, ready to merge once CI is green.
