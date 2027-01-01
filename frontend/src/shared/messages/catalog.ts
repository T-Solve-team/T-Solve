export type MessageType = 'field' | 'inline' | 'toast' | 'confirm' | 'tooltip';

type MessageDefinition = {
  type: MessageType;
  /** Toasts only: which icon/colour the toast uses. */
  level?: 'success' | 'error' | 'info';
  text: string;
};

/**
 * System messages — Report3 System_Messages, copied exactly (guideline 06 §6); `report3-messages.json` is the
 * reference the catalog test checks every entry against (`npm run messages:report3` refreshes it).
 * `{name}` placeholders are filled by `msg()`; `{tracker_name}` defaults to the configured tracker ("Jira").
 *
 * type = how Report3 says it is shown: field (red text under the field or the upload area) · inline (in the
 * page, a table row, a preview row or a chat answer) · toast · confirm (confirm dialog) · tooltip.
 * Left out: the Jira App's messages (tracker panel, tracker comment) except MSG64, which Ticket Detail shows too
 * (ticket-repository AC-013.18); the Retired codes (Context "Retired");
 * the Platform Console codes MSG125-MSG133 and MSG135-MSG140 (their own module) except MSG125, MSG126, MSG128-MSG132
 * MSG135 and MSG138-MSG140, which the Console and sign-up screens use (platform-console, KAN-555, KAN-536); MSG20 and MSG70 (decision D2: a Solution is
 * never empty); MSG58 and MSG79 (decision D3: the Hand Over popup with MSG_NEW_2 replaces them).
 * MSG_NEW_3 (import-ticket-list D14): MSG78, asked for by the CSV import, was given to another message in v3460.
 * Workspace v3460 (KAN-119 D2): MSG61 is active again; MSG153 and MSG156 are field messages.
 * Toast level: error when the action failed (MSG06, MSG33, MSG69), success otherwise.
 */
