# platform-console Task 25 — Company setup API (KAN-618)

STORY-004 · Iteration 1 · `feat/KAN-618-platform-console-company-setup` · PR #835 · PR 3 of KAN-614 (tasks 24, 68, 39, 25)

## Hand-off (Task 25)
1. Done: PR 3 of KAN-614 (tasks 24, 68, 39, 25) implemented, review pass, CI green.
2. Open: browser check done on mocks 26/12 (1366 and 1512 px, pass; Workspaces needs a sideways scroll for the last three new columns); Prometheus queries accepted by a local Prometheus v3.5.0 and matched (5xx selector, real Jira sync and real Ollama not proven); open: two Low review findings, and "AI calls today" counts a little low because `increase()` skips the first call of each new series.
3. Next: merge, then statuses to passing and Jira Done.
4. Branch: feat/KAN-618-platform-console-company-setup.
5. PR: #835.
