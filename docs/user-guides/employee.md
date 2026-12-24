# Employee guide

Every T-Solve user has the **Employee** role. See [all roles and their screens](README.md#what-each-role-can-open).

- [Sign in](#sign-in-to-t-solve) or [check your access](#check-your-account-projects-and-spaces).
- [Find an answer](#find-an-answer-and-check-its-sources), [rate it](#rate-a-chatbot-answer) or [create a Jira issue](#create-a-jira-issue-from-the-chat).
- [Continue a conversation](#continue-a-saved-conversation) or [delete one](#delete-a-conversation).
- [Find a Wiki document](#find-a-wiki-document) or [open a file](#read-or-download-a-document).
- [Track an issue](#track-an-issue-you-reported) or [answer a suggestion](#tell-the-team-whether-a-suggestion-worked).
- [Read notifications](#read-and-manage-notifications) or [sign out](#sign-out-of-t-solve).

## Sign in to T-Solve

**Who can do this**

Employees with an active workspace account.

1. Open your company's T-Solve workspace site.
2. Select **Sign in with Google** under **Sign in to T-Solve**.
3. Sign in with your company Google account.

**Result**

T-Solve opens your requested page or your starting screen. Employees with no other roles start in **Knowledge Chatbot**.

**If something goes wrong**

- “This account is not registered in T-Solve. Please contact your Admin.”
- “Your session is not valid on this site. Please log in again.”

## Check your account, projects and spaces

**Who can do this**

All employees.

1. Select your name in the header, then select **My Profile**.
2. Under **Account**, check **Full name**, **Email** and **Roles**.
3. Under **Projects**, check **Jira project key**, **Department** and **Role in Project**.
4. Under **Spaces**, read **Spaces I can view**.

**Result**

You see your account details, project memberships and Wiki access. These details are read-only.

Screenshot: My Profile, Account, Projects and Spaces visible

**If something goes wrong**

- “Not a member of any Project.” Your project list is empty.
- “No Spaces found” means you have no listed spaces. You can still browse **Company-wide** in **Wiki**.

## Find an answer and check its sources

**Who can do this**

All employees can read cited solutions in the chat.
**Solutions**, **Ticket Detail** and **Give feedback** require **Ticket Resolver** or **Project Manager**.
See the [Ticket Resolver guide](resolver.md) for those tasks.

1. Open **Knowledge Chatbot** and select **New conversation**.
2. Describe your problem in **Question**. Use **Shift+Enter** to add a line.
3. Press **Enter** or select the **Send** arrow. Wait for the answer before sending another question.
4. Select a numbered reference in the answer to highlight its source.
5. Select a linked **Wiki document** title to read the document.
6. For **Solution from a ticket**, read **Root cause** and **Resolution steps** directly below the citation.
   Check **Workaround** and **Scope of applicability** when shown.

**Result**

The conversation shows your question and the reply. A sourced answer includes numbered references to knowledge you can access.
The warning “This Solution may be outdated or wrong” flags a solution marked **Needs update**.

Screenshot: Knowledge Chatbot, answer with a highlighted citation and a ticket solution

**If something goes wrong**

- “The Question field is required.” Enter a question before sending.
- “Question must not exceed 1000 characters.” Shorten your question.
- “I could not find an answer in the knowledge you can access. You can create an issue in Jira to ask for help.”
- “This document is no longer available.” The citation no longer opens the document.

## Rate a chatbot answer

**Who can do this**

All employees who see rating buttons under a reply.

1. Open **Knowledge Chatbot** and find the reply.
2. Select **Helpful** or **Not helpful** below that reply.
3. To change your rating, select the other button. To remove it, select the highlighted button again.

**Result**

The selected rating stays highlighted when you reopen the conversation. Removing it clears the highlight.

**If something goes wrong**

- “Something went wrong. Please try again later.” Your previous rating stays in place.

## Create a Jira issue from the chat

**Who can do this**

Employees with a matching Jira account and an available department.

1. In **Knowledge Chatbot**, find the reply about your problem.
2. Select **Create issue** if the chatbot found no answer. After an answer, select **Create issue anyway**.
3. In **Create Jira issue**, review **Summary** and **Description**. Edit the prepared text as needed.
4. Choose **Department**. Select **Create in Jira**, or select **Cancel** or **Close** to discard the prepared issue.
5. After creation, select the issue key under the reply to open Jira.

**Result**

The issue link replaces the creation button. You can find it again in the saved conversation.

Screenshot: Knowledge Chatbot, Create Jira issue form with a department selected

**If something goes wrong**

- “The Summary field is required.” Enter a summary of up to 255 characters.
- “You cannot create a Jira issue here: your T-Solve account matches no Jira account. Ask your Admin to use the same email in Jira.”
- “Jira refused to create the issue. Check your Jira account, then try again.”
- “Jira cannot be reached right now. Try again later.”

## Continue a saved conversation

**Who can do this**

All employees with saved conversations.

1. Open **Knowledge Chatbot**. Find the conversation title in the list, newest first.
2. Select **Show more** to see older conversations. Hover over a shortened title to read it.
3. Select the title. Enter a follow-up question and select **Send**.
4. To start a separate discussion, select **New conversation**.

**Result**

The follow-up appears with the earlier questions and answers. A new conversation starts empty.

**If something goes wrong**

- “Something went wrong. Please try again later.” Select **Retry** if the list or conversation fails to load.

## Delete a conversation

**Who can do this**

Employees with a saved conversation.

1. Open **Knowledge Chatbot** and wait for any pending reply.
2. Select the **Delete** icon beside the conversation title.
3. Check the title in the confirmation. Select **Delete** to delete permanently or **Cancel** to keep it.

**Result**

The conversation disappears from the list. If it was open, an empty conversation replaces it.

**If something goes wrong**

- “Something went wrong. Please try again later.” A failed deletion leaves the conversation in the list.

## Find a Wiki document

**Who can do this**

All employees.

1. Open **Wiki**. Select **Company-wide** for documents shared across the company.
2. Select a space under **Spaces**. Choose **Top level** or select a folder. Expand folders to see their subfolders.
3. To search across accessible documents, enter words in **Search** and press **Enter**.
4. Select a document title to preview it. After a search, select **Clear search** to return to browsing.

**Result**

The first document appears in **Preview** until you select another title. The preview shows **Owner**, **Updated** and **Type**.

Screenshot: Wiki, space folders beside search results and a document preview

**If something goes wrong**

- “No results found.” Try different words or another folder.
- “Search must not exceed 200 characters.” Shorten the search.
- “Something went wrong. Please try again later.” Select **Try again** in the affected area.

## Read or download a document

**Who can do this**

Employees who can view the document.

1. In **Wiki**, select the document title and choose **Open** in **Preview**.
2. Read the document and check **Visibility**, **Space**, **Folder** and **Updated**.
3. For an uploaded file, select **Download** to save a copy.
4. For a linked Confluence page, select **Open in Confluence** to visit the source.

**Result**

You can read the document in T-Solve. The Confluence link opens in a new tab.

**If something goes wrong**

- “This document is no longer available.” Return to **Wiki** to find another document.
- “No longer at the source” warns that a Confluence page is missing from its source.

## Track an issue you reported

**Who can do this**

Employees whose T-Solve email matches the reporter email recorded from Jira.

1. Open **Issue Assist**. Use **Outcome** or **Classification** to narrow the list.
2. For a date range, choose **From** and **To** under **Date**.
3. Select an issue key. Check **Classification**, **Confidence** and **Outcome**.
4. Read **Suggested solution** and **Sources** when available. Select a linked **Wiki** title to read it.
5. Check **Wrong marks** and read **Timeline** from oldest to newest.
6. Select **Open in Jira** when available to view the original issue.

**Result**

You can see what happened to the issue. Restricted sources appear as a count.

Screenshot: Issue Assist, selected issue with its outcome, sources and timeline

**If something goes wrong**

- “No results found.” Try **All outcomes** and **All classifications**. Use **Clear date range** if the dates are invalid.
- “Something went wrong. Please try again later.” Select **Try again** beside the list or details that failed.

## Tell the team whether a suggestion worked

**Who can do this**

The issue reporter with an answer link in Jira. You can answer without signing in to T-Solve.

1. Read the suggestion in the Jira comment.
2. Select **Solved** if the suggestion worked. Select **Not solved** if you need help from a person. A page opens; nothing is recorded yet.
3. Confirm with **Yes, close my issue** or **Send it to a person**.
4. After **Not solved**, you can enter one line in **Reason (optional)**. Select **Send** to share it.

**Result**

For **Solved**, the page says “Thank you. Your issue is closed.”
For **Not solved**, it says “Your issue goes to a person on the team.”
If you send a reason, the page says “Thanks, your reason was added.”

**If something goes wrong**

- “Reason must not exceed 500 characters.” Shorten your explanation.
- “You already answered: Not solved.” The first answer still stands.
- “Something went wrong. Please try again later.” If prompted, try the link again later.

## Read and manage notifications

**Who can do this**

All employees.

1. Select the **Notifications** bell in the header to see the five newest notifications.
2. Select a linked headline to open its destination. Plain headlines have no link.
3. To open the full list, choose **See all** from the bell.
4. Choose **Unread** or **All**. Use the page numbers for older entries.
5. Select **Mark as read** beside one unread entry or **Mark all as read** for the whole list.

**Result**

Opening a linked notification marks it as read. The bell hides the count at zero and shows **99+** above 99.

Screenshot: Notifications, Unread selected with the individual and bulk actions visible

**If something goes wrong**

- “No results found.” Select **All** to include read notifications.
- “Something went wrong. Please try again later.” Select **Try again** if the list failed to load.
- “You do not have permission to access this page.” The linked page requires access you lack.

## Sign out of T-Solve

**Who can do this**

All signed-in employees.

1. Select your name in the header.
2. Select **Log out**. You can also find **Log out** under **Account** on **My Profile**.

**Result**

T-Solve clears your local session and returns you to sign-in.

**If something goes wrong**

- “Your session has expired. Please log in again.” Your session can expire before you select **Log out**.
- If sign-out fails, T-Solve still clears local data without an error message. The server session may remain active.
