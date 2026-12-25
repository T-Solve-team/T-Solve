# Auto-assign — decisions (2026-12-20)

Spec: `artifacts/03-modules/tracker/spec.md` STORY-023, decision TR10. Picked by Claude under the
"auto-decide and log" rule; Minh reviews them with the spec before approval.

| # | Question | Options | Chosen | Why |
|---|----------|---------|--------|-----|
| AA1 | Assign automatically or only suggest? | A) assign in Jira at once · B) suggest, a Project Manager confirms | A | The hand-over (TR7) already assigns in Jira with no confirmation; the Project Manager can still reassign (AC-021.3). A suggestion queue would add a screen and a wait. |
| AA2 | Where it runs | A) inside the hand-over, between "keep current assignee" and "default Resolver" · B) a separate job on every new issue | A | One place already decides the assignee; every Complex issue goes through it. An issue a person assigned is never touched. |
| AA3 | How to find who resolved similar issues | A) read the Jira assignee of the nearest past tickets (one Jira search) · B) add a resolver column to `ticket` and backfill · C) match the `writer` display name | A | Imported tickets store only the assignee's display name (ticket-repository D4); names are not unique. Reading Jira needs no migration and is exact; the accountId maps to a T-Solve user through the existing Jira account link. |
| AA4 | Which past tickets | A) `SolutionRetrieval.nearestInProjectDepartment` (existing bge-m3 search) on the issue text, top 20, similarity ≥ 0.5, only Jira tickets of the same Project · B) a new vector search | A | Reuse; the suggestion job's own `sources_used` are too few (only those above the answer threshold), and empty for many Complex issues. |
| AA5 | Score | A) sum of similarities per Resolver, minus a load penalty per open issue · B) a trained model | A | No training data pipeline needed; tunable by two config values; explainable. Recency weighting left out until the offline check shows it matters. |
| AA6 | Who may be picked | Only an Active Resolver of the Project (`ProjectResolvers`) with a linked Jira account | — | Same rule as the default Resolver and reassign (AC-021.4). |
| AA7 | On/off | A) one config flag `TRACKER_AUTO_ASSIGN_ENABLED`, default off · B) a per-Project setting in Project Detail | A | B needs a `project-integration` change and a screen; add it when a Workspace asks for per-Project control. |
| AA8 | When anything fails (embedding, retrieval, Jira read) | A) fall back to the default Resolver, log only the issue key and error type · B) fail the hand-over so it retries | A | Auto-assign is an improvement, never a blocker: the issue must still reach a person. |
| AA9 | What is recorded | Timeline event `AUTO_ASSIGNED` with the Resolver and the score; no ticket ids or titles | — | Restricted Solutions (KAN-537/538) must not leak through the reason. |
