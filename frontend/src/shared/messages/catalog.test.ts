import { MESSAGES, type MsgCode } from './catalog';
import { msg } from './msg';
import report3Raw from './report3-messages.json?raw';

type Report3Message = { type: string; context: string; text: string };
const report3 = JSON.parse(report3Raw) as Record<string, Report3Message>;

/** Spec AC-006.2: Report3 message type → catalog type. */
const TYPE_OF: Record<string, string> = {
  'Red text below the field': 'field',
  'Red text below the upload area': 'field',
  Inline: 'inline',
  'Inline (row)': 'inline',
  'Inline (error row in the preview)': 'inline',
  'Inline (chat answer)': 'inline',
  Toast: 'toast',
  'Confirmation dialog': 'confirm',
  Tooltip: 'tooltip',
};
const JIRA_APP_ONLY = [
  'Inline (tracker panel)',
  'Toast (tracker panel)',
  'Banner (tracker panel)',
  'Tracker comment',
];
/** Jira App messages the web shows too: MSG64 on Ticket Detail of a new version (ticket-repository AC-013.18). */
const ON_WEB_TOO = ['MSG64'];
/** D2 (no empty Solution) and D3 (the Hand Over popup replaces the confirm dialogs). */
const LEFT_OUT = ['MSG20', 'MSG70', 'MSG58', 'MSG79'];
/** AC-006.3: codes the catalog holds that report3-messages.json does not; System_Messages will number them. */
const NOT_IN_REPORT3 = ['MSG142', 'MSG143'];

/** AC-006.1: a code whose Context starts "Retired" (edge case 20) is not in the catalog. */
const isRetired = ({ context }: Report3Message) => /^Retired\b/.test(context);
/** AC-006.1: the Platform Console codes MSG127, MSG133, MSG136 and MSG137 (their own module). */
const isPlatformConsole = (code: string) => {
  const n = Number(code.slice(3));
  return n === 127 || n === 133 || n === 136 || n === 137;
};

const webMessages = Object.entries(report3).filter(
  ([code, message]) =>
    !JIRA_APP_ONLY.includes(message.type) &&
    !LEFT_OUT.includes(code) &&
    !NOT_IN_REPORT3.includes(code) &&
    !isRetired(message) &&
    !isPlatformConsole(code),
);
const entry = (code: string) => (MESSAGES as Record<string, { type: string; text: string }>)[code];

