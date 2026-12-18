---
type: change-brief
date: 2026-12-05
status: draft
source: grill session 05/12/2026 on the design page "T-Solve: màn hình và luồng nghiệp vụ" (Q1–Q32)
adrs: [ADR-0004, ADR-0005, ADR-0006]
glossary: artifacts/03-modules/glossary.md
---

# Change brief: Issue Assist redesign

This brief is the shared source for the spec changes it causes. Each module turns its part into EARS acceptance
criteria in its own `spec.md` (plan skill, Change Mode), in the order under "Spec order". New modules go through
discover → decompose first. The words in bold below are defined in the glossary.

## Problem Statement

The defence board's main criticism of T-Solve is that "users still have to handle tickets themselves". Today a new
**Issue** gets an AI suggestion comment whenever any source passes a similarity of 0.7, but nothing follows from it:
the **Reporter** answers yes or no, the **Issue** stays open, a **Resolver** still has to close it, and nobody measures
whether T-Solve saved any work. The knowledge base fills only as fast as Project Managers write **Solutions** by hand,
knowledge that people ask for and cannot find is recorded but never shown, and the T-Solve operations team cannot see
or manage the companies using the platform except through a script.

## Solution

A repeated **Issue** is answered and closed by T-Solve with no person involved; a new kind of **Issue** goes to a
**Resolver**; and every resolved **Issue** feeds the knowledge that answers the next one.

1. When an **Issue** is created, T-Solve finds the closest **Published** **Solution** within its **Solution scope**.
   If its **Confidence** reaches the Project's threshold and there is no **Possible duplicate**, it is a
   **Simple issue**: T-Solve posts the **Automatic comment** with three one-click answers that need no sign-in. If the
   **Reporter** says it is solved, T-Solve closes the **Issue**; if the **Reporter** stays silent, T-Solve reminds them
   and then closes it as **Closed for no response**; if they need help, it goes to a **Resolver**.
2. Every other **Issue** is a **Complex issue** and goes to a **Resolver**, with no suggestion when the **Confidence**
   is below the threshold (a Project with Issue Assist off is left alone: tracker AC-016.2, 08/12).
3. When an **Issue** is resolved, AI drafts its **Solution**; the **Resolver** sends it; a Project Manager approves it,
   and from then on it can answer the next similar **Issue**.
4. Project Managers see on a Dashboard, with the formula beside each number, how many **Issues** T-Solve resolved and
   how much time it saved; they see **Knowledge gaps** and assign someone to fill them.
5. A company signs up on its own; a **Platform Operator** approves it in one click and watches every Workspace's load in
   the Platform Console.

## User Stories

### Issue Assist (F6)

