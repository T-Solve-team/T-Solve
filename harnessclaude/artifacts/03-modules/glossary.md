# T-Solve

T-Solve turns the issues a company resolves into reusable knowledge, and answers repeated issues with that knowledge.

## Language

### Knowledge

**Solution**:
A reusable answer to a kind of problem, written from a resolved Issue or imported, that T-Solve can show or send for later Issues.
_Avoid_: ticket, knowledge ticket, Solution Form ticket

**Solution version**:
A Solution's place in the chain of Solutions that replaced one another (v1, v2…); each version is its own Solution.

**Update Solution**:
Replacing a Solution that Needs update with a new version, which goes through review like a new Solution.
_Avoid_: edit Solution, revise, new Solution

**Pending review**:
A Solution status: the Solution was sent and waits for a Project Manager's decision; it is not used yet.

**Published**:
A Solution status: a Project Manager approved it; it is visible and can be used for later Issues.

**Needs update**:
A Solution status: feedback says a Published Solution may be wrong; it is shown with a warning, never sent in the Automatic comment, until a new version replaces it or a Project Manager confirms it is still right.
_Avoid_: Needs re-verification, flagged, stale

**Changes requested**:
A Solution status: a Project Manager asked the author to change it; it is hidden until the author sends it again.

**Expired**:
A Solution status: its review was overdue; a Project Manager can send it back to review.

**Unpublished**:
A Solution status: a Project Manager withdrew it; it is hidden and can be published again.

**Rejected**:
A Solution status: a Project Manager judged it of no value; final.

**Knowledge source**:
An outside system whose pages T-Solve reads into a Wiki Space, today only Confluence; a Space linked to one is read-only in T-Solve.
_Avoid_: integration, connector

**Knowledge gap**:
A topic people asked about that T-Solve had no knowledge for, gathered from Chatbot questions without a source and Issues without a suggestion.
_Avoid_: missing knowledge, unanswered question

### Workspace

**Working hours**:
The hours and weekdays a Workspace works, in its time zone; T-Solve counts waiting times in them.
_Avoid_: business hours, office hours

**Platform Operator**:
A member of the T-Solve operations team who approves sign-ups and manages Workspaces in the Platform Console.
_Avoid_: super admin, system admin

**Solution scope**:
Where a Published Solution may be used: its Department (the default), the whole company (a Project Manager's choice when approving), or only its Project (always, when its Issue has a Jira Security Level). The Department scope limits the Solutions screen, Ticket Detail and the Automatic suggestions; the Knowledge Chatbot answers people of every Department from Department and whole-company Solutions and leaves out only Project-scope ones (user decision 05/12, search "Workspace Solution"; confirmed 08/12). A Solution's Department is its Project's current Department. The Solution section "Scope of applicability" (CSV column `scope`) is a different thing.
_Avoid_: visibility, audience

### Issues

**Issue**:
A work item in the company's tracker (Jira, GitHub or GitLab) that a Reporter raised.
_Avoid_: ticket, request

**Reporter**:
The person who raised an Issue, inside or outside the company.

**Resolver**:
The person in a Project who handles an Issue that T-Solve did not resolve on its own.
_Avoid_: Staff, handler, assignee

**Confidence**:
How close the best Published Solution is to a new Issue, from 0 to 1.
_Avoid_: score, relevance

**Simple issue**:
A new Issue whose best Published Solution reaches the Project's confidence threshold and that has no Possible duplicate; T-Solve answers it with the Automatic comment.

**Complex issue**:
A new Issue that is not a Simple issue; a Resolver handles it.

**Automatic comment**:
The public comment T-Solve posts on a Simple issue with its suggestion, asking the Reporter whether it solved the problem; at most one reminder comment may follow it.
_Avoid_: MSG80 comment, suggestion comment, auto-reply

**Closed for no response**:
How an Issue ends when its Reporter does not answer the Automatic comment in time.
_Avoid_: auto-closed, timed out

**Possible duplicate**:
An open Issue in the same Project that T-Solve finds close to a new Issue; a Resolver confirms or dismisses it.
