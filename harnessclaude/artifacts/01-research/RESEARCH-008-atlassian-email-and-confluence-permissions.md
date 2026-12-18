---
id: RESEARCH-008
title: Matching Jira users by email, and mapping Confluence permissions, for the one-way sync
question: Can the Jira synchronisation (identity ID6) match users by email, and can Confluence Space and page access be read so a linked Space shows each user only what Confluence lets them see?
status: complete
date: 2026-12-07
related: [identity, wiki, project-integration, RESEARCH-007, ADR-0005]
---

# Matching Jira users by email, and mapping Confluence permissions, for the one-way sync

## Research Question
1. Identity decision ID6 syncs only Jira users "whose email Jira returns". Does Jira return an email for the app, and
   with which scope?
2. For a Confluence-linked Wiki Space (stories 79–82): which API gives the Space access, the page restrictions and the
   group members, and can the app read them?

## Context
- ADR-0005 (05/12/2026): sync is one-way, synced fields are read-only. ID6 matches users by email; ID15 retires the
  manual Jira account link, so `accountId` would no longer be the fallback.
- RESEARCH-007 (18/11) found `emailAddress: ""` for almost every user on the dev site `bdang798`, even as site admin.
- Story 80: access in T-Solve is the narrowest of the Space and Confluence; a page whose access cannot be mapped stays
  out of AI.

## Findings

### 1. Email through the Jira API
Facts:
- **Probe 07/12 on `t-solve.atlassian.net`** (read only, through the Atlassian connector acting as the user):
  `lookupJiraAccountId` returned `emailAddress: ""` for all 6 users returned, including a normal person
  (`anhtranhai835`). This repeats RESEARCH-007 on a second site.
- Atlassian documents that Jira omits or nulls `emailAddress` when the user's profile visibility hides it (a Jira
  user-privacy migration guide). Confluence returns `email: ""` in that case.
- A Forge app reads the email only if the user made it visible, with the profile scopes `read:jira-user` and
  `read:confluence-user`.
- Scopes `read:email-address:jira` and `read:email-address:confluence` read the email **regardless of visibility**
  (endpoints "Get user email" and "Get user email bulk"). The site admin consents at install and on major upgrades.
- Not documented in the pages read: whether a Forge app needs Atlassian's separate "Email API" approval (the
  allowlist is described for Connect apps).
- Atlassian advises against showing these emails in a UI.
- `accountId` is not subject to profile visibility. The pages do not state that it is the same in Jira and Confluence
  on one site.

Implication: **ID6 as written would skip nearly every user** unless the app holds `read:email-address:jira`. The scope
is also an admin-consent change to the Forge manifest, which ADR-0005's rejection of `manage:jira-project` did not
cover.

### 2. Confluence: what can be read
| Need | Endpoint (from Atlassian docs) | Scope | Status |
|---|---|---|---|
| Space access (users, groups) | `GET /wiki/api/v2/spaces/{id}/permissions` | `read:space:confluence` | path confirmed; response shape not read |
| Page restrictions | `GET /wiki/rest/api/content/{id}/restriction` (+ `byOperation`) | `read:confluence-content.all` or `read:content-details:confluence` | confirmed; operations read, update, administer, with users and groups |
| Can user X view page Y | `…/restriction/byOperation/{op}/user` | `read:content.permission:confluence` | likely; shape not confirmed |
| Group members | v1 Group API | `read:confluence-groups` / `read:group:confluence` | **not verified** |

- **Live probe 07/12, page `11370672` (TSOLVE home):** restriction state `OPEN`; explicit grants = one `update`
  grant to one user. So "state + explicit grants" is readable, and "OPEN" means anyone with Space access.
- Restrictions are **inherited from ancestor pages**; the docs do not say whether the GET returns inherited ones, so
  the effective access of a page needs a walk up its ancestors (not verified).
- **The app cannot read restrictions of a page it cannot view.** Scopes never override Confluence permissions.
  Consequence: a restricted page the app's own user cannot see is invisible to the app and is never imported. That is
  the safe direction for story 80, but it also means the app's Confluence user must be able to see what should be
  imported.
- Rate limit: points model (Forge, OAuth) since 02/03/2026, default 65,000 points/hour, reads of users, groups and
  permissions cost 2 points, permission endpoints have extra burst protection (HTTP 429 with `Retry-After`).
- Space list on this site: 6 spaces, 3 personal, `TSOLVE` global, `SD` onboarding, `FH` knowledge base.

### 3. What "map access" can honestly mean
- Confluence has two layers (Space permissions, page restrictions) over users **and groups**. T-Solve has Space
  View access over Departments and Projects. A user-or-group grant has no exact equivalent unless the Confluence
  principal is first matched to a T-Solve Account (needs email or accountId, finding 1).
- Two designs follow, with different cost:
  - **Mirror ACLs:** import each page's effective readers (resolve groups to users, then to Accounts) and keep them
    fresh. Precise, but the most API calls and the most failure cases.
  - **Classify, then narrow:** per page, `OPEN` (inherits the Space's access, imported) versus `RESTRICTED` (not
    mapped, kept out of AI and hidden, shown only as "restricted at source"). This matches story 80's own fallback
    ("a page whose access cannot be mapped is kept out of AI") and needs only the restriction state per page.

## Recommendations
1. **Settle email before building sync.** Pick one of: (a) add `read:email-address:jira` to the Forge manifest (needs
   admin consent; confirm that no extra Atlassian approval applies to Forge), or (b) keep `accountId` as the match key
   with a short first-run link step. Without one of them, ID6 returns an empty set.
2. **Confluence v1: classify, don't mirror.** Import `OPEN` pages only; mark restricted pages "restricted at source"
   and keep them out of search and AI. Revisit mirroring only if users ask for restricted pages.
3. Treat the Confluence app user's visibility as a setup requirement shown to the Admin.
4. Verify on the real Workspace site, then write the wiki and identity spec changes (a change request on the approved
   specs).

## Open Questions
- Does a Forge app need Atlassian's Email API approval for `read:email-address:*`?
- Is `accountId` identical in Jira and Confluence on one site? (the docs do not say; check with one user)
- Does `GET …/restriction` include ancestor restrictions? Test with a child of a restricted page.
- What do the Confluence Space permission and Group member responses look like (v2 pages were truncated; Group API
  path not read)?
- This research ran as a normal user through the Atlassian connector, not as the T-Solve app token. Re-run with the
  app's token on staging.

## Related Artifacts
- `docs/adr/0005-one-way-sync-from-tracker.md`
- `artifacts/02-discovery/issue-assist-redesign.md` stories 71–82
- `artifacts/01-research/RESEARCH-007-jira-role-membership-sync.md`
- identity spec ID6, ID15, ID17; wiki module (WP-10)
- Sources: Atlassian Confluence profile-visibility guide, Jira user-privacy migration guide, Confluence REST v1/v2
  content restrictions and space permissions, Confluence scopes reference, Confluence rate-limiting page (all read
  07/12/2026)