1. As a Reporter, I want T-Solve to answer my Issue with a Published Solution when a similar Issue was solved before, so that I do not wait for a Resolver.
2. As a Reporter, I want the Automatic comment to say that it is an automatic reply, so that I know no person wrote it.
3. As a Reporter, I want to answer "Solved", "I need a person" or "Reopen" with one click and without signing in, so that answering costs me nothing.
4. As a Reporter, I want to add one line of comment with my answer, so that I can say why it did or did not help.
5. As a Reporter, I want each answer link to work once and only for my Issue, so that nobody else can answer for me.
6. As a Reporter, I want my Issue closed when I say it is solved, so that I do not have to close it myself.
7. As a Reporter, I want a reminder before T-Solve closes my Issue for no response, so that I am not surprised.
8. As a Reporter, I want any comment I add on the Issue to stop the countdown and send it to a Resolver, so that I can reply in my own words.
9. As a Reporter, I want to reopen an Issue within 7 days of its closing, so that a wrong answer does not leave me stuck.
10. As a Resolver, I want an Issue for which T-Solve has no confident answer to come straight to me, so that I am not shown a weak suggestion.
11. As a Resolver, I want to see the Published Solution and a "Possible duplicate of X (open)" warning on an Issue that resembles an open one, so that two people do not handle one incident.
12. As a Resolver, I want to confirm a Possible duplicate and have T-Solve link the two Issues as Duplicate in Jira, so that the link is kept where the team works.
13. As a Resolver, I want to dismiss a Possible duplicate and have T-Solve then send the Automatic comment, so that the Reporter still gets the answer.
14. As a Resolver, I want T-Solve never to close an Issue I have taken or commented on, or one of high or urgent priority, so that automation does not undo my work.
15. As a Resolver, I want an Issue that fails to close in Jira to come to me with the reason on its timeline, and the Project Manager told, so that it does not stay open unnoticed.
16. As a Resolver, I want to mark a suggestion as wrong with a reason, so that its quality is measured.
17. As a Resolver, I want a reopened Issue to come back to me, so that it is handled by a person the second time.
18. As a Project Manager, I want to turn Issue Assist on or off for each Project, so that each team chooses its level of automation.
19. As a Project Manager, I want to turn automatic closing on or off for each Project, off by default, so that I decide whether T-Solve may close Issues.
20. As a Project Manager, I want T-Solve to check, when I turn automatic closing on, that the Project's Jira workflow has a transition to Done, so that closing does not fail silently.
21. As a Project Manager, I want to set the confidence threshold of each Project, 0.7 by default, so that I trade coverage for accuracy.
22. As a Project Manager, I want to see the suggestion accuracy at each threshold once the Project has at least 30 Reporter answers, and "not enough data" before that, so that I choose the threshold on evidence.
23. As a Project Manager, I want to reassign the Resolver of an Issue, so that I can balance the work.
24. As a Reporter, a Resolver or a Project Manager, I want the Issue Assist list filtered by outcome (waiting for the Reporter, solved automatically, Closed for no response, handed to a person, reopened, no suggestion), so that I see what T-Solve did with each Issue.
25. As a Resolver or a Project Manager, I want a timeline of every event of an Issue from creation to closing, so that I can trace it and take it over.
26. As a Reporter, I want at most one Automatic comment on my Issue, even after a backup is restored, so that I am never spammed.
27. As a Reporter, I want the countdown to stop while the Workspace is suspended or its Jira connection is lost, so that my Issue is not closed while T-Solve cannot hear me.
28. As a Reporter, I want an Issue whose Solution comes from an Issue with a Jira Security Level never to be answered automatically, so that restricted content is not posted.

### Solution capture (F7) and approval (F9)

29. As a Resolver, I want AI to draft the Solution when the Issue is resolved, from the Issue's title, description and comments, so that I do not write it from scratch.
30. As a Resolver, I want no draft when the Issue was solved with an existing Solution, was Closed for no response, or was a confirmed duplicate, so that the knowledge base gets no copies.
31. As a Resolver, I want T-Solve to count a use of the existing Solution when an Issue was solved with it, so that its usage is measured.
32. As a Resolver, I want a suggestion to merge when my draft is very close (similarity ≥ 0.9) to an existing Solution, so that the knowledge base gets no near-duplicates.
33. As a Resolver, I want the draft scanned for passwords, tokens and personal data with a warning, so that I do not publish secrets.
34. As a Resolver, I want to send the Solution and have it wait as Pending review, so that a Project Manager checks it before anyone relies on it.
35. As a Project Manager, I want to be told when a Solution is waiting for my review, so that it does not expire.
36. As a Project Manager, I want to approve a Solution and, in the same dialog, choose whether it may be used for the whole company, so that good knowledge travels beyond its Department.
37. As a Project Manager, I want to request changes with a comment, so that the author knows what to fix.
38. As a Project Manager, I want to reject a Solution with a reason, so that worthless content leaves the queue for good.
39. As a Project Manager, I want to withdraw a Published Solution (Unpublished) and publish it again later, so that I can take wrong knowledge out of use without losing it.
40. As a Project Manager, I want a withdrawn Solution's past Automatic comments left as they are, so that Jira history is not rewritten.
41. As a Project Manager, I want Solutions whose review is overdue to become Expired, and to send them back to review, as today.
42. As a Project Manager, I want one Review screen with tabs for the queue, the Expired Solutions, the Solutions in Needs update (with their signals and the actions Assign update, Still right and Withdraw) and the decision history, so that review lives in one place.
43. As a Resolver, I want to see in Jira whether my Solution was approved, sent back or rejected, and why, so that I know what to fix.