describe('message catalog', () => {
  it.each([
    ['MSG61', 'Please enter a valid site address, e.g. https://company.atlassian.net.'],
    ['MSG153', 'This {tracker_name} site is already linked to another workspace.'],
    [
      'MSG156',
      'The T-Solve Jira App could not connect to {tracker_name} or lacks the required permissions.',
    ],
  ])('AC-007.4 holds %s as a field message with the exact Report3 text', (code, text) => {
    expect(entry(code)).toEqual({ type: 'field', text });
    expect(report3[code]?.text).toBe(text);
    expect(report3[code]?.type).toBe('Red text below the field');
    expect(report3[code]?.context).not.toMatch(/^Retired\b/);
  });
  it('says T-Solve Jira App, not service account, in MSG48 and MSG156 (BUG-678)', () => {
    expect(MESSAGES.MSG48.text).toBe(
      'Could not connect to {tracker_name}. Check the project key and that the T-Solve Jira App can browse this project.',
    );
    expect(MESSAGES.MSG156.text).toBe(
      'The T-Solve Jira App could not connect to {tracker_name} or lacks the required permissions.',
    );
    for (const { text } of Object.values(MESSAGES)) {
      expect(text).not.toMatch(/service account/i);
    }
  });

  it('AC-007.4 has the Report3 reference file with 143 messages including the workspace codes', () => {
    expect(Object.keys(report3)).toHaveLength(143);
  });

  it.each(webMessages.filter(([code]) => code !== 'MSG51' && code !== 'MSG117'))(
    'AC-006.1 holds %s with the exact Report3 text',
    (code, { text }) => {
      expect(entry(code)?.text).toBe(text);
    },
  );

  it('AC-006.1 MSG51 says an Admin must activate each Project again (BUG-730)', () => {
    expect(entry('MSG51')?.text).toBe(
      'Restore {department_name}? Its Projects, members, tickets and Space will be visible again. An Admin must activate each Project again on Jira Integration.',
    );
  });

  it('AC-006.1 holds MSG117 with the KAN-362 text instead of Report3', () => {
    expect(entry('MSG117')?.text).toBe(
      '{space_name} already has the maximum of 3 Knowledge Managers.',
    );
  });

  it('AC-006.1 leaves out the Jira App messages, the Retired codes, the Platform Console codes and the codes of D2 and D3', () => {
    const jiraApp = Object.entries(report3).filter(([, { type }]) => JIRA_APP_ONLY.includes(type));
    expect(jiraApp.map(([code]) => code)).toEqual([
      'MSG64',
      'MSG74',
      'MSG76',
      'MSG77',
      'MSG80',
      'MSG81',
      'MSG82',
      'MSG83',
      'MSG121',
      'MSG124',
    ]);
    const retired = Object.entries(report3).filter(([, message]) => isRetired(message));
    const platform = Object.keys(report3).filter(isPlatformConsole);
    for (const code of [
      ...jiraApp.map(([c]) => c).filter((c) => !ON_WEB_TOO.includes(c)),
      ...LEFT_OUT,
      ...retired.map(([c]) => c),
      ...platform,
    ])
      expect(MESSAGES).not.toHaveProperty(code);
  });

  it('AC-006.1 treats exactly 16 codes as Retired and 4 as Platform Console, and holds 109 web codes', () => {
    expect(Object.values(report3).filter(isRetired)).toHaveLength(16);
    expect(Object.keys(report3).filter(isPlatformConsole)).toHaveLength(4);
    expect(webMessages).toHaveLength(109);
  });

  it('AC-006.8 holds MSG119, MSG120, MSG122, MSG123 and MSG141 as inline and MSG134 as field with the Report3 text', () => {
    const expected = [
      ['MSG119', 'inline'],
      ['MSG120', 'inline'],
      ['MSG122', 'inline'],
      ['MSG123', 'inline'],
      ['MSG141', 'inline'],
      ['MSG134', 'field'],
    ] as const;
    for (const [code, type] of expected) {
      expect(entry(code)?.type, code).toBe(type);
      expect(entry(code)?.text, code).toBe(report3[code]?.text);
    }
  });

  it('AC-006.8 keeps the {google_domain} placeholder of MSG122 and MSG134 for the caller to fill', () => {
    expect(entry('MSG122')?.text).toContain('{google_domain}');
    expect(entry('MSG134')?.text).toContain('{google_domain}');
  });

  it('AC-013.18 holds the Jira App banner MSG64 as an inline message with the Report3 text', () => {
    expect(entry('MSG64')).toEqual({ type: 'inline', text: report3.MSG64?.text });
  });

  it('AC-006.1 holds no Retired code (MSG73, edge 20)', () => {
    expect(MESSAGES).not.toHaveProperty('MSG73');
  });

  it.each(webMessages)(
    'AC-006.2 gives %s the catalog type of its Report3 type',
    (code, { type }) => {
      expect(entry(code)?.type).toBe(TYPE_OF[type]);
    },
  );

  it('AC-006.2 gives a toast the error level when the action failed and the success level otherwise', () => {
    // design.md "Toast level": no Report3 toast is info today; a new info toast is added here.
    const levels = Object.entries(MESSAGES as Record<string, { type: string; level?: string }>)
      .filter(([, { type }]) => type === 'toast')
      .map(([code, { level }]) => [code, level]);
    expect(levels.filter(([, level]) => level === 'error').map(([code]) => code)).toEqual([
      'MSG06',
      'MSG33',
      'MSG69',
      'MSG_NEW_IMPORT_2',
      'MSG_NEW_MT_4',
      'MSG_NEW_MT_5',
    ]);
    expect(levels.filter(([, level]) => level !== 'error' && level !== 'success')).toEqual([]);
  });

  it('AC-006.3 holds MSG_NEW_2, the Hand Over popup intro, until System_Messages numbers it', () => {
    expect(MESSAGES.MSG_NEW_2).toEqual({
      type: 'inline',
      text: '{user_name} is responsible for the {responsibilities} below. Choose who takes over each one before {action}.',
    });
  });

  it('AC-014.6 / AC-013.16 holds MSG_NEW_IDENTITY_1 with the spec text as an inline message', () => {
    expect(entry('MSG_NEW_IDENTITY_1')).toEqual({
      type: 'inline',
      text: 'This user was removed from Jira. Add them back in Jira; T-Solve reactivates them at the next synchronisation.',
    });
  });

  it('AC-006.6 holds MSG_NEW_IDENTITY_2 with the spec text and its project_names placeholder', () => {
    expect(entry('MSG_NEW_IDENTITY_2')).toEqual({
      type: 'inline',
      text: 'This user is the only Project Manager of {project_names}. Change the Project Manager in Jira and run Sync now, then deactivate this user.',
    });
    expect(msg('MSG_NEW_IDENTITY_2', { project_names: 'IT Support, IT Network' })).toContain(
      'only Project Manager of IT Support, IT Network.',
    );
  });

  it('AC-006.9 holds MSG_NEW_3, a duplicate Ticket ID inside one CSV file, until System_Messages numbers it', () => {
    expect(MESSAGES.MSG_NEW_3).toEqual({
      type: 'inline',
      text: 'Ticket ID {ticket_id} appears more than once in this file.',
    });
  });

  it('AC-015.6 holds MSG_NEW_4 with the spec text as an inline message', () => {
    expect(entry('MSG_NEW_4')).toEqual({
      type: 'inline',
      text: '{count} row(s) still need a Solution or have errors. Write their Solutions or remove them before you confirm.',
    });
  });

  it('AC-019.7 holds MSG_NEW_IMPORT_1 with the spec text as a confirm message', () => {
    expect(entry('MSG_NEW_IMPORT_1')).toEqual({
      type: 'confirm',
      text: '{count} AI-drafted row(s) have not been opened. Publish them anyway?',
    });
  });

  it('AC-018.17 holds MSG_NEW_IMPORT_2 with the spec text as an error toast', () => {
    expect(entry('MSG_NEW_IMPORT_2')).toEqual({
      type: 'toast',
      level: 'error',
      text: 'An AI fill is still running or stopping in this Workspace. Try again in a few minutes.',
    });
  });

  it('AC-015.5 AC-015.6 holds the AI check messages MSG_NEW_AI_REVIEW_1 and _2 until System_Messages numbers them', () => {
    expect(entry('MSG_NEW_AI_REVIEW_1')).toEqual({ type: 'inline', text: 'AI check unavailable' });
    expect(entry('MSG_NEW_AI_REVIEW_2')).toEqual({ type: 'inline', text: 'No issues found' });
  });

  it('AC-018.9 holds the Needs update success toasts MSG_NEW_REVIEW_3 and _4 until System_Messages numbers them', () => {
    expect(entry('MSG_NEW_REVIEW_3')).toEqual({
      type: 'toast',
      level: 'success',
      text: 'Update assigned to {name}.',
    });
    expect(entry('MSG_NEW_REVIEW_4')).toEqual({
      type: 'toast',
      level: 'success',
      text: '{count} Solution(s) confirmed still right and published again.',
    });
  });

  it('AC-006.3 holds MSG142 and MSG143, the empty-state messages of the identity profile, as inline', () => {
    expect(entry('MSG142')).toEqual({ type: 'inline', text: 'No Spaces found' });
    expect(entry('MSG143')).toEqual({ type: 'inline', text: 'Not a member of any Project.' });
  });

  it('AC-004.6 holds MSG155 as a field message with the System_Messages text', () => {
    expect(entry('MSG155')).toEqual({
      type: 'field',
      text: 'This email cannot be added because it is already used in another T-Solve workspace.',
    });
  });

  it('AC-013.10 holds MSG157 as a field message with the Messages-file text (K121-D41)', () => {
    expect(entry('MSG157')).toEqual({
      type: 'field',
      text: '{project_name} cannot receive Chatbot issues: it has no issue type Task or requires other fields. Choose another Project.',
    });
    expect(msg('MSG157', { project_name: 'SUP' })).toBe(
      'SUP cannot receive Chatbot issues: it has no issue type Task or requires other fields. Choose another Project.',
    );
  });

  it('AC-016.2 AC-016.3 AC-016.5 AC-016.9 holds the provisional chatbot Jira issue messages as inline (KAN-242)', () => {
    expect(entry('MSG144')).toEqual({
      type: 'inline',
      text: 'Check the issue T-Solve prepared for you before creating it in Jira.',
    });
    expect(entry('MSG145')).toEqual({ type: 'inline', text: 'Create issue anyway' });
    expect(entry('MSG148')).toEqual({
      type: 'inline',
      text: 'Jira refused to create the issue. Check your Jira account, then try again.',
    });
    expect(entry('MSG149')).toEqual({
      type: 'inline',
      text: 'Jira cannot be reached right now. Try again later.',
    });
    expect(entry('MSG_NEW_CHATBOT_1')).toEqual({
      type: 'inline',
      text: 'You cannot create a Jira issue here: your T-Solve account matches no Jira account. Ask your Admin to use the same email in Jira.',
    });
  });

  it('AC-010.7 AC-010.8 holds the provisional knowledge-gap messages MSG_NEW_KG_1 to MSG_NEW_KG_4', () => {
    expect(entry('MSG_NEW_KG_1')).toEqual({
      type: 'field',
      text: 'The due date cannot be in the past.',
    });
    expect(entry('MSG_NEW_KG_2')).toEqual({
      type: 'inline',
      text: 'This Knowledge gap is closed.',
    });
    expect(entry('MSG_NEW_KG_3')).toEqual({
      type: 'inline',
      text: 'Choose a Published Solution or a Wiki page you can open.',
    });
    expect(entry('MSG_NEW_KG_4')).toEqual({ type: 'inline', text: 'No Knowledge gaps here.' });
  });

  it('AC-015.6 AC-016.3 holds the provisional project-integration messages MSG_NEW_PI_1 to MSG_NEW_PI_10', () => {
    expect(entry('MSG_NEW_PI_1')).toEqual({
      type: 'field',
      text: 'The confidence threshold must be from 0.50 to 0.95, in steps of 0.05.',
    });
    expect(entry('MSG_NEW_PI_2')).toEqual({
      type: 'field',
      text: 'The reminder needs at least 2 working hours, the closing at least 1, and the two together at most 40.',
    });
    expect(entry('MSG_NEW_PI_3')).toEqual({
      type: 'field',
      text: '{field_name} must be from {min} to {max}.',
    });
    expect(entry('MSG_NEW_PI_4')).toEqual({
      type: 'field',
      text: 'This person is not a Resolver of this Project. Choose another one.',
    });
    expect(entry('MSG_NEW_PI_5')).toEqual({
      type: 'inline',
      text: 'Automatic closing cannot be turned on: the Jira project {project_key} has no status in the Done category.',
    });
    expect(entry('MSG_NEW_PI_6')).toEqual({
      type: 'confirm',
      text: 'Deactivate {project_key}? T-Solve stops answering its new Issues. Its Solutions, members and settings are kept.',
    });
    expect(entry('MSG_NEW_PI_7')).toEqual({
      type: 'inline',
      text: 'This Jira project is already active in T-Solve.',
    });
    expect(entry('MSG_NEW_PI_8')).toEqual({
      type: 'inline',
      text: 'No Project Manager. In Jira, add a person to the project’s role mapped to Project Manager.',
    });
    expect(entry('MSG_NEW_PI_9')).toEqual({
      type: 'inline',
      text: 'The Department of this Project is not clear: {people}. In Jira, give the project a category mapped to a Department.',
    });
    expect(entry('MSG_NEW_PI_10')).toEqual({
      type: 'inline',
      text: '{user_name} has no Department. In Jira, add {user_name} to a group mapped to a Department, or give the project a mapped category.',
    });
  });

  it('AC-015.6 AC-023.8 AC-023.11 AC-023.17 AC-012.12 holds the messages of members chosen in T-Solve (KAN-675)', () => {
    expect(entry('MSG_NEW_PI_11')).toEqual({
      type: 'inline',
      text: 'No Project Manager. Add one on the Members tab of this Project.',
    });
    expect(entry('MSG_NEW_PI_12')).toEqual({
      type: 'inline',
      text: 'This is the only Project Manager of {project_key}. Add another one first.',
    });
    expect(entry('MSG_NEW_PI_13')).toEqual({
      type: 'inline',
      text: 'Members now come from Jira. Change them in Jira.',
    });
    expect(entry('MSG_NEW_PI_14')).toEqual({
      type: 'confirm',
      text: 'Remove {user_name} as Project Manager of {project_key}?',
    });
    expect(entry('MSG_NEW_PI_15')).toEqual({
      type: 'inline',
      text: 'This issue type is no longer in Jira. Choose again.',
    });
    expect(entry('MSG_NEW_IDENTITY_3')).toEqual({
      type: 'confirm',
      text: 'Members added in T-Solve will be replaced by the members from Jira. Continue?',
    });
  });

  it('AC-009.20 holds MSG_NEW_WIKI_1, the Confluence Unlink confirmation', () => {
    expect(entry('MSG_NEW_WIKI_1')).toEqual({
      type: 'confirm',
      text: 'Unlink {space_name} from Confluence? Every page of this Space is removed from T-Solve.',
    });
  });

  it('AC-009.30 holds MSG_NEW_WIKI_2, the confirmation before unticked pages are deleted', () => {
    expect(entry('MSG_NEW_WIKI_2')).toEqual({
      type: 'confirm',
      text: 'Save this selection? The pages you unticked are deleted from T-Solve. They stay in Confluence.',
    });
  });

  it('AC-024.3 AC-024.8 AC-024.9 AC-024.13 AC-024.23 holds the six provisional My Tickets messages with exact Report3 text', () => {
    expect(MESSAGES.MSG_NEW_MT_1).toEqual({
      type: 'inline',
      text: 'Your account is not matched with a {tracker_name} account. Ask your Admin for help.',
    });
    expect(MESSAGES.MSG_NEW_MT_2).toEqual({
      type: 'inline',
      text: 'No status change is available for this issue.',
    });
    expect(MESSAGES.MSG_NEW_MT_3).toEqual({
      type: 'inline',
      text: 'This change needs more information. Open the issue in {tracker_name}.',
    });
    expect(MESSAGES.MSG_NEW_MT_4).toEqual({
      type: 'toast',
      level: 'error',
      text: '{issue_key} is no longer assigned to you. Its status was not changed.',
    });
    expect(MESSAGES.MSG_NEW_MT_5).toEqual({
      type: 'toast',
      level: 'error',
      text: '{tracker_name} did not change the status of {issue_key}. Try again or open the issue in {tracker_name}.',
    });
    expect(MESSAGES.MSG_NEW_MT_6).toEqual({
      type: 'inline',
      text: 'Showing your {count} most recently updated issues. Use the filters or open {tracker_name} to see the others.',
    });
    expect(msg('MSG_NEW_MT_6', { count: 500 })).toBe(
      'Showing your 500 most recently updated issues. Use the filters or open Jira to see the others.',
    );
  });

  it('AC-006.11 names the section that failed to load inline (BUG-823)', () => {
    expect(entry('MSG_NEW_LOAD_1')).toEqual({
      type: 'inline',
      text: '{section_name} could not be loaded.',
    });
    expect(msg('MSG_NEW_LOAD_1', { section_name: 'Departments' })).toBe(
      'Departments could not be loaded.',
    );
  });

  it('AC-006.7 holds only the Report3 web codes and approved provisional codes (BUG-823)', () => {
    const expected: string[] = [
      ...webMessages.map(([code]) => code),
      ...ON_WEB_TOO,
      'MSG_NEW_2',
      'MSG_NEW_3',
      'MSG_NEW_4',
      'MSG_NEW_5',
      'MSG_NEW_6',
      'MSG_NEW_7',
      // import-ticket-list STORY-019: before Confirm or Finish with AI drafts not opened.
      'MSG_NEW_IMPORT_1',
      // fe-foundation AC-006.10: leaving a form with unsaved text.
      'MSG_NEW_LEAVE_1',
      'MSG_NEW_LOAD_1',
      // import-ticket-list STORY-018: another AI fill runs in the Workspace.
      'MSG_NEW_IMPORT_2',
      // Leaving a CSV preview (import-ticket-list AC-009.9) or saved Draft (ticket-repository AC-002.11).
      'MSG_NEW_IMPORT_3',
      'MSG_NEW_IMPORT_4',
      'MSG_NEW_IDENTITY_1',
      'MSG_NEW_IDENTITY_2',
      'MSG_NEW_IDENTITY_3',
      // ticket-review STORY-015: AI check.
      'MSG_NEW_AI_REVIEW_1',
      'MSG_NEW_AI_REVIEW_2',
      // ticket-review STORY-018: Needs update actions.
      'MSG_NEW_REVIEW_3',
      'MSG_NEW_REVIEW_4',
      ...NOT_IN_REPORT3,
      // K121-D41: numbered in the Messages file, not yet in report3-messages.json.
      'MSG157',
      // platform-console AC-004.6 (KAN-601): System_Messages, not yet in report3-messages.json.
      'MSG155',
      // chatbot STORY-016 (KAN-242): provisional until System_Messages numbers or words them.
      'MSG144',
      'MSG145',
      'MSG148',
      'MSG149',
      'MSG_NEW_CHATBOT_1',
      // knowledge-gap STORY-004, STORY-005, STORY-010: provisional until System_Messages numbers them.
      'MSG_NEW_KG_1',
      'MSG_NEW_KG_2',
      'MSG_NEW_KG_3',
      'MSG_NEW_KG_4',
      'MSG_NEW_SEARCH_1',
      'MSG_NEW_TRIAGE_1',
      'MSG_NEW_TRIAGE_2',
      // workspace STORY-016, STORY-017 (KAN-507): Working hours, provisional until System_Messages numbers them.
      'MSG_NEW_WS_1',
      'MSG_NEW_WS_2',
      'MSG_NEW_WS_3',
      'MSG_NEW_WS_4',
      // project-integration STORY-013..021 (KAN-506): provisional until System_Messages numbers them.
      'MSG_NEW_PI_1',
      'MSG_NEW_PI_2',
      'MSG_NEW_PI_3',
      'MSG_NEW_PI_4',
      'MSG_NEW_PI_5',
      'MSG_NEW_PI_6',
      'MSG_NEW_PI_7',
      'MSG_NEW_PI_8',
      'MSG_NEW_PI_9',
      'MSG_NEW_PI_10',
      'MSG_NEW_PI_11',
      'MSG_NEW_PI_12',
      'MSG_NEW_PI_13',
      'MSG_NEW_PI_14',
      // project-integration STORY-024 (KAN-730): an issue type Jira no longer has.
      'MSG_NEW_PI_15',
      // wiki STORY-009 (KAN-509): the Unlink confirmation, provisional until System_Messages numbers it.
      'MSG_NEW_WIKI_1',
      'MSG_NEW_WIKI_2',
      'MSG_NEW_MT_1',
      'MSG_NEW_MT_2',
      'MSG_NEW_MT_3',
      'MSG_NEW_MT_4',
      'MSG_NEW_MT_5',
      'MSG_NEW_MT_6',
    ];
    expect(Object.keys(MESSAGES).sort()).toEqual(expected.sort());
    expectTypeOf<'MSG20'>().not.toMatchTypeOf<MsgCode>();
  });
});