export const MESSAGES = {
  MSG01: { type: 'field', text: 'The {field_name} field is required.' },
  MSG02: { type: 'field', text: '{field_name} must not exceed {max_length} characters.' },
  MSG03: { type: 'field', text: 'Please enter a valid email address.' },
  MSG04: { type: 'inline', text: 'No results found.' },
  MSG05: { type: 'toast', level: 'success', text: 'Changes saved successfully.' },
  MSG06: { type: 'toast', level: 'error', text: 'Something went wrong. Please try again later.' },
  MSG07: { type: 'confirm', text: 'Your session has expired. Please log in again.' },
  MSG08: { type: 'inline', text: 'You do not have permission to access this page.' },
  MSG09: {
    type: 'inline',
    text: 'This account is not registered in T-Solve. Please contact your Admin.',
  },
  MSG10: {
    type: 'inline',
    text: 'Your T-Solve account has been deactivated. Please contact your Admin.',
  },
  MSG11: { type: 'field', text: 'This email is already used by another account.' },
  MSG12: { type: 'toast', level: 'success', text: 'User account created successfully.' },
  MSG13: { type: 'inline', text: 'No tickets are waiting for review.' },
  MSG14: { type: 'toast', level: 'success', text: '{count} ticket(s) approved and published.' },
  MSG15: {
    type: 'confirm',
    text: 'Reject {count} ticket(s)? Rejected tickets are final: they will not be published and will not return to the review queue. The author will receive the reason by email if their Account is Active.',
  },
  MSG16: { type: 'toast', level: 'success', text: '{count} ticket(s) rejected.' },
  MSG17: {
    type: 'toast',
    level: 'success',
    text: 'Changes requested. The author will see your comment in {tracker_name} and receive it by email if their Account is Active.',
  },
  MSG18: {
    type: 'tooltip',
    text: 'Request changes is only available for tickets submitted from the Solution Form in {tracker_name}.',
  },
  MSG19: { type: 'confirm', text: 'Approve and publish {count} ticket(s)?' },
  MSG21: {
    type: 'confirm',
    text: 'Unpublish this ticket? It will no longer appear in search or in {tracker_name}.',
  },
  MSG22: { type: 'toast', level: 'success', text: 'Ticket unpublished.' },
  MSG23: {
    type: 'confirm',
    text: 'Re-publish this ticket? It will appear in search and in {tracker_name} again.',
  },
  MSG24: { type: 'toast', level: 'success', text: 'Ticket re-published.' },
  MSG25: {
    type: 'toast',
    level: 'success',
    text: '{count} ticket(s) sent back to the review queue.',
  },
  MSG26: { type: 'toast', level: 'success', text: 'Thank you for your feedback.' },
  MSG27: { type: 'field', text: 'Only CSV files are supported.' },
  MSG28: { type: 'field', text: 'File size must not exceed 10 MB.' },
  MSG29: { type: 'inline', text: 'The file is missing required column(s): {column_names}.' },
  MSG30: {
    type: 'inline',
    text: '{count} row(s) have errors and will not be imported. See the details below.',
  },
  MSG31: { type: 'inline', text: 'Ticket ID {ticket_id} already exists. Use a new ID.' },
  MSG32: {
    type: 'toast',
    level: 'success',
    text: 'Import completed: {created} ticket(s) published, {skipped} skipped.',
  },
  MSG33: {
    type: 'toast',
    level: 'error',
    text: 'Import failed. No tickets were imported. Please try again.',
  },
  MSG34: {
    type: 'field',
    text: '{file_name} cannot be attached. Allowed types: PNG, JPG, PDF, DOCX, XLSX, TXT, LOG; maximum size: 10 MB.',
  },
  MSG35: {
    type: 'inline',
    text: 'Showing the first 100 issues. More issues match this date range; finish this import, then pull again.',
  },
  MSG36: {
    type: 'confirm',
    text: 'Replace the solution of {count} issue(s) that already have one?',
  },
  MSG37: {
    type: 'confirm',
    text: 'Leave this import? Nothing has been imported. Unsaved changes will be lost unless you save a draft.',
  },
  MSG38: {
    type: 'inline',
    text: '{count} issue(s) were skipped because they already have a ticket: {issue_keys}.',
  },
  MSG39: {
    type: 'field',
    text: 'Select a valid date range: the start date must not be after the end date, and neither date may be in the future.',
  },
  MSG40: { type: 'inline', text: 'This Project is no longer active. Nothing was imported.' },
  MSG41: { type: 'toast', level: 'success', text: 'Draft saved. Only you can see it.' },
  MSG42: { type: 'confirm', text: 'Delete this draft? This cannot be undone.' },
  MSG43: { type: 'field', text: 'A Department with this name already exists.' },
  MSG44: { type: 'field', text: 'Review range must be a whole number of days, 1 or more.' },
  MSG45: {
    type: 'confirm',
    text: 'Delete {department_name}? Its {count} Project(s) and their tickets will be hidden from everyone and will no longer be reviewed. Nothing is erased; you can restore the Department later. The AI answers will no longer use their Published Solutions.',
  },
  MSG46: { type: 'toast', level: 'success', text: 'Department deleted.' },
  MSG47: { type: 'toast', level: 'success', text: 'Connected to {tracker_name} successfully.' },
  MSG48: {
    type: 'inline',
    text: 'Could not connect to {tracker_name}. Check the project key and that the T-Solve Jira App can browse this project.',
  },
  MSG49: {
    type: 'field',
    text: 'This {tracker_name} project already belongs to {department_name}.',
  },
  MSG50: { type: 'inline', text: 'Import from {tracker_name} failed: {error_message}.' },
  MSG51: {
    type: 'confirm',
    text: 'Restore {department_name}? Its Projects, members, tickets and Space will be visible again. An Admin must activate each Project again on Jira Integration.',
  },
  MSG52: { type: 'toast', level: 'success', text: 'Department restored.' },
  MSG53: {
    type: 'confirm',
    text: 'Remove project {project_key}? The Solution Form and import from {tracker_name} will stop for this Project. Its tickets are kept.',
  },
  MSG54: {
    type: 'inline',
    text: 'No Project Manager. Tickets of this Project are not being reviewed.',
  },
  MSG55: {
    type: 'confirm',
    text: 'Remove {user_name} from project {project_key}? They will no longer be able to submit or resubmit solutions for this Project.',
  },
  MSG56: { type: 'inline', text: 'You cannot deactivate the last active Admin.' },
  MSG57: {
    type: 'confirm',
    text: 'Deactivate {user_name}? They will be signed out and can no longer use T-Solve on the web or from {tracker_name}. Their tickets and history are kept.',
  },
  MSG59: {
    type: 'inline',
    text: 'No other active Project Manager in {department_name}. Add a Project Manager for this Department first.',
  },
  MSG60: {
    type: 'inline',
    text: 'Welcome to T-Solve. Enter your company information to finish setting up the Workspace.',
  },
  MSG61: {
    type: 'field',
    text: 'Please enter a valid site address, e.g. https://company.atlassian.net.',
  },
  MSG62: { type: 'inline', text: 'Sign in to T-Solve to use the T-Solve panel.' },
  // Jira App banner reused on the web: Ticket Detail of a new version in Changes requested (ticket-repository AC-013.18).
  MSG64: {
    type: 'inline',
    text: 'Changes requested by {manager_name}: "{comment}". Update the solution and resubmit.',
  },
  MSG65: { type: 'inline', text: 'Solution submitted – awaiting review.' },
  MSG66: {
    type: 'toast',
    level: 'success',
    text: 'Solution submitted. It is now waiting for review.',
  },
  MSG67: {
    type: 'inline',
    text: 'AI draft is unavailable right now. Please write or edit the solution yourself.',
  },
  MSG68: {
    type: 'inline',
    text: 'AI rewrite is unavailable right now. Your solution has not been changed.',
  },
  MSG69: {
    type: 'toast',
    level: 'error',
    text: 'Could not reach T-Solve after several attempts. The issue stays resolved in {tracker_name}, but the solution was not submitted.',
  },
  MSG71: { type: 'inline', text: 'Existing evidence cannot be removed. You can add new files.' },
  MSG72: { type: 'field', text: 'A ticket can have at most 5 Evidence files.' },
  MSG75: {
    type: 'inline',
    text: 'Your {tracker_name} account is now linked to T-Solve. You can close this tab and return to {tracker_name}.',
  },
  MSG78: {
    type: 'confirm',
    text: 'Remove the Ticket Resolver role from {user_name}? They will be removed from {count} Project(s). Their tickets are kept.',
  },
  MSG117: { type: 'field', text: '{space_name} already has the maximum of 3 Knowledge Managers.' },
  MSG118: {
    type: 'inline',
    text: 'No other active Knowledge Manager is available. Add a Knowledge Manager first.',
  },
  MSG84: { type: 'field', text: 'A document with this title already exists in this folder.' },
  MSG85: { type: 'field', text: 'A folder with this name already exists here.' },
  MSG86: { type: 'inline', text: 'Folders can have at most three levels.' },
  MSG87: {
    type: 'inline',
    text: 'This folder contains {folder_count} folder(s) and {document_count} document(s). Move or delete them first.',
  },
  MSG88: { type: 'field', text: 'You can upload at most 10 files at a time.' },
  MSG89: {
    type: 'field',
    text: '{file_name} cannot be uploaded. Allowed types: PDF, DOCX; maximum size: 10 MB.',
  },
  MSG90: {
    type: 'inline',
    text: 'The text of {file_name} cannot be read. Remove it from the upload.',
  },
  MSG95: { type: 'toast', level: 'success', text: '{count} document(s) uploaded and published.' },
  MSG100: {
    type: 'confirm',
    text: 'Move {title} to the trash? It will no longer appear in the Wiki or be used by the Knowledge Chatbot.',
  },
  MSG101: { type: 'toast', level: 'success', text: 'Document moved to the trash.' },
  MSG102: { type: 'toast', level: 'success', text: 'Document restored.' },
  MSG103: { type: 'confirm', text: 'Delete {title} permanently? This cannot be undone.' },
  MSG106: {
    type: 'confirm',
    text: 'Remove the access of {grantee} to {space_name}? They will no longer see the Department documents of this Space.',
  },
  MSG107: {
    type: 'tooltip',
    text: 'This access belongs to the Department that owns this Space and cannot be removed.',
  },
  MSG109: {
    type: 'inline',
    text: 'I could not find an answer in the knowledge you can access. You can create an issue in {tracker_name} to ask for help.',
  },
  MSG110: { type: 'inline', text: 'This document is no longer available.' },
  MSG111: {
    type: 'field',
    text: 'This email belongs to a deactivated account. Reactivate it instead of adding a new one.',
  },
  MSG112: { type: 'tooltip', text: 'You cannot deactivate your own account.' },
  MSG113: { type: 'tooltip', text: 'You cannot remove your own Admin role.' },
  MSG119: { type: 'inline', text: 'This T-Solve site does not exist. Please check the address.' },
  MSG120: {
    type: 'inline',
    text: 'This Workspace has been suspended. T-Solve cannot be used on this site for now.',
  },
  MSG122: {
    type: 'inline',
    text: 'This Google account does not belong to your company ({google_domain}). Sign in with your company account.',
  },
  MSG123: { type: 'inline', text: 'Your session is not valid on this site. Please log in again.' },
  MSG125: { type: 'field', text: 'This site name is already used. Choose another one.' },
  MSG126: {
    type: 'field',
    text: 'Site name can only contain lowercase letters, digits and hyphens, must start and end with a letter or a digit, and must not exceed 63 characters.',
  },
  MSG128: {
    type: 'toast',
    level: 'success',
    text: 'Workspace created. Its site is https://{site_name}.tsolve.io.vn.',
  },
  MSG129: {
    type: 'confirm',
    text: 'Suspend {company_name}? Its users will no longer be able to use its site or the T-Solve app in their ticket tracker. Its data is kept.',
  },
  MSG130: { type: 'toast', level: 'success', text: 'Workspace suspended.' },
  MSG131: {
    type: 'confirm',
    text: 'Reactivate {company_name}? Its users will be able to use T-Solve again.',
  },
  MSG132: { type: 'toast', level: 'success', text: 'Workspace reactivated.' },
  MSG134: { type: 'field', text: 'The email must belong to {google_domain}.' },
  MSG135: { type: 'inline', text: 'You do not have permission to access the Platform Console.' },
  MSG138: { type: 'field', text: 'This Google domain is already used by another Workspace.' },
  MSG139: { type: 'field', text: 'This site name is reserved. Choose another one.' },
  MSG140: {
    type: 'inline',
    text: "An Admin of this Workspace has already signed in. New users are added by the Workspace's Admin.",
  },
  MSG141: {
    type: 'inline',
    text: 'This sign-in request is not valid or has expired. Please start the sign-in again.',
  },
  /** Provisional (KAN-237): System_Messages will number these two. */
  MSG142: { type: 'inline', text: 'No Spaces found' },
  MSG143: { type: 'inline', text: 'Not a member of any Project.' },
  MSG153: {
    type: 'field',
    text: 'This {tracker_name} site is already linked to another workspace.',
  },
  MSG156: {
    type: 'field',
    text: 'The T-Solve Jira App could not connect to {tracker_name} or lacks the required permissions.',
  },
  MSG_NEW_5: {
    type: 'inline',
    text: "Hi! Ask me about your team's Solutions or Wiki.",
  },
  MSG_NEW_6: {
    type: 'inline',
    text: "I can only answer questions about your team's knowledge.",
  },
  MSG_NEW_7: {
    type: 'inline',
    text: "I can't change how I work. Ask a question about your team's knowledge.",
  },
  /** Provisional keys (ticket-review STORY-015) until System_Messages numbers them: the spec's texts for AI check. */
  MSG_NEW_AI_REVIEW_1: { type: 'inline', text: 'AI check unavailable' },
  MSG_NEW_AI_REVIEW_2: { type: 'inline', text: 'No issues found' },
  /** Provisional keys (ticket-review STORY-018, P5) until System_Messages numbers them: Needs update actions. */
  MSG_NEW_REVIEW_3: { type: 'toast', level: 'success', text: 'Update assigned to {name}.' },
  MSG_NEW_REVIEW_4: {
    type: 'toast',
    level: 'success',
    text: '{count} Solution(s) confirmed still right and published again.',
  },
  // platform-console AC-004.6 (KAN-601): System_Messages text; not yet in report3-messages.json.
  MSG155: {
    type: 'field',
    text: 'This email cannot be added because it is already used in another T-Solve workspace.',
  },
  // KAN-121 K121-D41: the Messages-file text; not yet in report3-messages.json.
  MSG157: {
    type: 'field',
    text: '{project_name} cannot receive Chatbot issues: it has no issue type Task or requires other fields. Choose another Project.',
  },
  /** Provisional key (decision D3) until System_Messages numbers it: the intro of 1.3.3 Hand Over Responsibilities. */
  MSG_NEW_2: {
    type: 'inline',
    text: '{user_name} is responsible for the {responsibilities} below. Choose who takes over each one before {action}.',
  },
  /** Provisional keys (identity AC-013.16, AC-014.6, AC-006.6) until System_Messages numbers them: the spec texts. */
  MSG_NEW_IDENTITY_1: {
    type: 'inline',
    text: 'This user was removed from Jira. Add them back in Jira; T-Solve reactivates them at the next synchronisation.',
  },
  MSG_NEW_IDENTITY_2: {
    type: 'inline',
    text: 'This user is the only Project Manager of {project_names}. Change the Project Manager in Jira and run Sync now, then deactivate this user.',
  },
  MSG_NEW_IDENTITY_3: {
    type: 'confirm',
    text: 'Members added in T-Solve will be replaced by the members from Jira. Continue?',
  },
  /** Provisional key (import-ticket-list D14) until System_Messages numbers it: a Ticket ID twice in one CSV file. */
  MSG_NEW_3: {
    type: 'inline',
    text: 'Ticket ID {ticket_id} appears more than once in this file.',
  },
  /** Provisional key (import-ticket-list D20) until System_Messages numbers it: type 2 rows not ready to confirm. */
  MSG_NEW_4: {
    type: 'inline',
    text: '{count} row(s) still need a Solution or have errors. Write their Solutions or remove them before you confirm.',
  },
  /** Provisional key (fe-foundation AC-006.10) until System_Messages numbers it: leaving a form with unsaved text. */
  MSG_NEW_LEAVE_1: { type: 'confirm', text: 'Leave this page? Your unsaved changes will be lost.' },
  /** Provisional key (fe-foundation AC-006.11) until System_Messages numbers it. */
  MSG_NEW_LOAD_1: { type: 'inline', text: '{section_name} could not be loaded.' },
  /** Provisional key (import-ticket-list STORY-019) until System_Messages numbers it: AI drafts nobody opened. */
  MSG_NEW_IMPORT_1: {
    type: 'confirm',
    text: '{count} AI-drafted row(s) have not been opened. Publish them anyway?',
  },
  /** Provisional key (import-ticket-list STORY-018) until System_Messages numbers it: one AI fill per Workspace. */
  MSG_NEW_IMPORT_2: {
    type: 'toast',
    level: 'error',
    text: 'An AI fill is still running or stopping in this Workspace. Try again in a few minutes.',
  },
  /** Provisional key (import-ticket-list AC-009.9) until System_Messages numbers it: leaving a CSV preview. */
  MSG_NEW_IMPORT_3: {
    type: 'confirm',
    text: 'Leave this import? Nothing has been imported. To import this file later, upload it again.',
  },
  /** Provisional key (ticket-repository AC-002.11) until System_Messages numbers it: leaving a saved Jira Draft. */
  MSG_NEW_IMPORT_4: {
    type: 'confirm',
    text: 'Leave this import? Nothing has been imported. Your changes are already saved in the draft.',
  },
  /** Provisional (chatbot STORY-016, KAN-242) until System_Messages numbers or words them. */
  MSG144: {
    type: 'inline',
    text: 'Check the issue T-Solve prepared for you before creating it in Jira.',
  },
  MSG145: {
    type: 'inline',
    text: 'Create issue anyway',
  },
  MSG148: {
    type: 'inline',
    text: 'Jira refused to create the issue. Check your Jira account, then try again.',
  },
  MSG149: {
    type: 'inline',
    text: 'Jira cannot be reached right now. Try again later.',
  },
  MSG_NEW_CHATBOT_1: {
    type: 'inline',
    text: 'You cannot create a Jira issue here: your T-Solve account matches no Jira account. Ask your Admin to use the same email in Jira.',
  },
  /** Provisional keys (knowledge-gap STORY-004, 005, 010) until System_Messages numbers them. */
  MSG_NEW_KG_1: { type: 'field', text: 'The due date cannot be in the past.' },
  MSG_NEW_KG_2: { type: 'inline', text: 'This Knowledge gap is closed.' },
  MSG_NEW_KG_3: {
    type: 'inline',
    text: 'Choose a Published Solution or a Wiki page you can open.',
  },
  MSG_NEW_SEARCH_1: { type: 'inline', text: 'No Solution matches "{query}".' },
  MSG_NEW_KG_4: { type: 'inline', text: 'No Knowledge gaps here.' },
  /** Provisional keys (workspace STORY-016, STORY-017, KAN-507) until System_Messages numbers them. */
  MSG_NEW_WS_1: { type: 'field', text: 'Choose a time on the hour or the half hour.' },
  MSG_NEW_WS_2: {
    type: 'field',
    text: 'The end of the working hours must be later than the start.',
  },
  MSG_NEW_WS_3: { type: 'field', text: 'Choose at least one working day.' },
  MSG_NEW_WS_4: { type: 'field', text: 'Choose a time zone from the list.' },
  MSG_NEW_TRIAGE_1: {
    type: 'confirm',
    text: 'Confirm that {issue_key} is a duplicate of {candidate_key}?',
  },
  MSG_NEW_TRIAGE_2: {
    type: 'confirm',
    text: 'Dismiss the possible duplicate {candidate_key}?',
  },
  /** Provisional key (wiki STORY-009, AC-009.20) until System_Messages numbers it. */
  MSG_NEW_WIKI_1: {
    type: 'confirm',
    text: 'Unlink {space_name} from Confluence? Every page of this Space is removed from T-Solve.',
  },
  /** Provisional key (wiki STORY-009, AC-009.30) until System_Messages numbers it. */
  MSG_NEW_WIKI_2: {
    type: 'confirm',
    text: 'Save this selection? The pages you unticked are deleted from T-Solve. They stay in Confluence.',
  },
  /** Provisional keys (project-integration STORY-013..021, KAN-506) until System_Messages numbers them. */
  MSG_NEW_PI_1: {
    type: 'field',
    text: 'The confidence threshold must be from 0.50 to 0.95, in steps of 0.05.',
  },
  MSG_NEW_PI_2: {
    type: 'field',
    text: 'The reminder needs at least 2 working hours, the closing at least 1, and the two together at most 40.',
  },
  MSG_NEW_PI_3: { type: 'field', text: '{field_name} must be from {min} to {max}.' },
  MSG_NEW_PI_4: {
    type: 'field',
    text: 'This person is not a Resolver of this Project. Choose another one.',
  },
  MSG_NEW_PI_5: {
    type: 'inline',
    text: 'Automatic closing cannot be turned on: the Jira project {project_key} has no status in the Done category.',
  },
  MSG_NEW_PI_6: {
    type: 'confirm',
    text: 'Deactivate {project_key}? T-Solve stops answering its new Issues. Its Solutions, members and settings are kept.',
  },
  MSG_NEW_PI_7: { type: 'inline', text: 'This Jira project is already active in T-Solve.' },
  MSG_NEW_PI_8: {
    type: 'inline',
    text: 'No Project Manager. In Jira, add a person to the project’s role mapped to Project Manager.',
  },
  MSG_NEW_PI_9: {
    type: 'inline',
    text: 'The Department of this Project is not clear: {people}. In Jira, give the project a category mapped to a Department.',
  },
  MSG_NEW_PI_10: {
    type: 'inline',
    text: '{user_name} has no Department. In Jira, add {user_name} to a group mapped to a Department, or give the project a mapped category.',
  },
  MSG_NEW_PI_11: {
    type: 'inline',
    text: 'No Project Manager. Add one on the Members tab of this Project.',
  },
  MSG_NEW_PI_12: {
    type: 'inline',
    text: 'This is the only Project Manager of {project_key}. Add another one first.',
  },
  MSG_NEW_PI_13: {
    type: 'inline',
    text: 'Members now come from Jira. Change them in Jira.',
  },
  MSG_NEW_PI_14: {
    type: 'confirm',
    text: 'Remove {user_name} as Project Manager of {project_key}?',
  },
  MSG_NEW_PI_15: {
    type: 'inline',
    text: 'This issue type is no longer in Jira. Choose again.',
  },
  /** Provisional keys (tracker STORY-024) until System_Messages numbers them. */
  MSG_NEW_MT_1: {
    type: 'inline',
    text: 'Your account is not matched with a {tracker_name} account. Ask your Admin for help.',
  },
  MSG_NEW_MT_2: {
    type: 'inline',
    text: 'No status change is available for this issue.',
  },
  MSG_NEW_MT_3: {
    type: 'inline',
    text: 'This change needs more information. Open the issue in {tracker_name}.',
  },
  MSG_NEW_MT_4: {
    type: 'toast',
    level: 'error',
    text: '{issue_key} is no longer assigned to you. Its status was not changed.',
  },
  MSG_NEW_MT_5: {
    type: 'toast',
    level: 'error',
    text: '{tracker_name} did not change the status of {issue_key}. Try again or open the issue in {tracker_name}.',
  },
  MSG_NEW_MT_6: {
    type: 'inline',
    text: 'Showing your {count} most recently updated issues. Use the filters or open {tracker_name} to see the others.',
  },
} as const satisfies Record<string, MessageDefinition>;

export type MsgCode = keyof typeof MESSAGES;