### Solutions screen and reuse (F10)

44. As a Resolver or a Project Manager, I want one Solutions screen that searches by keyword and meaning and filters by Project, Department, status, Solution scope and "mine", so that searching and managing Solutions are one place.
45. As a Resolver, I want each Solution to show how often it was found useful, so that I pick a trustworthy one.
46. As a Resolver or a Project Manager, I want to report a Published Solution as outdated or wrong with a reason, so that it moves to Needs update and stops being sent.
47. As a Resolver or a Project Manager, I want to rate a Solution useful or not useful with a reason, so that the Dashboard measures quality.
48. As an Employee, I want the Knowledge Chatbot and the Jira Q&A to answer from Published Solutions and Wiki pages I may see, so that I solve problems without an Issue.
49. As an Employee, I want to create an Issue from a Chatbot conversation, under my own name and with the text prepared, so that I hand over to a person without retyping.
50. As an Employee whose T-Solve account matches no Jira account, I want the "Create issue" button hidden with an explanation, so that I know why I cannot use it.

### Update Solution

94. As a Reporter, I want a Solution that people rate poorly, that two Resolvers mark wrong within 30 days, or that someone reports as wrong, to move to Needs update and stop being sent in the Automatic comment, so that I am not sent a wrong answer.
95. As a Resolver, I want a Solution in Needs update shown with a warning on the Solutions screen, in the Issue Panel and in the Chatbot, so that I treat it with care.
96. As an author and as a Project Manager, I want to be told when a Solution moves to Needs update, with the feedback that moved it, so that someone updates it.
97. As a Project Manager, I want to assign the update of a Solution to someone other than its author, so that it is updated when the author is gone.
98. As the person assigned, I want "Update Solution" to open a draft filled with the current content and the list of feedback and reports, so that I fix exactly what people said.
99. As a Project Manager, I want the old Solution unpublished as soon as the new-version draft is created, so that a wrong Solution is no longer used.
100. As a Project Manager, I want the new version reviewed like any new Solution, so that the update is checked before anyone relies on it.
101. As a Project Manager, I want the old Solution to return to Needs update if the new-version draft is abandoned or rejected, so that the knowledge is not silently lost.
102. As a Project Manager, I want to confirm that a Solution in Needs update is still right, with a reason, and have its signals reset, so that false alarms end.
103. As a Project Manager, I want to withdraw a Solution in Needs update at once, without waiting for a new version, so that a badly wrong Solution stops being shown.
104. As a Resolver or a Project Manager, I want each version to be its own Solution with its own id, use count, helpful rate and wrong marks, linked to the one it replaced, so that each text is measured on its own.
105. As a Resolver or a Project Manager, I want the Solutions screen to show only the latest version of each chain, and Solution Detail to list the versions with what changed between them, so that I see one Solution and its history.
106. As a Project Manager, I want a replaced Solution never to be published again, and at most one open new version per Solution, so that two versions never compete.
107. As a Project Manager, I want Issues answered with an old version to keep pointing to it, and the Dashboard's top Solutions to add up the uses of a whole chain, so that history stays true and popular knowledge stays visible.

### Import (F8)

51. As a Project Manager, I want AI to fill the Solution of imported rows that have none, from the Issue's title, description and (for Jira) comments, so that I review drafts instead of writing them.
52. As a Project Manager, I want AI-filled rows labelled "AI drafted" and filled in the background with progress shown, so that I know what to read and can keep working.
53. As a Project Manager, I want a warning "N AI-drafted rows not opened" before I confirm, so that I do not publish unread drafts by mistake.
54. As a Project Manager, I want rows I confirm to be Published, as today, so that the import is my approval.
55. As a Project Manager, I want imported Solutions from Issues with a Jira Security Level kept to their Project, so that restricted content does not spread.

