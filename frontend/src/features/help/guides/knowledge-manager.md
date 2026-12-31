# Knowledge Manager guide

See [all roles and their screens](getting-started.md#what-each-role-can-open) and the [Employee guide](employee.md) for shared tasks.
In **Wiki**, select a Space marked **Knowledge Manager** to manage it.

- [Organize folders](#create-rename-or-move-a-folder) or [delete an empty folder](#delete-an-empty-folder).
- [Publish documents](#upload-and-publish-documents), [restore a document](#move-a-document-to-the-trash-or-restore-it) or [delete it permanently](#delete-a-document-permanently).
- [Manage access](#change-who-can-read-a-space), [link Confluence](#link-an-empty-space-to-confluence), [refresh pages](#refresh-confluence-pages-or-replace-the-token) or [unlink Confluence](#unlink-confluence).
- [Assign knowledge gaps](#assign-a-knowledge-gap) or [rename a topic](#rename-a-knowledge-gap).

## Create, rename or move a folder

**Who can do this**

Knowledge Managers of a Space without a Confluence link.

1. Open **Wiki** and select the Space under **Spaces**.
2. Select **New folder**. For an existing folder, open its actions menu and select **Rename** or **Move**.
3. In **Folder**, enter a **Name** of up to 100 characters.
4. Choose **Top level** or another **Parent folder**. You cannot move a folder under itself or its children.
5. Select **Save**.

**Result**

The folder tree shows the new name or location. Moving a folder moves its subfolders too.

Screenshot: Folder, Parent folder expanded during a move

**If something goes wrong**

- “A folder with this name already exists here.” Change the name or parent.
- “Folders can have at most three levels.” Choose a higher parent. Count the deepest subfolder too.

## Delete an empty folder

**Who can do this**

Knowledge Managers of a Space without a Confluence link.

1. In **Wiki**, select your Space. Check that the folder contains no subfolders or documents, including documents in **Trash**.
2. Open the folder's actions menu and select **Delete**.
3. **Warning. You cannot restore a deleted folder from Trash.** Check the folder name before selecting **Delete** again.

**Result**

The folder disappears from the tree. T-Solve shows “Changes saved successfully.”

**If something goes wrong**

- “This folder contains 2 folder(s) and 3 document(s). Move or delete them first.”
  The counts depend on the folder. Reopen **Delete** after emptying the folder.

## Upload and publish documents

**Who can do this**

Knowledge Managers of a Space without a Confluence link.

1. In **Wiki**, select the Space and destination folder. Select **Upload documents**.
2. Check **Folder**. Choose **Top level** to publish outside a folder.
3. Set **Visibility** before adding files. **Department** is the default. **Company-wide** shares the document across the company.
4. Under **Files**, add up to ten PDF or DOCX files. Each file can be up to 10 MB.
5. Check **Extracted text** and **Words** for each file. Review its **Visibility**, **Title** and suggested **Type**.
6. Edit each row as needed. Keep titles within 200 characters. Select **Remove** beside any unreadable or unwanted file.
7. Check that every **Result** says **Ready**. Select **Publish** or select **Cancel** to leave without publishing.

**Result**

T-Solve returns to the destination folder. Check **Index** in **Preview** for indexing progress.

Screenshot: Upload Documents, extracted text and editable rows ready to publish

**If something goes wrong**

- “You can upload at most 10 files at a time.” Count files already in the table.
- “A document with this title already exists in this folder.” Change the affected **Title**.
- “The Title field is required.” Enter a title before publishing.
- “T-Solve retries automatically for about a day.” Check **Index** for the failure reason.

## Move a document to the trash or restore it

**Who can do this**

Knowledge Managers of the Space containing the uploaded document.

1. [Open the document](employee.md#read-or-download-a-document). Select **Delete**, check the title and select **Move to trash**.
2. To recover a document, select its Space in **Wiki**. Open **Space Settings** and select **Trash**.
3. Check **Title**, **Folder**, **Deleted by** and **Deleted on**. Select **Restore** on the matching row.

**Result**

T-Solve shows “Document moved to the trash.” The Wiki hides it and the Knowledge Chatbot stops using it.
Restoring returns it to its folder. T-Solve shows “Document restored.”

Screenshot: Space Settings, Trash with Restore and Delete permanently visible

**If something goes wrong**

- “A document with this title already exists in this folder.” After a successful restore, look for a title ending in “(restored)”.
- “This document is no longer available.” Check **Trash** again.

## Delete a document permanently

**Who can do this**

Knowledge Managers with a document in their Space's **Trash**.

1. Select the Space in **Wiki**. Open **Space Settings** and select **Trash**.
2. **Warning. Permanent deletion removes the document and its original file. You cannot undo it.**
3. Select **Delete permanently**. Check the title and select **Delete permanently** to confirm or **Cancel** to keep it.

**Result**

The row disappears from **Trash**. T-Solve shows “Changes saved successfully.”

**If something goes wrong**

- “This document is no longer available.” Check whether the document still appears in **Trash**.

## Change who can read a Space

**Who can do this**

Knowledge Managers of the selected Space.

1. In **Wiki**, select the Space and open **Space Settings**. Check **Department** and **Knowledge Manager**.
2. Open **Permissions**. Check **Departments** and **Users** for existing access.
3. Select **Grant access**. Choose one or more entries under **Departments** or **Users** and select **Save**.
4. To revoke a grant, select **Remove** on its row. Check the name and Space before selecting **Remove access**.

**Result**

The tables show who has access to **Department** documents. **Granted by** and **Date** identify each grant.

Screenshot: Space Settings, Permissions showing the locked Department and individual grants

**If something goes wrong**

- “This access belongs to the Department that owns this Space and cannot be removed.” The lock marks this row.
- “No results found.” The selection list has no matching candidates.
- “You do not have permission to access this page.” Check your access under **Spaces** in **Wiki**.

## Link an empty Space to Confluence

**Who can do this**

Knowledge Managers with an empty Space and an account that can read the Confluence space.

1. In **Wiki**, select a Space with no folders, documents or items in **Trash**.
2. Open **Space Settings** and select **Confluence**.
3. Enter **Space key**, **Email** and **API token**. Use **Manage API tokens** to open the token page.
4. Check **Permissions** before linking. Everyone who can view this Space can read pages without Confluence viewing restrictions.
5. Select **Link to Confluence**. **Choose Pages** opens.
6. Tick the pages to synchronise, or **All pages**. Ticking a page also ticks everything below it. Select **Save**.

**Result**

T-Solve queues the first synchronisation when you save the pages. The folders follow the Confluence page tree. The linked Space becomes read-only for documents and folders.
Only its Knowledge Managers can read pages with viewing restrictions in T-Solve.

Screenshot: Space Settings, Confluence showing the empty link form and access warning

**If something goes wrong**

- “Not linked.” If the form is missing, check the folders, documents and **Trash**.
- “No page is synchronised until you choose pages.” Select **Choose pages** and save a selection.
- “The Space key field is required.” Enter the Confluence space key.
- “Import from Confluence failed: UNAUTHORIZED.” Check the account and token.

## Refresh Confluence pages or replace the token

**Who can do this**

Knowledge Managers of a linked Space.

1. Select the Space in **Wiki**. Open **Space Settings** and select **Confluence**.
2. Check **Space key**, **Email**, **Linked** and **Last synchronisation**.
3. To change credentials, select **Replace API token**. Check **Email** and enter the new **API token**.
   **Warning. Saving replaces the stored credentials.** Select **Save** to replace them.
4. To change the synchronised pages, select **Choose pages**, change the ticks and select **Save**.
   **Warning. Pages you untick are permanently deleted from T-Solve.** They stay in Confluence.
5. Select **Sync now** to request a refresh. Check **Last synchronisation** again for the result.

**Result**

Synchronisation adds new pages, updates changed pages and deletes pages that are no longer in Confluence or no longer ticked. Pages added later below a ticked page are included. Folders follow the Confluence page tree. Only Knowledge Managers see the folders of restricted pages. You can [open a page at its source](employee.md#read-or-download-a-document).

**If something goes wrong**

- **Failed** beside **Last synchronisation** shows an error code. For “UNAUTHORIZED”, replace the token.
- “Import from Confluence failed: UNAUTHORIZED.” Check the credentials before trying again.

## Unlink Confluence

**Who can do this**

Knowledge Managers of a linked Space.

1. In **Wiki**, select the Space. Open **Space Settings** and select **Confluence**. Check **Space key**.
2. **Warning. Unlinking permanently removes every page of this Space from T-Solve. Pages skip Trash.**
3. Select **Unlink**. Check the Space name and select **Unlink** again to confirm.

**Result**

T-Solve removes the link. The empty Space can accept uploads and folders again.

**If something goes wrong**

- “Something went wrong. Please try again later.” Check the link before trying again.

## Assign a knowledge gap

**Who can do this**

Knowledge Managers can manage gaps across the workspace, including topics with **No Department**.
Project Managers can manage topics in departments where they manage a project.

1. Open **Knowledge Gaps**. Clear **Assigned to me** to include other people's topics.
2. Select **Open** and choose a **Department**. Select a topic title and check **Examples**.
3. Select **Assign**. Search **Assignee** for an active Ticket Resolver, Knowledge Manager or Project Manager.
4. Choose a **Due date** of today or later. Check the current assignment before selecting **Save**.

**Result**

**Details** shows the new **Assignee** and **Due date**. A new assignment replaces the previous one.
See [assigned gaps](resolver.md#find-your-assigned-knowledge-gaps) and [closing a gap](resolver.md#close-a-gap-with-a-solution-or-wiki-page).
Searching for a **Solution** requires **Ticket Resolver** or **Project Manager**.

Screenshot: Knowledge Gaps, Assign dialog with an assignee and due date

**If something goes wrong**

- “The due date cannot be in the past.” Choose today or a later date.
- “This Knowledge gap is closed.” Check **Status**.
- “You do not have permission to access this page.” Assignment alone does not grant management rights.

## Rename a knowledge gap

**Who can do this**

Knowledge Managers and Project Managers within the [same management scope](#assign-a-knowledge-gap).

1. Open **Knowledge Gaps**. Choose **All** under **Status** to include closed topics.
2. Select the topic title and choose **Rename**.
3. Enter a **Title** of up to 120 characters and select **Save**.

**Result**

The updated title appears on the topic. New signals keep the title you chose.

**If something goes wrong**

- “The Title field is required.” Enter a title.
- “Title must not exceed 120 characters.” Shorten the title.
