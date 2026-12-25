# Admin guide

See [all roles and their screens](getting-started.md#what-each-role-can-open) and the [Employee guide](employee.md) for shared tasks.

- Start with [workspace setup](#set-up-the-workspace). Then [change company information](#change-company-information) when needed.
- [Create a department](#create-a-department), [edit it](#rename-a-department-or-set-its-default-project) or [check the Jira connection](#check-the-jira-connection).
- [Map Jira roles and groups](#map-jira-roles-groups-and-categories) and [synchronise people](#synchronise-people-from-jira).
- [Find a user](#find-a-user), [add one by hand](#add-a-user-by-hand) or [change roles](#change-a-users-roles-department-or-spaces).
- [Deactivate a user](#deactivate-a-user), [reactivate one](#reactivate-a-user) or [finish a hand-over](#finish-an-open-hand-over).
- [Turn a Jira project on or off](#activate-or-deactivate-a-jira-project).
- [Check the dashboard](#check-the-dashboard-and-project-settings) or [read the audit log](#read-the-audit-log).

## Set up the workspace

**Who can do this**

The first Admin of a new workspace.

1. Sign in. T-Solve opens **Workspace Setup** until somebody completes it.
2. Enter a **Company name** of up to 100 characters.
3. Enter the **Jira site address** of up to 200 characters.
4. Under **Working hours**, set **From**, **To**, **Working days** and **Time zone**.
   T-Solve counts reminders, automatic closing and review deadlines in working time.
5. Select **Save**.

**Result**

T-Solve shows “Changes saved successfully.” and opens **User List**.
Next, [map Jira roles and groups](#map-jira-roles-groups-and-categories).

Screenshot: Workspace Setup, company information and working hours

**If something goes wrong**

- “The Company name field is required.” Enter the name.
- “The end of the working hours must be later than the start.” Correct **From** or **To**.
- “Choose at least one working day.” Select a day under **Working days**.
- A message below **Jira site address** means T-Solve cannot use that address. Check it and try again.

## Change company information

**Who can do this**

Admins.

1. Open **Workspace Settings**. Find **Company information**.
2. Change **Company name** or the working hours.
3. Select **Save** to keep the changes or **Cancel** to discard them.

**Result**

T-Solve shows “Changes saved successfully.”

**If something goes wrong**

- “The end of the working hours must be later than the start.” Correct **From** or **To**.
- “Choose at least one working day.” Select a day under **Working days**.

## Check the Jira connection

**Who can do this**

Admins.

1. Open **Workspace Settings**. Under **Ticket trackers**, check **Status** and **Last update**.
2. Select the tracker to open **Tracker Detail**.
3. Check **Site address** and **Jira App**.

**Result**

**Connected** means T-Solve can work with your Jira site.

Screenshot: Tracker Detail, connected Jira site

**If something goes wrong**

- “Install the T-Solve Jira App on this Jira site.” Ask your Jira administrator to install the app. Then check the status again.

## Create a department

**Who can do this**

Admins.

1. Open **Workspace Settings** and select **New Department**.
2. Enter a **Department name** of up to 50 characters.
3. Select **Save**.

**Result**

The department appears in the list. You can now [map Jira groups and categories](#map-jira-roles-groups-and-categories) to it.

**If something goes wrong**

- “A Department with this name already exists.” Enter another name.
- “The Department name field is required.” Enter a name.

## Rename a department or set its default project

**Who can do this**

Admins.

1. In **Workspace Settings**, select the department name. Select **Edit** in **Department Detail**.
2. Change **Department name** if needed.
3. Choose a **Default Project** for issues that people create from the Knowledge Chatbot. Choose **None** to set no project.
4. Select **Save** to keep the changes or **Cancel** to discard them.

**Result**

**Department Detail** shows the new values.

Screenshot: Department Detail, editing the default project

**If something goes wrong**

- “A Department with this name already exists.” Enter another name.
- A message that a project cannot receive Chatbot issues gives the reason. Correct the project in Jira or choose another one.

## Map Jira roles, groups and categories

**Who can do this**

Admins.

1. Open **User List** and select **Jira mapping**.
2. Under **Jira project roles**, choose **Project Manager** or **Resolver** for each role you use. Keep **Not mapped** for the others.
3. Under **Jira groups**, choose the department for each group. This sets the department of the group's members.
4. Under **Jira project categories**, choose the department for each category. This sets the department of its projects.
5. Select **Save**.
6. [Synchronise people](#synchronise-people-from-jira) to apply the mapping now.

**Result**

T-Solve shows “Changes saved successfully.” The next synchronisation applies the new roles and departments.

Screenshot: Jira mapping, roles, groups and categories mapped

**If something goes wrong**

- A person whose groups map to several departments gets the mark **Department conflict** and no department. Correct the groups or the mapping.
- “Something went wrong. Please try again later.” T-Solve may not reach Jira. [Check the connection](#check-the-jira-connection).

## Synchronise people from Jira

**Who can do this**

Admins. T-Solve also synchronises by itself at regular intervals.

1. Open **User List** and select **Jira mapping**.
2. Under **Jira sync**, select **Sync now**.
3. Select **Refresh** to update the result. Check **Status**, **Created**, **Updated**, **Deactivated** and **Reactivated**.
4. Read the reasons under **Skipped users** and any **Warnings**.

**Result**

**Succeeded** means accounts, names, departments and project roles match Jira.
People removed from Jira become **Deactivated** in T-Solve.

Screenshot: Jira mapping, Jira sync result with skipped users

**If something goes wrong**

- **Failed** means the synchronisation changed nothing. Check the Jira connection and select **Sync now** again.
- A skipped person may hide their email in Jira or use an address outside your company domain. Correct this in Jira.

## Find a user

**Who can do this**

Admins.

1. Open **User List**. Enter part of a name or email in **Search**.
2. Choose **Role**, **Department** or **Status** to narrow the list.
3. Check the marks beside a name, such as **Department conflict**, **Hand-over open**, **Removed from Jira** or **Added by hand**.
4. Select a user to open **User Detail**.

**Result**

**User Detail** shows the account, its roles, **Projects** and **Managed Spaces**.

Screenshot: User List, filters and account marks

**If something goes wrong**

- “No results found.” Clear **Search** and try **All roles**, **All Departments** and **All**.

## Add a user by hand

**Who can do this**

Admins. Use this only for a person whom the Jira synchronisation cannot add.

1. Open **User List** and select **Add user**.
2. Enter an **Email** on your company's domain.
3. Optionally choose a **Department**.
4. Under **Roles**, add **Knowledge Manager** or **Admin** if needed. Everyone has **Employee**.
   **Project Manager** and **Ticket Resolver** come from Jira.
5. For a **Knowledge Manager**, choose the **Spaces** to manage.
6. Select **Save**.

**Result**

T-Solve shows “User account created successfully.” The person can sign in with that Google account.

Screenshot: Add user, Knowledge Manager with a Space selected

**If something goes wrong**

- “This email is already used by another account.” Find the existing user in **User List**.
- “This email belongs to a deactivated account. Reactivate it instead of adding a new one.” See [reactivate a user](#reactivate-a-user).
- “The email must belong to example.com.” Use an address on the company domain shown in the message.
- “Finance already has the maximum of 3 Knowledge Managers.” The message names your Space. Choose another Space or remove one manager first.

## Change a user's roles, department or Spaces

**Who can do this**

Admins.

1. In **User List**, open the user. Find **Roles**.
2. Add or remove **Admin** or **Knowledge Manager**.
3. For a **Knowledge Manager**, choose the **Spaces** to manage.
4. Change **Department** if needed. You cannot change it for a user marked **From Jira**.
5. Select **Save**. If **Hand Over Responsibilities** opens, choose a new Knowledge Manager for each Space and select **Save**.

**Result**

T-Solve shows “Changes saved successfully.”

**If something goes wrong**

- “You cannot remove your own Admin role.” Ask another Admin.
- “No other active Knowledge Manager is available. Add a Knowledge Manager first.” Give another user that role, then try again.
- To change **Project Manager** or **Ticket Resolver**, change the person's role on the Jira project.

## Deactivate a user

**Who can do this**

Admins, for any account except their own.

1. In **User List**, open the user. Check **Projects** and **Managed Spaces**.
2. **Warning. The user loses access to T-Solve.** Their tickets, decisions and history stay.
3. Select **Deactivate**, then **Deactivate** again to confirm.
4. If **Hand Over Responsibilities** opens, choose a new Knowledge Manager for each Space. Select **Deactivate**.

**Result**

**Status** changes to **Deactivated**. The new managers take over the Spaces.

Screenshot: Hand Over Responsibilities, one Space with a new manager chosen

**If something goes wrong**

- “You cannot deactivate your own account.” Ask another Admin.
- “You cannot deactivate the last active Admin.” Give another user the **Admin** role first.
- “No other active Knowledge Manager is available. Add a Knowledge Manager first.”
- A message names projects when the user is their only Project Manager. Add another Project Manager in Jira and synchronise.

## Reactivate a user

**Who can do this**

Admins.

1. In **User List**, choose **Deactivated** under **Status**. Open the user.
2. Select **Reactivate**. T-Solve acts at once and does not ask you to confirm.

**Result**

**Status** changes to **Active**. The user keeps their earlier roles and department.
Spaces that somebody else took over do not return by themselves.

**If something goes wrong**

- You cannot reactivate a user marked **Removed from Jira** here. Restore the person in Jira and [synchronise](#synchronise-people-from-jira).

## Finish an open hand-over

**Who can do this**

Admins. This applies when Jira removed a person who was the only Knowledge Manager of a Space.

1. In **User List**, find the user marked **Hand-over open** and open **User Detail**.
2. Select **Hand Over Responsibilities**.
3. Choose a new Knowledge Manager for each Space. Select **Hand over**.

**Result**

The mark disappears and the new managers can manage the Spaces.

**If something goes wrong**

- “No other active Knowledge Manager is available. Add a Knowledge Manager first.” Give another user that role, then try again.

## Activate or deactivate a Jira project

**Who can do this**

Admins.

1. Open **Jira Integration**. Check **State** for each project on your Jira site.
2. To use a project in T-Solve, select **Activate**. T-Solve acts at once and reads its people from Jira.
3. To stop using a project, select **Deactivate**. Read the message and select **Deactivate** again.
   T-Solve stops answering new issues. It keeps the project's solutions, members and settings.

**Result**

T-Solve shows “Changes saved successfully.” An activated project shows **Active** once it has a Project Manager and a department.

Screenshot: Jira Integration, projects in different states

**If something goes wrong**

- **Waiting to complete** shows what is missing. Add a Project Manager in Jira or [map the project's category](#map-jira-roles-groups-and-categories).
- “This Jira project is already active in T-Solve.” Reload the list.
- **Not in Jira** means Jira no longer lists the project. Check whether somebody deleted it or limited access.

## Check the dashboard and project settings

**Who can do this**

Admins, for every department and project.

1. Open **Knowledge Dashboard**. Choose a **Period** and a **Department** or keep **All Departments**.
2. Choose a **Project** after you choose its department. See [reading the figures](project-manager.md#read-the-knowledge-dashboard).
3. To change a project, open **Jira Integration** and select its **Key**. See [project settings](project-manager.md#change-project-settings).

**Result**

You see the figures for your choice. Ticket links in the dashboard work only for Project Managers.

**If something goes wrong**

- “These figures are computed every night and are not available yet.” Check again tomorrow.

## Read the audit log

**Who can do this**

Admins.

1. Open **Audit Log**. The newest entries come first. Select **Date and time** to change the order.
2. Choose an **Actor** by email, an **Action** or a **Date range**.
3. Read **Target** and **Summary**. Select **Clear date range** to remove the dates.

**Result**

Each entry shows who did what and when. You cannot change or delete entries.
**Jira sync** as the actor marks changes made by the synchronisation.

Screenshot: Audit Log, filtered by Role change

**If something goes wrong**

- “No results found.” Try **All actions** or a longer period.