### Knowledge gaps (F11)

56. As a Project Manager or a Knowledge Manager, I want Chatbot questions without a source and Issues without a suggestion gathered into topics, with how often each was met and anonymised examples, so that I see where knowledge is missing.
57. As a Project Manager or a Knowledge Manager, I want to assign a Knowledge gap to a person with a due date, so that someone is responsible for filling it.
58. As an assignee, I want to see my Knowledge gaps and close one only by linking a Solution or a Wiki page, so that the gap is really filled.
59. As a Project Manager, I want a closed Knowledge gap reopened when 3 new signals arrive within 14 days, so that a false fix is caught.
60. As a Project Manager, I want to see only the Knowledge gaps of the Departments I manage, without the names of the people who asked, so that privacy is kept.

### Notifications (F12)

61. As any user, I want a bell with my unread notifications and a list I can filter and mark as read, so that I know when I have work.
62. As any user, I want a notification to open the Issue, Solution or review it is about, so that I act at once.
63. As any user, I want T-Solve to check my access when it sends a notification, so that a notification never shows what I may not see.
64. As a Project Manager, a Resolver or an author, I want an email for events that need action (a Solution near its review deadline, changes requested or rejected, an Issue handed to me), so that I act without opening T-Solve.

### Dashboard

65. As a Project Manager or an Admin, I want to see the rate of Issues solved automatically, Closed for no response and handed to a person, so that I see what Issue Assist does.
66. As a Project Manager or an Admin, I want to see the mean time to resolve against a baseline of the three months before Issue Assist was turned on, and the estimated hours saved, so that I can prove T-Solve reduces work.
67. As a Project Manager or an Admin, I want to see the Chatbot deflection rate, suggestion accuracy, Resolver use of suggestions and coverage with its threshold history, so that the numbers cannot be inflated.
68. As a Project Manager or an Admin, I want to see the Solutions waiting, expired and reported, the top Solutions and the number of Knowledge gaps, so that I know where to improve.
69. As a Project Manager or an Admin, I want the formula shown beside each number and filters by period, Department and Project, so that the numbers are transparent.

### Workspace, synchronisation and Confluence (F2–F5)

70. As an Admin, I want to set the Workspace's Working hours (hours, weekdays, time zone) during setup, so that waiting times count only working time.
71. As an Admin, I want users, Jira roles and Jira groups synchronised from Jira and matched by email, so that I do not create accounts by hand.
72. As an Admin, I want synchronised fields read-only and labelled "From Jira", so that Jira stays the single source.
73. As an Admin, I want to map Jira roles to T-Solve Roles, Jira groups to Departments and Project categories to Departments, so that people and Projects land in the right place.
74. As an Admin, I want to assign Knowledge Managers and Admins by hand, so that roles Jira does not know still exist.
75. As an Admin, I want a user removed from Jira locked at once and a hand-over opened, so that nobody keeps access and no work is lost.
76. As an Admin, I want new Jira Projects discovered but not active until I activate them, and Projects without a Project Manager or a Department listed as "waiting to complete", so that I control what enters T-Solve.
77. As an Admin, I want a Project Manager change to hand over their review queue and Knowledge gaps and tell both people, so that nothing is orphaned.
78. As an Admin, I want an email address to belong to one Workspace only, and a Jira site to one Workspace only, so that tenants never mix.
79. As a Knowledge Manager, I want a Wiki Space linked to a Confluence space to receive its pages with a "Confluence" label and a link to the original, so that existing knowledge is usable.
80. As a Knowledge Manager, I want a page's access in T-Solve to be the narrowest of the Space and Confluence, and a page whose access cannot be mapped kept out of AI, so that restricted pages do not leak.
81. As a Knowledge Manager, I want a Confluence-linked Space read-only in T-Solve, so that edits happen in Confluence.
82. As a Knowledge Manager, I want a page deleted in Confluence marked "no longer at the source", so that readers are not misled.

### Platform Console (F1, F13)

