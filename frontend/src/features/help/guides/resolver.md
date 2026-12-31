# Ticket Resolver guide

Start with the [Employee guide](employee.md) for sign-in, your profile, the chatbot, Wiki, notifications and sign-out.
It also covers [tracking an issue](employee.md#track-an-issue-you-reported) and [answering a suggestion](employee.md#tell-the-team-whether-a-suggestion-worked).

- [Browse solutions](#browse-solutions-you-can-access) or [search by problem](#search-for-a-solution-by-problem).
- [Read a ticket](#read-a-ticket-and-its-evidence), [compare versions](#compare-two-versions) or [give feedback](#give-feedback-on-a-published-solution).
- [Report a problem](#report-an-outdated-or-wrong-solution), [prepare an update](#start-and-save-a-solution-update) or [submit it](#submit-a-draft-for-review).
- [Discard a draft](#discard-a-draft) or [respond to requested changes](#revise-and-resubmit-a-returned-update).
- [Change an issue status in My Tickets](#change-an-issue-status-in-my-tickets).
- [Check project issues](#check-issues-in-your-projects), [decide a duplicate](#decide-whether-two-issues-are-duplicates) or [flag a wrong suggestion](#mark-a-suggestion-as-wrong).
- [Find assigned knowledge gaps](#find-your-assigned-knowledge-gaps) or [close a gap](#close-a-gap-with-a-solution-or-wiki-page).

## Browse solutions you can access

**Who can do this**

Ticket Resolvers and Project Managers.

1. Open **Solutions**. Leave **Search** empty to see the table.
2. Choose **Project** or **Status** to narrow the list. **More filters** adds **Department**, **Visible to** and **Source**.
   Under **Source**, choose **Solution Form**, **Jira import**, **CSV**, **Manual** or **Update**.
3. Turn on **Mine** to see solutions you wrote. Turn it off to include other writers.
4. Select **Title**, **Project**, **Review due** or **Updated** in the header to sort.
5. Check **Helpful** for the percentage and number of ratings. Use the page numbers to see more rows.

**Result**

The table shows matching solutions, most recently updated first by default. Changing a filter returns you to the first page.

Screenshot: Solutions, table with Mine enabled and Status selected

**If something goes wrong**

- “No results found.” Turn off **Mine** and try **All statuses** or **All Projects**.
- “Something went wrong. Please try again later.” Select **Try again** to reload the table.

## Search for a solution by problem

**Who can do this**

Ticket Resolvers and Project Managers.

1. Open **Solutions**. Describe the problem in **Search** using up to 200 characters.
2. Select **Search** or press **Enter**.
3. Use **Status** to choose **Published**, **Needs update** or **All statuses**.
4. Check each excerpt, project, department and scope. Select a result title to open **Ticket Detail**.
5. To return to the table from the results, use the clear icon in **Search**.

**Result**

Ranked cards replace the table. Searches include only **Published** and **Needs update** solutions, even with **All statuses** selected.

Screenshot: Solutions, ranked results with a Needs update warning

**If something goes wrong**

- “This Solution may be outdated or wrong” appears on **Needs update** results. Check the reports on the ticket.
- “No results found.” Change the search words or broaden the filters.

## Read a ticket and its evidence

**Who can do this**

Ticket Resolvers and Project Managers with access to the ticket.

1. In **Solutions**, select a title in the table or search results.
2. Check the status beside the title. Under **Details**, check **Project**, **Department**, **Author** and **Resolved date**.
3. Under **Details**, check **Visible to** for **Department**, **Whole company** or **This Project only**.
4. Under **Solution**, read **Symptoms**, **Root cause**, **Resolution steps**, **Workaround** and **Scope**. Read **Description** below it.
5. Check **Review comment** when present. For **Pending review**, check **Review due date** under **Details**.
6. Select a linked filename under **Evidence** or follow **Source link** under **Details** when available.

**Result**

**Ticket Detail** shows the solution, its use count and available supporting files. Linked sources and evidence open in new tabs.

Screenshot: Ticket Detail, solution sections and linked evidence

**If something goes wrong**

- “You do not have permission to access this page.” You cannot open this ticket.
- “No Evidence files.” The ticket has no evidence files.
- “Something went wrong. Please try again later.” Select **Try again** to reload the ticket.

## Compare two versions

**Who can do this**

Ticket Resolvers and Project Managers who can see at least two versions of a ticket.

1. Open **Ticket Detail** and find **Versions**. The list starts with the oldest visible version. Select **Compare versions**.
2. Select a linked version to open its details. The list marks the open version **(Current)**.
3. Beside **Compare**, choose the base version. Beside **with**, choose the second version.
4. Compare **Symptoms**, **Root cause**, **Resolution steps**, **Workaround** and **Scope** side by side.

**Result**

The left side marks removed words. The right side marks added words.

Screenshot: Ticket Detail, Versions with two different versions selected

**If something goes wrong**

- “Something went wrong. Please try again later.” Select **Try again** to reload the version that failed.

## Give feedback on a published solution

**Who can do this**

Ticket Resolvers and Project Managers who can open a **Published** ticket.

1. Open **Ticket Detail** and select **Give feedback**.
2. In **Give Feedback**, choose **Helpful** or **Not helpful** under **Helpful?**
3. Optionally enter a **Comment** of up to 500 characters.
4. Select **Send** to save your choice or **Cancel** to discard it.

**Result**

The window closes. T-Solve shows “Thank you for your feedback.”
Sending feedback again replaces your earlier rating and comment for that ticket.

**If something goes wrong**

- “The Helpful? field is required.” Choose one rating.
- “Comment must not exceed 500 characters.” Shorten your comment.

## Report an outdated or wrong solution

**Who can do this**

Ticket Resolvers and Project Managers who can open a **Published** ticket.

1. Open **Ticket Detail** and select **Report outdated or wrong**.
2. Explain the problem in **Reason**. Use up to 1,000 characters.
3. Select **Send** to report it or **Cancel** to leave the ticket unchanged.

**Result**

The ticket changes to **Needs update**. The warning shows the report, including your name, the time and your reason.

**If something goes wrong**

- “The Reason field is required.” Describe the problem before sending.
- “Reason must not exceed 1000 characters.” Shorten the reason.

## Start and save a solution update

**Who can do this**

The original writer, the person assigned the update or a Project Manager for the project.
The ticket must show **Needs update** and have no newer open version.

1. Open **Solutions**, choose **Needs update** under **Status** and select the ticket title.
   You can also open **Solution update assigned to you** from **Notifications**.
2. Read any reports under the warning.
3. Select **Update Solution**. This immediately changes the old version to **Unpublished**.
4. In **Draft Solution**, check the copied fields against **Reports on previous version**.
5. Edit **Title**, **Description** and **Resolved date** as needed. Choose today or an earlier date.
6. Update **Symptoms**, **Root cause**, **Resolution steps**, **Workaround** and **Scope**.
7. Select **Save** to keep the draft.

**Result**

T-Solve shows “Changes saved successfully.” The new version stays in **Draft**.
You can save a draft before completing **Root cause** and **Resolution steps**.
Use **Back to Ticket Detail** to view the previous ticket.

Screenshot: Update Solution, Draft Solution beside Reports on previous version

**If something goes wrong**

- “Title must not exceed 200 characters.” Shorten the title.
- “Description must not exceed 10000 characters.” Shorten the description.
- “Something went wrong. Please try again later.” Check whether another update has already started.

## Submit a draft for review

**Who can do this**

The writer of the new version.

1. In the [draft you started](#start-and-save-a-solution-update), complete **Root cause** and **Resolution steps** under **Draft Solution**.
2. Check all five solution sections. Keep their combined length within 10,000 characters.
3. Select **Submit**.

**Result**

T-Solve saves the changes and opens **Ticket Detail** with **Pending review**.
The message says “Solution submitted. It is now waiting for review.”

**If something goes wrong**

- “The Root cause field is required.” Fill in **Root cause**.
- “The Resolution steps field is required.” Complete **Resolution steps**.
- “Solution must not exceed 10000 characters.” Shorten the combined solution text.

## Discard a draft

**Who can do this**

The draft writer or a Project Manager for that project, while the version is in **Draft**.

1. In the open **Draft Solution** editor, select **Abandon**.
2. Read “Delete this draft? This cannot be undone.”
3. Select **Delete draft** to delete it permanently or **Cancel** to keep it.

**Result**

T-Solve deletes the draft and returns to the previous ticket. Its status becomes **Needs update** again.

**If something goes wrong**

- “You do not have permission to access this page.” Check that you wrote the draft or manage its project.
- “Something went wrong. Please try again later.” Check whether the version is still in **Draft**.

## Revise and resubmit a returned update

**Who can do this**

The writer of a new version with **Source** set to **Update** and **Status** set to **Changes requested**.

1. Open **Solutions** with **Search** empty. Turn on **Mine** and choose **Changes requested** under **Status**.
2. Select the ticket title. Read the manager's comment and select **Edit and resubmit**.
3. Revise the solution. Keep **Root cause** and **Resolution steps** filled in, even when selecting **Save**.
4. Select **Submit** to send the revised version back for review.

**Result**

The version returns to **Pending review**. The change request comment clears. **Abandon** is unavailable for returned updates.

**If something goes wrong**

- “The Root cause field is required.” Restore the missing explanation before saving.
- “The Resolution steps field is required.” Add the steps before saving or submitting.

## Change an issue status in My Tickets

**Who can do this**

Ticket Resolvers and Project Managers for Jira issues assigned to them.

1. Open **My Tickets**. Filter by **Project** or **Status**. Turn on **Show done** to include issues in the Done category.
2. Select **Refresh** to update the list now. It also refreshes every 60 seconds while visible.
3. Use the page numbers to browse 20 issues at a time. Select **Load more** when available to add up to 100 more.
4. In the issue's row, select its current **Status** and choose an available status from Jira.
5. If you have an open draft on a Done issue, select **Write the Solution**. The issue opens in a new Jira tab so you can continue your draft.

**Result**

The row shows the new status from Jira. T-Solve shows “Changes saved successfully.”

**If something goes wrong**

- “Your account is not matched with a Jira account. Ask your Admin for help.”
- “No status change is available for this issue.” Check the issue in Jira using its **Issue key**.
- “This change needs more information. Open the issue in Jira.” Select **Open in Jira**.
- “ITSUP-1001 is no longer assigned to you. Its status was not changed.” The message shows your issue key in place of ITSUP-1001.
- “Jira did not change the status of ITSUP-1001. Try again or open the issue in Jira.”
- “Showing your 500 most recently updated issues. Use the filters or open Jira to see the others.”

## Check issues in your projects

**Who can do this**

Ticket Resolvers in the project and Project Managers who manage it.

1. Open **Issue Assist**. Choose **Project** to narrow the list to a project you work on.
2. Use **Outcome** to find issues such as **Handed to a Resolver** or **Waiting for reporter**.
3. Choose **Simple** or **Complex** under **Classification**. Select an issue key.
4. Check **Confidence**, **Outcome** and **Suggested solution**. Under **Sources**, select an available **Ticket** or **Wiki** title.
5. Read **Timeline** for earlier actions. Select **Open in Jira** when available.

**Result**

You can see project issues alongside issues you reported. **All Projects** clears the project filter.

**If something goes wrong**

- “No results found.” Broaden the filters. This message also appears for issues you cannot open.
- “Something went wrong. Please try again later.” Select **Try again** in the affected area.

## Decide whether two issues are duplicates

**Who can do this**

Ticket Resolvers in the issue's project when a possible duplicate still needs a decision.

1. In **Issue Assist**, select an issue with a duplicate warning.
2. Check **Possible duplicate of**. Follow the other issue key when linked and compare the issues.
3. Choose **Confirm** if they match or **Not a duplicate** if they differ.
4. Select the same button in the dialog. Use **Cancel** to leave the decision open.

**Result**

Confirmation links the issues in Jira. Dismissal can trigger a suggestion in Jira.
Check **Timeline** for **Duplicate linked** or **Duplicate dismissed**.

Screenshot: Issue Assist, possible duplicate with both decision buttons

**If something goes wrong**

- “Something went wrong. Please try again later.” Check **Timeline** for **Action failed** before trying again.
- “You do not have permission to access this page.” Check your **Role in Project** on **My Profile**.

## Mark a suggestion as wrong

**Who can do this**

Ticket Resolvers in the issue's project who have not marked this suggestion before.
The suggestion must have a ticket source.

1. In **Issue Assist**, open the issue and check **Suggested solution** and **Sources**.
2. Beside **Wrong marks**, select **Mark as wrong**.
3. Under **Reason**, choose **Not relevant**, **Outdated**, **Incorrect** or **Other**.
4. For **Other**, enter **Details** of up to 500 characters.
5. Select **Mark as wrong** in the dialog.

**Result**

Your entry appears under **Wrong marks**. The button disappears for this suggestion.

**If something goes wrong**

- “The Reason field is required.” Select a reason.
- “The Details field is required.” Explain why you chose **Other**.

## Find your assigned knowledge gaps

**Who can do this**

Ticket Resolvers can see gaps assigned to them. Project Managers and Knowledge Managers can also see gaps within their access.

A knowledge gap groups similar chatbot questions without answers and issues without suggestions. Each question or issue counts as a signal.

1. Open **Knowledge gaps**. Under **Status**, choose **Open**, **Closed** or **All**.
2. Select **Assigned to me**. Use **Department** to narrow the list.
3. Check **Signals (30 days)** and **Due date**. Look for **Overdue** or **Reopened**.
4. Select a **Title** to read **Details** and any **Examples**. Select a linked issue key to open **Issue Assist**.
5. Follow **Link** or **Previous link** when available. Select **Back to Knowledge gaps** to return.

**Result**

You see the topic, its assignee and examples of the questions or issues behind it.

Screenshot: Knowledge gaps, open topics filtered by Assigned to me

**If something goes wrong**

- “No Knowledge gaps here.” Try **All** and **All Departments**.
- “No results found.” The topic may be missing or outside your access.
- “Something went wrong. Please try again later.” Select **Try again** to reload.

## Close a gap with a solution or Wiki page

**Who can do this**

The assignee, a Knowledge Manager or a Project Manager who manages a project in the gap's department.

1. In **Knowledge gaps**, select an **Open** topic and read any **Examples**.
2. Select **Close**.
3. Choose **Solution** to search published solutions or **Wiki page** to search documents.
   Type search words and select a result. **Solution** search requires **Ticket Resolver** or **Project Manager**.
4. If you already have the address, choose **Paste a link** instead. Paste the ticket or document link from this workspace.
5. Select **Save**. To leave the gap open, select **Cancel**.

**Result**

T-Solve shows “Changes saved successfully.” The topic shows **Closed**, **Closed by**, **Closed at** and **Link**.

Screenshot: Knowledge gaps, Close dialog with a solution selected

**If something goes wrong**

- “Choose a Published Solution or a Wiki page you can open.” Check the link and your access.
- “This Knowledge gap is closed.” Check the existing **Link** under **Details**.
- “No results found.” Try other search words.
