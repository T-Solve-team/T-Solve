# Project Manager guide

See [all roles and their screens](getting-started.md#what-each-role-can-open) and the [Employee guide](employee.md) for shared tasks.
The [Ticket Resolver guide](resolver.md) covers **Solutions**, ticket feedback, solution updates, [My Tickets](resolver.md#change-an-issue-status-in-my-tickets) and **Issue Assist**.
Your **Project Manager** role comes from Jira. You see tickets and settings only for the projects you manage.

- [Approve solutions](#approve-solutions), [reject them](#reject-solutions) or [request changes](#request-changes-to-a-solution).
- [Send expired solutions back](#send-expired-solutions-back-to-review), [handle solutions that need an update](#handle-solutions-that-need-an-update) or [check past decisions](#check-past-decisions).
- [Unpublish or re-publish a ticket](#unpublish-or-re-publish-a-ticket).
- Import tickets [from a CSV file](#import-tickets-from-a-csv-file), [from Jira](#import-tickets-from-jira) or [by hand](#add-one-ticket-by-hand).
- [Finish an import](#check-and-finish-an-import), [write missing solutions](#write-missing-solutions-in-an-import), [reopen a draft](#open-or-delete-an-import-draft) or [check past imports](#check-past-imports).
- [Manage knowledge gaps](#manage-knowledge-gaps).
- [Check your projects](#check-your-projects-and-members) and [change project settings](#change-project-settings).
- [Read the Knowledge Dashboard](#read-the-knowledge-dashboard).

## Approve solutions

**Who can do this**

Project Managers of the ticket's project. You can also approve a solution you wrote.

1. Open **Review**. **Waiting for review** lists the earliest **Review due** first. Use **Department** to narrow the list.
2. Select a **Ticket ID** to read the ticket. Check **Solution** and **Evidence**.
3. Optionally select **AI check**. It lists possible problems under **High**, **Medium** and **Low**.
   The findings only advise you. T-Solve does not save them or show them to the author.
4. Select **Approve** on the ticket. You can also select several tickets in the list and select **Approve** there.
   The checkbox in the table header selects this page; **Select all** beside the count takes every page.
5. In the dialog, check the number of tickets. Turn on **Use for the whole company** to share them beyond the department.
6. Select **Approve ticket** (or **Approve N tickets**) to publish or **Cancel** to keep the tickets waiting.

**Result**

The tickets change to **Published** and leave the list. T-Solve shows “3 ticket(s) approved and published.” with your count.

Screenshot: Review, Waiting for review with two tickets selected

Screenshot: Approve dialog, Use for the whole company turned off

**If something goes wrong**

- “No tickets are waiting for review.” Try **All Departments** or check **Expired**.
- “Restricted in Jira: this Project only” The selected solutions must stay within their project.
- “AI check unavailable” You can still approve, reject or request changes.
- The decision buttons stay unavailable when you select more than 500 tickets. Select fewer tickets.

## Reject solutions

**Who can do this**

Project Managers of the ticket's project, while the ticket shows **Pending review**.

1. In **Review**, open **Waiting for review**. Select one or more tickets, or open one by its **Ticket ID**.
2. **Warning. Rejected tickets are final. They never return to the review queue.**
   To let the author fix a solution, [request changes](#request-changes-to-a-solution) instead.
3. Select **Reject**. Enter one **Reason** of up to 1,000 characters for all selected tickets.
4. Select **Reject** in the dialog or **Cancel** to keep the tickets waiting.

**Result**

The tickets change to **Rejected**. T-Solve shows “1 ticket(s) rejected.” with your count.
Active authors receive the reason by email. A rejected new version returns the previous version to **Needs update**.

Screenshot: Reject Ticket, reason entered

**If something goes wrong**

- “The Reason field is required.” Enter a reason.
- “Reason must not exceed 1000 characters.” Shorten the reason.

## Request changes to a solution

**Who can do this**

Project Managers of the ticket's project, while the ticket shows **Pending review**.

1. In **Review**, open **Waiting for review**. Select one or more tickets, or open one by its **Ticket ID**.
2. Select **Request changes**.
3. Enter one **Comment** of up to 1,000 characters. Every selected ticket gets the same comment.
4. Select **Send**.

**Result**

The tickets change to **Changes requested** and leave the list. They return when the author submits again.
T-Solve shows “Changes requested. The author will see your comment in Jira and receive it by email if their Account is Active.”

**If something goes wrong**

- “The Comment field is required.” Explain what the author must change.
- “Request changes is only available for tickets submitted from the Solution Form in Jira.” Imported tickets do not support this action.

## Send expired solutions back to review

**Who can do this**

Project Managers of the ticket's project.

A solution expires when nobody decides on it by its **Review due date**.

1. Open **Review** and select **Expired**. Check **Expired on** and **Previous status**.
2. Select one or more tickets. Use **Department** to narrow the list first.
3. Select **Send back to queue**. T-Solve acts at once and does not ask you to confirm.

**Result**

The tickets return to **Waiting for review** with a new **Review due date**.
T-Solve shows “2 ticket(s) sent back to the review queue.” with your count.

**If something goes wrong**

- “No results found.” No expired tickets match the selected department.
- “Something went wrong. Please try again later.” Another Project Manager may have sent the ticket back already.

## Handle solutions that need an update

**Who can do this**

Project Managers of the ticket's project.

T-Solve moves a published solution here after a report, low ratings or wrong marks. It stops suggesting the solution.

1. Open **Review** and select **Needs update**. Check **Signals** for reports, the helpful percentage and wrong marks.
2. Check **Assignee** and **Open version** to see whether somebody already works on an update.
3. To ask for an update, select one ticket and select **Assign update**. Choose an **Assignee** and select **Assign**.
4. To keep the solution as it is, select one or more tickets and select **Still right**.
   Enter a **Reason** of up to 1,000 characters and select **Confirm**.
5. To take solutions out of use, select them and select **Withdraw**. Select **Withdraw** again to confirm.

**Result**

**Assign update** stores the assignee, who can then [update the solution](resolver.md#start-and-save-a-solution-update).
**Still right** publishes the solution again. **Withdraw** changes the ticket to **Unpublished**.

Screenshot: Review, Needs update with Signals and one ticket selected

**If something goes wrong**

- “The Reason field is required.” Explain why the solution is still right.
- “Something went wrong. Please try again later.” **Still right** does not work while a newer version is open. Check **Open version**.
- Your selection disappears when you change the page, order or **Department**. Select the tickets again.

## Check past decisions

**Who can do this**

Project Managers. The list covers the projects you manage.

1. Open **Review** and select **History**. The newest decisions come first.
2. Choose **Department** or **Decision** to narrow the list.
3. Choose both **From date** and **To date** for a period. Clear the field to remove it.
4. Read **Reason / comment**. Select a **Title** to open the ticket.

**Result**

Each row shows one decision, its date and the Project Manager who made it. You cannot change decisions here.

**If something goes wrong**

- “No results found.” Try **All decisions** or clear the dates.

## Unpublish or re-publish a ticket

**Who can do this**

Project Managers of the ticket's project.

1. Open **Solutions** and [open the ticket](resolver.md#read-a-ticket-and-its-evidence).
2. For a **Published** ticket, select **Unpublish**. Read “Unpublish this ticket? It will no longer appear in search or in Jira.”
3. For an **Unpublished** ticket, select **Re-publish**. Read “Re-publish this ticket? It will appear in search and in Jira again.”
4. Select the same button in the dialog to confirm or **Cancel** to change nothing.

**Result**

T-Solve shows “Ticket unpublished.” or “Ticket re-published.” The decision appears in **History**.

**If something goes wrong**

- **Re-publish** is missing when a newer version replaced the ticket or is still open. Check **Versions**.
- “Something went wrong. Please try again later.” Reload the ticket and check its **Status**.

## Import tickets from a CSV file

**Who can do this**

Project Managers, for active projects they manage.

1. Open **Import** and select **CSV**. Choose the **Project**.
2. Under **Import type**, choose **Tickets with a Solution** or **Tickets without a Solution**.
3. Select **Download template**. Fill in the file and save it as a UTF-8 CSV file of up to 10 MB.
   The template follows the import type you chose.
4. Under **CSV file**, add one .csv file. Select **Upload**.
5. [Check and finish the import](#check-and-finish-an-import) in **Import Preview**.

**Result**

**Import Preview** lists the rows. T-Solve has not published anything yet.
A new upload replaces your earlier unfinished CSV preview.

Screenshot: Import, CSV tab with a project and file chosen

**If something goes wrong**

- “Only CSV files are supported.” Save the file as CSV with UTF-8 text.
- “File size must not exceed 10 MB.” Split the file.
- “The file is missing required column(s): root_cause.” Add the columns named in the message.
- “No results found.” The file has headings but no rows.

## Import tickets from Jira

**Who can do this**

Project Managers, for active projects they manage.

1. Open **Import** and select **Jira**. Choose the **Project**.
2. Under **Resolved between**, choose the first and the last date. Neither date can be in the future.
3. Select **Pull from Jira**.
4. [Write the missing solutions](#write-missing-solutions-in-an-import). Then [finish the import](#check-and-finish-an-import).

**Result**

**Import Preview** lists resolved issues from that period. A new pull replaces an earlier Jira preview you did not save as a draft.

**If something goes wrong**

- “No results found.” Try a longer period.
- “Showing the first 100 issues. More issues match this date range; finish this import, then pull again.”
- “Import from Jira failed: 503.” The code depends on Jira's answer. Try again later or tell your Admin.

## Write missing solutions in an import

**Who can do this**

Project Managers, in an import from Jira or of **Tickets without a Solution**.

1. In **Import Preview**, find rows with the result **Needs Solution**.
2. Optionally select **AI fill** to draft up to 100 rows. Select **Stop** to end drafting early.
3. Select the title of a row. Check the draft or write the solution yourself.
   Fill in **Root cause** and **Resolution steps**.
4. Check any “Possible …” warning above the text. Remove passwords, personal data and other sensitive details.
5. Select **Apply** to save the row.
   **Warning. Apply & publish publishes the row at once, without a review.**
6. To write the same solution for several rows, select them and select **Fill Solution**.

**Result**

Completed rows change to **Valid**. The **Summary** shows how many rows still need a solution.

Screenshot: Import Preview, AI-drafted rows and the Needs Solution count

Screenshot: Import Ticket Preview, editable solution with a sensitive data warning

**If something goes wrong**

- “AI could not draft” Write that solution yourself.
- “AI could not check this text; only the patterns were checked.” Read the whole draft for sensitive details.
- “Replace the solution of 2 issue(s) that already have one?” **Fill Solution** would overwrite existing text. Check your selection.
- “An AI fill is still running or stopping in this Workspace. Try again in a few minutes.”

## Check and finish an import

**Who can do this**

The Project Manager who started the import.

1. In **Import Preview**, check the counts under **Summary** and the errors below the **Result** of each row.
2. Select a title to read the whole row. Open every AI draft marked **Not opened**.
3. Select unwanted rows and select **Remove**.
4. **Warning. Finishing publishes the valid rows at once, without a review.**
5. Select **Confirm** for a CSV file or **Finish** for Jira.
6. To continue a Jira import later, select **Save as draft** instead. Select **Cancel** to leave without importing.

**Result**

T-Solve shows “Import completed: 12 ticket(s) published, 3 skipped.” with your counts.
The tickets appear in **Solutions** and the import appears in **Import**, **History**.
T-Solve deletes an unsaved preview after about a day.

**If something goes wrong**

- “2 row(s) have errors and will not be imported. See the details below.” Fix them in the file and upload again, or continue without them.
- “2 row(s) still need a Solution or have errors. Write their Solutions or remove them before you confirm.”
- “Ticket ID ABC-12 already exists. Use a new ID.” Remove the row or change its ID in the file.
- “Ticket ID ABC-12 appears more than once in this file.” Keep one row for each ID.
- “2 AI-drafted row(s) have not been opened. Publish them anyway?” Go back and read the drafts first.
- “Import failed. No tickets were imported. Please try again.” Check whether another import added the same ID.
- “Leave this import? Nothing has been imported. To import this file later, upload it again.” This applies to CSV files.
- “Leave this import? Nothing has been imported. Unsaved changes will be lost unless you save a draft.” Select **Save as draft** to keep a new Jira import.
- “Leave this import? Nothing has been imported. Your changes are already saved in the draft.” Open the saved Jira import again under **Drafts**.

## Add one ticket by hand

**Who can do this**

Project Managers, for active projects they manage.

1. Open **Import** and select **Manual entry**. Choose the **Project**.
2. Enter a **Ticket ID** of up to 50 characters and a **Title** of up to 200 characters.
3. Enter a **Description** of up to 10,000 characters. Optionally choose a **Resolved date** of today or earlier.
4. Fill in **Root cause** and **Resolution steps**. Add **Symptoms**, **Workaround** and **Scope** when useful.
5. Under **Evidence**, add up to five files if needed.
6. **Warning. Publish makes the ticket visible at once, without a review.** Select **Publish**.
   Select **Save as draft** to continue later.

**Result**

**Publish** adds the ticket and clears the form. T-Solve shows “Import completed: 1 ticket(s) published, 0 skipped.”
**Save as draft** shows “Draft saved. Only you can see it.”

Screenshot: Import, Manual entry with the solution sections filled in

**If something goes wrong**

- “The Root cause field is required.” Fill in the missing field.
- “Ticket ID ABC-12 already exists. Use a new ID.” Enter another ID.

## Open or delete an import draft

**Who can do this**

The Project Manager who saved the draft.

1. Open **Import**. Select **Drafts** and find the draft by **Type**, **Project** and **Date saved**.
2. Select **Open** to continue.
3. **Warning. You cannot restore a deleted draft.** To delete one, select **Delete** on its row.
   Read “Delete this draft? This cannot be undone.” and select **Delete** again.

**Result**

**Open** shows the saved rows or form. A deleted draft disappears from the table.

**If something goes wrong**

- “No results found.” You have no saved drafts. Other people's drafts are not visible to you.

## Check past imports

**Who can do this**

Project Managers. The list covers the projects you manage.

1. Open **Import** and select **History**.
2. Choose **Project**, **Source** or a **Date range**. Select **Clear date range** to remove the dates.
3. Check **Published**, **Removed / errors** and **Status**.

**Result**

Each row shows one import with its file or date range.

**If something goes wrong**

- “No results found.” Try **All managed Projects** and **All sources**.
- **Failed** under **Status** means the import published no tickets. Read the message below it.

## Manage knowledge gaps

**Who can do this**

Project Managers, for topics in departments where they manage a project.

1. Open **Knowledge Gaps**. Clear **Assigned to me** to see all topics you can open.
2. Select a topic title and read **Examples**.
3. [Assign the topic](knowledge-manager.md#assign-a-knowledge-gap) or [rename it](knowledge-manager.md#rename-a-knowledge-gap).
4. To answer it yourself, select **Write Solution**, fill in the form and select **Publish**. Then select **Close the Knowledge gap**.
5. When a solution or Wiki page answers it, [close the topic](resolver.md#close-a-gap-with-a-solution-or-wiki-page).

**Result**

**Details** shows the current **Assignee**, **Due date** and **Status**.

**If something goes wrong**

- “No Knowledge gaps here.” Try **All** under **Status** and **All Departments**.

## Check your projects and members

**Who can do this**

Project Managers, for the projects they manage.

1. Open **Jira Integration**. Check **Department**, **Resolvers** and **State** for each project.
2. Select a **Jira project key** to open **Project Detail**.
3. Select **Members** to see each person's **Role** and when they were added.

**Result**

You see who manages and works on the project. The list comes from Jira. To change it, change the project's people in Jira.

Screenshot: Project Detail, Members tab

**If something goes wrong**

- “Waiting to complete” The project needs a Project Manager and a department. Read the reason and tell your Admin.
  Issue Assist stays off for the project until then.
- “Removed” An Admin deactivated the project. You can read its settings but not change them.

## Change project settings

**Who can do this**

Project Managers of the project and Admins.

1. In **Jira Integration**, select the **Jira project key**. Select **Settings**.
2. Turn **Issue Assist** on or off. Choose a **Confidence threshold** or keep the workspace default.
   A higher threshold sends fewer suggestions.
3. Turn **Automatic closing** on to remind reporters and close unanswered issues.
   Set **Reminder after (working hours)** and **Close after the reminder (working hours)**.
4. Choose a **Default Resolver** or **None**.
5. Under **Needs update**, set when ratings and wrong marks flag a solution. Leave a field empty to use the default.
6. Set **Review deadline (working days)**. The new value applies to solutions submitted afterwards.
7. Select **Save**.

**Result**

T-Solve shows “Changes saved successfully.”

Screenshot: Project Detail, Settings with Automatic closing turned on

**If something goes wrong**

- A message below a field shows the allowed values. Correct the field and select **Save** again.
- “Automatic closing cannot be turned on: the Jira project ABC has no status in the Done category.” Ask your Jira administrator to add one.

## Read the Knowledge Dashboard

**Who can do this**

Project Managers, for their own department. Admins can choose any department.

1. Open **Knowledge Dashboard**. Choose a **Period**. For **Custom range**, choose both dates.
2. Choose a **Project** or keep **All Projects**.
3. Read **What Issue Assist did** and **Resolution time** for the effect on Jira issues.
4. Read **Solutions** for work waiting on you, such as **Pending review**, **Expired** and **Needs update**.
5. Read **Solution outcomes**, **Knowledge coverage** and **Reuse & feedback** for the quality of published tickets.
   Project Managers can open a ticket from **Top 5 tickets** or **Bottom 5 tickets**.

**Result**

The figures cover the period and project you chose. A note shows any section that counts the whole department.

Screenshot: Knowledge Dashboard, 30 days for one department

**If something goes wrong**

- “These figures are computed every night and are not available yet.” Check again tomorrow.
- “Not enough data: fewer than 10 resolved Issues in the 3 months before Issue Assist was turned on.” T-Solve cannot compare resolution times yet.
- “No results found.” Choose a longer period or **All Projects**.