83. As a company, I want to sign up with my company name, the subdomain I want and the email of my first Admin on my company domain, so that I start without contacting T-Solve.
84. As a company, I want my sign-up checked at once (verified email on the company domain, valid and free subdomain, domain not in another Workspace), so that I learn of a mistake before anyone reviews it.
85. As a Platform Operator, I want to approve or reject a sign-up with a reason in one click, and an approved one to create the Workspace by itself, so that onboarding needs no manual steps.
86. As a Platform Operator, I want counts of Workspaces by status and of sign-ups waiting, so that I see the platform at a glance.
87. As a Platform Operator, I want a table of Workspaces with users, requests per minute, error rate, users active in 24 h, jobs waiting and failed, AI calls today, storage and last synchronisation, sortable by load, so that I see which Workspace is heavy or failing.
88. As a Platform Operator, I want to suspend and reactivate a Workspace with a reason, so that I handle one tenant's incident without touching the others.
89. As a Platform Operator, I want a link from each Workspace to its Grafana "Tenant load" dashboard, so that I investigate over time.
90. As a Platform Operator, I want the Console and Grafana to read the same metrics, so that their numbers always agree.
91. As a Platform Operator, I want alerts when a service is down, a backup fails, or a Workspace keeps failing to synchronise or piles up jobs, so that I know before the customer does.
92. As a tenant Admin, I want a restore of my Workspace to need my consent and to appear in my Audit Log, so that the operators cannot change my data unseen.
93. As a Platform Operator, I want every operator action recorded in an Operator Audit, so that high-privilege actions are traceable.

## Implementation Decisions

- **Solution lifecycle (ADR-0004).** One status: Pending review, Published, Changes requested, Rejected, Expired, and the
  new Unpublished and Needs update. JOB-02 expiry stays. Published Solutions are used everywhere; Solutions in Needs
  update are shown with a warning in the Solutions screen, the Issue Panel and the Chatbot but never in the Automatic
  comment. No periodic re-verification.
- **Needs update signals:** helpful rate under 50 % with at least 5 ratings; at least 2 different Resolvers marking it
  wrong within 30 days; at least 1 "outdated or wrong" report. "Still right" by a Project Manager, with a reason,
  returns it to Published and resets the signals.
- **Update Solution = a new record.** Each version is a new Solution row with a new GUID and a link to the Solution it
  replaces; the source Issue and the Solution scope are copied; use count, helpful rate and wrong marks are per row.
  Creating the draft moves the old one to Unpublished; an abandoned or Rejected draft returns it to Needs update; a
  replaced Solution cannot be published again; at most one open new version per Solution. The Solutions screen shows
  the latest version of each chain; Solution Detail lists the versions with a diff.
- **Solution scope.** Department by default; whole company when the approving Project Manager ticks it; Project only,
  fixed, when the Issue has a Jira Security Level. Security-Level Solutions are never used for the Automatic comment.
- **Confidence = similarity.** The Confidence of an Issue is the cosine similarity of its embedding with the best
  Published Solution in scope (0–1). No LLM confirmation or reranking. The threshold moves from the global
  `SUGGESTION_MIN_SIMILARITY` to a per-Project setting, default 0.7. Below it there is no suggestion at all.
- **Simple and Complex.** Simple = Confidence ≥ threshold, Issue Assist on, and no Possible duplicate (an open Issue
  of the same Project with similarity ≥ 0.85). Everything else is Complex. Duplicate detection runs for every new Issue.
- **At most two automatic comments per Issue** (user decision 05/12, tracker grill): the Automatic comment and, at
  X working hours, one reminder comment; both marked on the Issue in Jira (an issue property), so that a restored
  backup does not comment again. It carries three single-use answer links scoped to that Issue: Solved, I need a person, Reopen.
- **Answer page.** A public page on the Workspace site opened by the token; no sign-in. Owned by `tracker`, which
  already stores the Reporter's answer.
