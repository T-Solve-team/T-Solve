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
  /** The installed version of the Jira App; null when unknown. */
  version: string | null;
  isUpdateAvailable: boolean;
  /** Where an admin of the Jira site installs, updates or removes the app; null when there is no page to open. */
  action: { label: string; url: string } | null;
};

/** The app page of every Jira Cloud site (STORY-024). */
const APPS_PATH = '/plugins/servlet/upm';

/** AC-024.1 to AC-024.3. */
function jiraAppAction(workspace: WorkspaceInfo): TrackerRow['action'] {
  if (!isHttpsUrl(workspace.jiraSiteUrl)) return null;
  if (workspace.jiraAppConnected) {
    return {
      label: 'Manage in Jira',
      url: workspace.jiraSiteUrl.replace(/\/+$/, '') + APPS_PATH,
    };
  }
  return workspace.jiraAppInstallUrl
    ? { label: 'Install Jira App', url: workspace.jiraAppInstallUrl }
    : null;
}

/** Today a Workspace has exactly one tracker, its Jira Cloud site (KAN-494). */
export function trackersOf(workspace: WorkspaceInfo): TrackerRow[] {
  return [
    {
      id: JIRA_TRACKER,
      name: 'Jira Cloud',
      siteUrl: workspace.jiraSiteUrl,
      isConnected: workspace.jiraAppConnected,
      lastUpdate: workspace.jiraAppTokenReceivedAt,
      version: workspace.jiraAppVersion,
      isUpdateAvailable: workspace.jiraAppUpdateAvailable,
      action: jiraAppAction(workspace),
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
