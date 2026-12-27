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

## Urgency and workload (2026-12-27, KAN-678)

Decided with the user (Đặng Tấn Bình) on 27/12, after the staging test of ITS-1053 and ITS-1054. AA5 (score) is replaced by
AA10 to AA15; AA8 stays.

| # | Question | Options | Chosen | Why |
|---|----------|---------|--------|-----|
| AA10 | Order of the criteria | A) skill first, then urgency and workload · B) one score of everything | A | An urgent Issue must not go to a free person who does not know the problem. |
| AA11 | Where urgency comes from | A) SLA only · B) SLA, else priority · C) the most urgent of SLA, due date and priority | C | With B a Highest Issue with a far SLA would count as not urgent. Many Projects have no SLA. |
| AA12 | SLA | A) T-Solve computes it · B) read the Jira Service Management SLA | B | The customer's own agreement; T-Solve only reads it. |
| AA13 | Remaining time | A) percent of the SLA · B) clock hours · C) Working hours of the Workspace | C | A new Issue always has about 100% left; clock hours count nights and weekends. |
| AA14 | Who competes | A) everyone above the minimum skill · B) also at least half of the best skill | B | With A, 2 similar tickets would beat 10 on an urgent Issue only because the person is free. |
| AA15 | Workload | A) number of open Issues · B) sum of their urgency levels | B | Two Highest Issues are more work at once than three Low ones. |
| AA16 | Nobody has the skill | A) default Resolver · B) least workload, the default Resolver on a tie | B | Spreads the work, and new Resolvers build up history. |
| AA17 | A person's past on-time rate | A) use it · B) leave it out | B | Little data, and it punishes those who take the hard Issues. |
| AA18 | Tests with SLA | — | A Jira Service Management Project (BINH or TEST) | ITS and DP are software Projects, which have no SLA. The Done Issues of BINH hold no SLA cycle, so its SLA goals may need to be set first. |
| AA19 | Nobody has enough skill and the workload ties (after the staging test, 27/12) | A) the default Resolver · B) the highest skill, then the default Resolver | B | One similar ticket is too little to qualify, but still says more than being the default Resolver. |

Known limits, accepted for now: T-Solve does not know who is absent; the choice is made once, at the hand-over; the
workload counts only the Issue's own Jira project; the weights and limits are estimates to tune on real Issues.