- **Automatic closing.** Per-Project switch, off by default; turning it on checks the workflow has a transition to the
  Done status category. Reminder at X = 8 working hours after the comment, close Y = 16 working hours after the
  reminder (X ≥ 2, X + Y ≤ 40), as "Closed for no response". Not when the priority is high or urgent or a Resolver has
  taken or commented on the Issue. A Reporter comment cancels the countdown and hands the Issue to a Resolver. The
  countdown pauses while the Workspace is suspended or its Jira connection is lost. A failed transition hands the
  Issue to the Resolver, writes the timeline and tells the Project Manager.
- **Reopen.** Within Z = 7 calendar days of closing the Issue returns to a Resolver; it counts as a wrong suggestion
  only if the Reporter had answered Solved.
- **Working hours.** A Workspace setting (hours, weekdays, time zone; default 08:00–17:00, Monday–Friday,
  Asia/Ho_Chi_Minh); holidays later. Waiting times, the review deadline and mean time to resolve count in it.
- **No write-back (ADR-0005).** Synchronisation is one-way; synchronised fields are read-only. The Automatic comment,
  closing and the Duplicate link are Issue Assist actions, not write-back.
- **Jira only.** Trackers stay behind the existing tracker port; GitHub and GitLab are later. Knowledge sources:
  Confluence only, read into a read-only Space; Notion later.
- **AI drafts.** The existing Solution draft on Done (tracker STORY-014, KAN-474) is reused for Import "AI fill",
  run as a background batch per preview.
- **Dashboard** also counts Solutions in Needs update.
- **Accepted risk.** Reporters outside the company are not detected; they get the Automatic comment like anyone else.
- **New modules:** `knowledge-gap` (topics from Chatbot questions without a source and Issues without a suggestion;
  a signal joins a topic when its similarity with the topic centre is ≥ 0.8, otherwise starts one) and `notification`
  (in-app bell and list, action emails; one shared event table also feeding Audit Log, review history and the Issue
  timeline). Both go through discover → decompose.
- **Platform Console returns (ADR-0006)** in `platform-console`, calling the same `WorkspaceProvisioning` service as
  the ops script. Tenant metrics are labelled by Workspace in Prometheus; the Console and Grafana read the same source.
- **Screens.** Solutions = Search + Ticket List + My solutions; Solution Detail = Ticket Detail; Review = Review Queue +
  Review History + Expired Tickets + a Needs update tab; Issue Assist replaces Triage History (10.1).
- **Dashboard formulas** (shown beside each number): solved automatically = Solved and not reopened within Z ÷ Issues
  with an Automatic comment; Closed for no response ÷ the same; handed to a person = (I need a person + reopened) ÷
  the same; MTTR = mean(resolved − created) in Working hours; MTTR reduction = (baseline − current) ÷ baseline, the
  baseline being the 3 months before Issue Assist was turned on, same Project; hours saved = Issues solved
  automatically × baseline MTTR; Chatbot deflection = sessions rated useful with no Issue created within 3 days ÷
  sessions with a question; suggestion accuracy = suggestions confirmed right ÷ suggestions with an answer; coverage =
  new Issues that were Simple ÷ new Issues, shown with accuracy and threshold.

### Modules touched

| Module | Change |
|--------|--------|
| ticket-repository | Unpublished and Needs update statuses; Solution scope; usage count; "report outdated or wrong"; version chain (new record per version) |
| ticket-review | Approve dialog with "whole company"; Unpublish / publish again; one Review screen with tabs; Update Solution flow (Needs update signals, assignment, new-version review, "Still right") |
| triage | Confidence and Simple/Complex; per-Project threshold; duplicate detection; Issue Assist screen and timeline |
| tracker | Automatic comment with answer links; answer page; countdown, reminder, closing, reopen; Duplicate link |
| jira-app | Issue Panel: Possible duplicate, outcome, review feedback |
| ai | Draft on resolve with no-draft cases, merge suggestion, secret scan; batch AI fill for import |
| import-ticket-list | AI fill on the preview; "N AI-drafted rows not opened" warning |
| search | Solutions screen merging search, list and "mine" |
| chatbot | "Create issue" for users matched to a Jira account; gap signals to `knowledge-gap` |
| dashboard-audit | The Dashboard numbers and formulas above |
| workspace, identity, project-integration | Working hours; Jira user/role/group sync; Project discovery and activation; hand-over; Project Detail fields for the confidence threshold, automatic closing and the four Needs update thresholds |
| wiki | Confluence-linked read-only Spaces |
| platform, platform-console | Sign-up, approval, Workspace table, suspend/reactivate, Grafana, Operator Audit |
| knowledge-gap, notification | New |

