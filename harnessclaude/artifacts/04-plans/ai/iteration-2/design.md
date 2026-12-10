---
module: ai
date: 2026-11-05
iteration: 2
---

# Design: ai — iteration 2

Master: artifacts/04-plans/ai/design.md

Iteration 2 builds the whole module (all of STORY-001 to STORY-005), so this iteration's design is the master
design: architecture, decisions Q1–Q4 and the "Decided in planning" list, file structure and edge cases 1–27 all
apply unchanged.

Tasks 6–9 (KAN-501, STORY-006 to STORY-009) follow the master's section "Change 2026-12-08: Issue Assist redesign
(KAN-501)": decision Q5, its "Decided in planning" list, file structure and edge cases 28–41.

## Change 2026-12-09: AI call counter (KAN-532)

Task 10 adds `tsolve_ai_calls_total{workspace, status}` in `OllamaHttp.post` (AC-003.9, AC-003.10). Decisions and
edge cases 42–45: master design section "Change 2026-12-09: AI call counter for the platform dashboards".
