export const dashboardFormulas = {
  solvedAutomatically: {
    label: 'Solved automatically',
    text: 'Issues solved by the Reporter\'s "Solved" and not reopened ÷ Issues with an Automatic comment',
  },
  closedNoResponse: {
    label: 'Closed for no response',
    text: 'Issues Closed for no response ÷ Issues with an Automatic comment',
  },
  handedToPerson: {
    label: 'Handed to a person',
    text: 'Issues handed to a person or reopened ÷ Issues with an Automatic comment',
  },
  waiting: {
    label: 'Waiting',
    text: 'Issues still waiting for the Reporter ÷ Issues with an Automatic comment',
  },
  accuracy: {
    label: 'Suggestion accuracy',
    text: 'Answered "Solved" and not reopened ÷ answered "Solved" or "I need a person"',
  },
  coverage: {
    label: 'Coverage',
    text: 'New Issues that were Simple ÷ new Issues with Issue Assist on',
  },
  resolverUse: {
    label: 'Resolver use of suggestions',
    text: 'Issues handed to a person that the Resolver solved with the suggested Solution ÷ Issues handed to a person with a suggested Solution, resolved in the period',
  },
  mttr: {
    label: 'MTTR',
    text: 'Mean of (resolved − created) in Working hours, Issues resolved in the period, Closed for no response left out',
  },
  baselineMttr: {
    label: 'Baseline MTTR',
    text: 'The same over the 3 months before Issue Assist was first turned on, same Project (at least 10 Issues)',
  },
  mttrReduction: {
    label: 'MTTR reduction',
    text: '(baseline MTTR − MTTR) ÷ baseline MTTR',
  },
  hoursSaved: {
    label: 'Waiting time avoided',
    text: 'Issues solved automatically × baseline MTTR, per Project: the Working hours these Issues would have stayed open, not hours of work',
  },
  deflection: {
    label: 'Chatbot deflection',
    text: 'Conversations with an answer rated Helpful and no Issue from the asker within 3 days ÷ conversations with a question',
  },
} as const;

export type DashboardFormula = keyof typeof dashboardFormulas;
export type DashboardProjectScope = 'Department' | 'Departments' | 'Workspace';

export const dashboardMessages = {
  MSG_NEW_DASHBOARD_1:
    'Not enough data: fewer than 10 resolved Issues in the 3 months before Issue Assist was turned on.',
  MSG_NEW_DASHBOARD_2: (asOf: string) => `Figures from Jira and the Chatbot as of ${asOf}.`,
  MSG_NEW_DASHBOARD_3: (asOf: string) =>
    `The last update of these figures failed; the figures shown are from ${asOf}.`,
  MSG_NEW_DASHBOARD_4: 'These figures are computed every night and are not available yet.',
  countedThrough: (day: string) => `Counted through ${day} · the last 3 days are not counted yet.`,
  wholeCompany: 'Whole company',
  projectScope: (scope: DashboardProjectScope) =>
    scope === 'Departments'
      ? 'Figures count all Departments available to you.'
      : `Figures count the whole ${scope}.`,
} as const;