## Testing Decisions

- A good test drives the system through its public seam and checks what a user or Jira would see; it never asserts
  on internal calls, private methods or table layout beyond what a criterion names. Each criterion has a test named
  with its id (`sdd.ts trace`).
- **Seam 1 — Issue Assist.** One seam for the whole F6 flow: give the system a new Issue and a controllable clock;
  observe the comments, transitions and links made through a fake of the existing tracker client port, and the Issue
  Assist API. The fake clock is the only new seam, needed for Working-hours countdowns.
- **Seam 2 — module REST APIs.** Integration tests against a real PostgreSQL database per Workspace, as the existing
  `*IT` tests built on the shared Postgres test base and the two-tenant fixtures do.
- **Seam 3 — frontend screens.** Screen tests with MSW behind the client generated from the OpenAPI contract, as the
  existing feature tests do.
- Prior art: the worker and chatbot integration tests (JobRunr tenant jobs, email outbox, chatbot schema) and the
  ticket-review API tests.

## Out of Scope

- Service plans (Free / Pro / Enterprise), usage limits, blocking AI past a limit, billing and trials.
- GitHub and GitLab trackers; Notion as a knowledge source.
- Write-back of users, roles, Departments or Wiki pages to Jira or Confluence (ADR-0005).
- A verification field (Unverified / Verified) beside the status, and periodic re-verification (ADR-0004).
- Any special handling of Reporters outside the company, and a "may be sent to customers" flag.
- An LLM confirmation or reranking step before the Automatic comment.
- Holidays in Working hours; daily email digests and per-type notification settings.
- Search queries without results as a Knowledge gap signal.
- Turning workers, AI or job limits on or off per Workspace (only suspend and reactivate).
- Exporting and deleting a Workspace from the Console (done by hand).

## Further Notes

- **Spec order** (writing, not implementing; implementation can run in parallel): 1 ticket-repository, ticket-review ·
  2 triage, tracker, jira-app · 3 ai, import-ticket-list · 4 dashboard-audit, search, chatbot · 5 knowledge-gap,
  notification (discover → decompose) · 6 platform-console, platform, workspace, identity, project-integration, wiki.
- Editing an approved spec locks that module's code until it is approved again; modules with tasks in progress
  (e.g. ticket-review) should be changed after their current task is committed.
- If a Workspace uses Jira Service Management, the Automatic comment must be a "Reply to customer" comment; to check
  when writing the tracker spec.
- Default values (thresholds, X, Y, Z, 30 answers, 0.8, 3 signals in 14 days) are proposals, configurable, and not
  yet checked on real data.
- The design page "T-Solve: màn hình và luồng nghiệp vụ" (claude.ai artifact, 02/12, updated 05/12) predates these
  decisions: it still shows verification, write-back and customer-facing options.

## Progress of the spec changes (05/12/2026)

- Approved: ticket-repository (STORY-011..013), ticket-review (STORY-016..019), triage (STORY-006..010).
- Approved: tracker (STORY-016..021; Q43 two comments, Q44 T-Solve sets the Jira assignee on hand-over and reassign;
  default Resolver per Project is a new project-integration field).
- Next: jira-app, ai, import-ticket-list, dashboard-audit,
  search, chatbot, knowledge-gap and notification (discover → decompose), platform-console, platform, workspace,
  identity, project-integration (incl. Project Detail fields: Assist switch, confidence threshold, automatic closing,
  the four Needs update thresholds), wiki.
- Nothing is committed yet; a `docs/KAN-<n>-…` branch and Jira number are needed.
