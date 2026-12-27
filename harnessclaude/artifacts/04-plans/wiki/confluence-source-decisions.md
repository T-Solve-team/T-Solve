# Decisions: Confluence as a Knowledge source (STORY-009, WP-10, KAN-509)

Date: 06/12/2026. Source: brief `02-discovery/issue-assist-redesign.md` stories 79–82, ADR-0005, glossary "Knowledge source".
The user (Minh) delegated these choices (standing rule of 11/11): each was decided without asking and is listed here
for the PO's review in the pull request. Changing one changes only the criteria named.

## Status (07/12/2026)

- **Accepted** (user, 07/12: "use the proposals as the answers"): C1b, C1c, C3, C4, C4b, C4c, C5, C6, C7, C8, C9 — the
  proposal in the Choice column is the answer. C0 and C1 were already the user's own decisions.
- **Open — the only question left for the PO: Confluence permissions (C2 and C2b).** The spec carries it as
  `[NEEDS CLARIFICATION]` at AC-009.10; AC-009.10, AC-009.11 and the note of AC-009.20 are written with the proposal
  and change if the PO chooses otherwise. Question for the PO:
  1. A page with Confluence view restrictions (on it or an ancestor): (a, proposed) only the Space's Knowledge Managers
     see it and it never reaches AI · (b) map the restricted users and groups to T-Solve accounts · (c) skip the page.
  2. Confluence space permissions: (proposed) not mapped — everyone who can view the T-Solve Space reads the
     unrestricted pages, and the link form says so · map them to Departments.

| # | Question | Options | Choice | Why | Criteria |
|---|----------|---------|--------|-----|----------|
| C0 | How do pages arrive? | Periodic sync · Sync now button · both | Both: every `WIKI_CONFLUENCE_SYNC_INTERVAL` minutes (default 60, ≥ 15) plus "Sync now" | User decision 06/12 (asked) | AC-009.5, AC-009.6 |
| C1 | Which credential reads Confluence? | (a) the T-Solve Jira App's app token with Confluence read scopes, through `JiraServiceAccount` · (b) a Confluence API token | (b) | **User decision 07/12** (first chosen (a) on 06/12): (a) needs the Forge app installed on the site's Confluence as well, with no fallback | AC-009.1 to AC-009.3, AC-009.22 |
| C1b | Who enters the token, and for what? | Knowledge Manager per linked Space · Admin once per Workspace | Knowledge Manager, on the link form of the Space, with the account email; replaceable later ("Replace API token") | Stays inside wiki (no workspace settings change); the account's Confluence permissions bound what the Space reads; Atlassian API tokens expire, so replacement is needed | AC-009.2, AC-009.22 |
| C1c | Which site, and how is the token kept? | Site entered on the form · the Workspace's bound Atlassian site | The bound site (`JiraServiceAccount.current()`); token encrypted with workspace `TokenCipher` (AES-GCM, Workspace key), never logged or returned | One Atlassian site per Workspace; reuses the existing cipher | AC-009.1 |
| C2 | A page with Confluence view restrictions? | (a) "access cannot be mapped": only the Space's Knowledge Managers see it, never AI · (b) map restricted users and groups through identity's sync · (c) skip the page | **Open** — proposed (a) | Brief story 80 names exactly this rule; (b) needs restriction mapping identity does not offer and is easy to get wrong in the leaking direction; (c) hides the page from the Knowledge Manager who must explain why it is missing | AC-009.10, AC-009.11 |
| C2b | Confluence **space** permissions? | Map them · not mapped, the Knowledge Manager links knowingly | **Open** — proposed: not mapped; the link form says who will read the pages | Space permissions cannot be read as T-Solve Departments; the Knowledge Manager picks which Space to link, and the T-Solve Space's view rule (AC-001.1) still applies | AC-009.20 |
| C3 | Link a Space that holds documents or folders? | Refuse (empty Space only) · keep uploads read-only next to the pages | Refuse with 409 MSG06 | One kind of document per Space; no mixed read-only uploads to explain; unlinking stays simple (C4) | AC-009.4 |
| C4 | Unlink: what happens to the pages? | Delete them and their passages · keep them as uploads without a file | Delete them, with no trash | With C3 the Space returns to the empty state it was linked in; a document without a file breaks AC-002.12 and AC-002.19 | AC-009.15 |
| C4b | Audit action? | `TRACKER_CONFIGURATION_CHANGE` · new `KNOWLEDGE_SOURCE_CHANGE` | New `KNOWLEDGE_SOURCE_CHANGE`, labelled "Knowledge source change" | Wiki already added its own `FOLDER_CHANGE`; a tracker action would mislabel the entry | AC-009.16, AC-009.21 |
| C4c | Audit every synchronisation? | Every run · only runs that change a document | Only runs that create, update or mark a document | An hourly run per Space with no change would flood the Audit Log | AC-009.16 |
| C5 | Folders from the Confluence page tree? | Tree cut at three levels · no folders | No folders: every page at the top level, sorted by title | A Confluence tree has no depth limit; cutting it at level 3 invents a structure the source does not have | AC-009.7 |
| C6 | Visibility of a page? | Always Department · Company-wide when the Confluence space is open | Always `DEPARTMENT` | The narrowest choice (brief story 80); "open to everyone" cannot be read reliably | AC-009.7 |
| C7 | Document type of a page? | AI suggestion with no confirmation · always `OTHER` | Always `OTHER`, plain splitter (AC-004.14) | Typed chunking (AC-007.4) sends the original file to docling-serve, and a page has none; an unconfirmed AI type breaks requirement 8 | AC-009.7 |
| C8 | A page deleted at the source? | Keep in AI with a mark · keep readable but out of AI | Keep it readable and listed with the "No longer at the source" tag; out of the Chatbot, AI Solution Suggestion and `WikiDocumentAccess` | Readers are not misled (brief story 82) and AI never cites a page the source withdrew | AC-009.9 |
| C9 | Body format? | Confluence storage XHTML to plain text · export to docling | Storage format to plain text (headings and list items on their own lines, tables as `header: cell` pairs), then AC-008.2 and AC-008.3 | No new service call; matches the cleaning already specified | AC-009.7 |

## Change 2026-12-27: page tree and page selection

User decisions 27/12. C5 and C8 above are replaced by C10 and C12.

| # | Question | Options | Choice | Why | Criteria |
|---|----------|---------|--------|-----|----------|
| C10 | Folders from the page tree? (replaces C5) | No folders · cut at three levels · full depth | Full depth for a linked Space; other Spaces keep three levels | Cutting the tree would invent a structure the source does not have | AC-009.23, AC-009.25 |
| C11 | Folder of a restricted page? | Shown to all · Knowledge Managers only | Knowledge Managers only | The folder name is the page title | AC-009.24 |
| C12 | A page deleted at the source? (replaces C8) | Keep with a mark · delete | Delete with its passages. Accepted: a page the account can no longer read is deleted too, and a page that comes back gets a new T-Solve link | Outdated text should not stay readable; same result as unticking a page | AC-009.9 |
| C13 | Which pages are synchronised? | Whole space · chosen pages | Chosen in a checkbox tree; a ticked parent includes later pages; a new link waits for the choice; existing links keep all | Lets the Knowledge Manager leave pages out | AC-009.2, AC-009.26 to AC-009.31 |
| C14 | A page that is unticked after it was synchronised? | Keep · delete | Delete with its passages; the Confluence page does not change | AI must not use it any more | AC-009.9, AC-009.30 |
