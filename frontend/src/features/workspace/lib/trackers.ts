import type { WorkspaceInfo } from '@/shared/api';
import { paths } from '@/shared/routing';

/** The `tracker` value of the Workspace's Jira Cloud site; the open Tracker Detail lives in the address (AC-015.5). */
export const JIRA_TRACKER = 'jira';
export const TRACKER_PARAM = 'tracker';

/** One connected ticket tracker as 2.2 shows it (workspace STORY-015). */
export type TrackerRow = {
  id: string;
  name: string;
  siteUrl: string;
  isConnected: boolean;
  /** When the tracker last reached T-Solve; null while not connected. */
  lastUpdate: string | null;
};

/** Today a Workspace has exactly one tracker, its Jira Cloud site (KAN-494). */
export function trackersOf(workspace: WorkspaceInfo): TrackerRow[] {
  return [
    {
      id: JIRA_TRACKER,
      name: 'Jira Cloud',
      siteUrl: workspace.jiraSiteUrl,
      isConnected: workspace.jiraAppConnected,
      lastUpdate: workspace.jiraAppTokenReceivedAt,
    },
  ];
}

export function trackerDetailPath(trackerId: string): string {
  return `${paths.workspaceSettings}?${TRACKER_PARAM}=${encodeURIComponent(trackerId)}`;
}

/** Only an https address becomes a link (the site rule stores https, AC-011.3; anything else stays text). */
export function isHttpsUrl(url: string): boolean {
  return url.startsWith('https://');
}
