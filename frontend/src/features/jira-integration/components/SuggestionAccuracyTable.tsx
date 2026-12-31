import { Typography } from 'antd';
import { useGetSuggestionAccuracy, type SuggestionAccuracyPointsItem } from '@/shared/api';
import { DataTable, ErrorState, LoadingState, type DataTableColumn } from '@/shared/ui';
import styles from './ProjectSettingsTab.module.css';

const COLUMNS: DataTableColumn<SuggestionAccuracyPointsItem>[] = [
  {
    key: 'threshold',
    title: 'Threshold',
    ellipsis: false,
    render: (_, row) => row.threshold.toFixed(2),
  },
  { key: 'answered', title: 'Answered issues', ellipsis: false, render: (_, row) => row.answered },
  {
    key: 'solvedShare',
    title: 'Answered Solved',
    ellipsis: false,
    render: (_, row) =>
      typeof row.solvedShare === 'number' ? `${Math.round(row.solvedShare * 100)}%` : '—',
  },
];

/**
 * How often the Reporter answered Solved at each confidence threshold, beside the threshold it helps to choose
 * (AC-018.11). A failure shows MSG06 here only, and the rest of the tab stays usable (AC-018.12).
 */
export function SuggestionAccuracyTable({ projectId }: { projectId: string }) {
  const accuracy = useGetSuggestionAccuracy(projectId, { query: { retry: false } });

  return (
    <section aria-label="Accuracy by threshold" className={styles.accuracy}>
      <Typography.Paragraph type="secondary">Accuracy by threshold</Typography.Paragraph>
      {accuracy.isPending ? (
        <LoadingState />
      ) : accuracy.isError ? (
        // Always MSG06 (AC-018.12), also for the 403 of a Removed Project.
        <ErrorState sectionName="Accuracy by threshold" error={null} />
      ) : accuracy.data.enoughData ? (
        <DataTable
          label="Accuracy by threshold"
          columns={COLUMNS}
          rows={accuracy.data.points}
          rowKey={(row) => row.threshold.toFixed(2)}
        />
      ) : (
        <Typography.Paragraph>Not enough data</Typography.Paragraph>
      )}
    </section>
  );
}
