import { Button, Flex, Input, InputNumber, Spin, Steps, Typography } from 'antd';
import { useState } from 'react';
import {
  useListJiraProjects,
  type ApiError,
  type JiraProject,
  type JiraProjectLink,
  type ProjectConnectionTest,
} from '@/shared/api';
import { msg } from '@/shared/messages';
import { AppForm, DataTable, DetailModal, FormField, type DataTableColumn } from '@/shared/ui';
import {
  useProjectSettingsTest,
  useProjectsSaved,
  useSaveProject,
} from '../hooks/useProjectMutations';

/** The `INT` column's maximum (AC-009.11). */
const RANGE_MAX = 2_147_483_647;

/** AC-009.7, AC-009.9: the clearer name of `reviewRange` and what it means (GBR-10, KAN-496). */
const DEADLINE_LABEL = 'Review deadline (days)';
const DEADLINE_HELP =
  'Days the Project Manager has to review a Solution before the ticket expires.';

/** AC-009.2: what the "In T-Solve" column says for each link state. */
const LINK_LABELS: Record<JiraProjectLink, string> = {
  AVAILABLE: '—',
  REMOVED: 'Removed',
  THIS_DEPARTMENT: 'This Department',
  LINKED: 'Already linked',
};

const isSelectable = (project: JiraProject) =>
  project.link === 'AVAILABLE' || project.link === 'REMOVED';

type RowErrors = { reviewRange?: string };

/** One chosen project on the Settings step: its connection test, then its settings or message. */
type Row =
  | { phase: 'testing' }
  | { phase: 'failed'; message: string }
  | {
      phase: 'ready';
      test: ProjectConnectionTest;
      reviewRange: number | null;
      errors: RowErrors;
      saveMessage?: string;
    };

type ReadyRow = Extract<Row, { phase: 'ready' }>;

/** A Settings-step table row: the chosen project's key. */
type ChosenRow = { key: string };

/**
 * AC-009.12: T-Solve decides Done from Jira's Done status category, so the popup does not ask; it sends the test's
 * Done-category ids, or every status when the project has none in that category (KAN-496).
 */
function doneStatusIdsOf(test: ProjectConnectionTest): string[] {
  return test.doneStatusIds.length > 0 ? test.doneStatusIds : test.statuses.map((s) => s.id);
}

const messageOf = (error: ApiError) => msg(error.code, error.params);

/** AC-009.11: the checks of one row before any Save request. */
function checkRow(row: ReadyRow): RowErrors {
  const errors: RowErrors = {};
  if (row.reviewRange === null) errors.reviewRange = msg('MSG01', { field_name: DEADLINE_LABEL });
  else if (!Number.isInteger(row.reviewRange) || row.reviewRange < 1 || row.reviewRange > RANGE_MAX)
    errors.reviewRange = msg('MSG44');
  return errors;
}

const byKey = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);

type AddProjectModalProps = { isOpen: boolean; onClose: () => void };

/**
 * 3.1 Add projects (popup) — project-integration STORY-009 (KAN-495). Step 1 picks projects from the Jira site's list;
 * step 2 tests each one and takes its settings; Save adds them one by one. Every opening starts empty (AC-009.16).
 */
export function AddProjectModal({ isOpen, onClose }: AddProjectModalProps) {
  return isOpen ? <AddProjectsPopup onClose={onClose} /> : null;
}

function AddProjectsPopup({ onClose }: { onClose: () => void }) {
  const list = useListJiraProjects();
  const test = useProjectSettingsTest();
  const save = useSaveProject();
  const projectsSaved = useProjectsSaved();
  const [step, setStep] = useState<0 | 1>(0);
  const [search, setSearch] = useState('');
  const [selected, setSelected] = useState<string[]>([]);
  const [rows, setRows] = useState<Record<string, Row>>({});
  const [rangeForAll, setRangeForAll] = useState<number | null>(3);
  const [isSaving, setIsSaving] = useState(false);

  const projects = list.data?.projects ?? [];
  const names = new Map(projects.map((p) => [p.jiraProjectKey, p.name]));
  const chosen = [...selected].sort(byKey);
  const isTesting = chosen.some((key) => rows[key]?.phase === 'testing');
  // AC-009.15: nothing changes and nothing closes while a request runs.
  const isBusy = list.isFetching || isTesting || isSaving;
  const readyKeys = chosen.filter((key) => rows[key]?.phase === 'ready');

  function close() {
    if (!isBusy) onClose();
  }

  function setRow(key: string, update: (row: Row) => Row | undefined) {
    setRows((current) => {
      const row = current[key];
      if (row === undefined) return current; // removed meanwhile
      const next = update(row);
      return next === undefined ? current : { ...current, [key]: next };
    });
  }

  function runTest(key: string) {
    setRows((current) => ({ ...current, [key]: { phase: 'testing' } }));
    test
      .mutateAsync({ data: { jiraProjectKey: key } })
      .then((result) =>
        setRow(key, () => ({
          phase: 'ready',
          test: result,
          reviewRange: result.reviewRange,
          errors: {},
        })),
      )
      .catch((error: ApiError) =>
        setRow(key, () => ({ phase: 'failed', message: messageOf(error) })),
      );
  }

  function goToSettings() {
    if (isBusy || selected.length === 0) return;
    setStep(1);
    // AC-009.18: a project already tested in this opening is not tested again.
    for (const key of chosen) if (rows[key] === undefined) runTest(key);
  }

  function remove(key: string) {
    if (isBusy) return;
    const left = selected.filter((k) => k !== key);
    setSelected(left);
    setRows((current) => {
      const next = { ...current };
      delete next[key];
      return next;
    });
    if (left.length === 0) setStep(0);
  }

  function updateReady(key: string, change: Partial<ReadyRow>) {
    setRow(key, (row) => (row.phase === 'ready' ? { ...row, ...change } : undefined));
  }

  function applyToAll() {
    if (isBusy) return;
    for (const key of readyKeys) updateReady(key, { reviewRange: rangeForAll, errors: {} });
  }

  async function handleSave() {
    if (isBusy || readyKeys.length === 0) return;
    const checked: Record<string, ReadyRow> = {};
    let isValid = true;
    for (const key of readyKeys) {
      const row = rows[key] as ReadyRow;
      const errors = checkRow(row);
      if (errors.reviewRange) isValid = false;
      checked[key] = { ...row, errors, saveMessage: undefined };
    }
    setRows((current) => ({ ...current, ...checked }));
    if (!isValid) return;

    setIsSaving(true);
    const savedKeys: string[] = [];
    const failures: Record<string, string> = {};
    // AC-009.12: one request per row, one at a time in row order.
    for (const key of readyKeys) {
      const row = checked[key];
      if (row === undefined) continue;
      try {
        await save.mutateAsync({
          data: {
            jiraProjectKey: row.test.jiraProjectKey,
            doneStatusIds: doneStatusIdsOf(row.test),
            reviewRange: row.reviewRange ?? 0,
          },
        });
        savedKeys.push(key);
      } catch (error) {
        failures[key] = messageOf(error as ApiError);
      }
    }
    setIsSaving(false);
    if (savedKeys.length > 0) projectsSaved();
    if (Object.keys(failures).length === 0) {
      onClose(); // AC-009.13
      return;
    }
    // AC-009.14: saved rows leave; each failed row shows its message.
    setSelected((current) => current.filter((key) => !savedKeys.includes(key)));
    setRows((current) => {
      const next = { ...current };
      for (const key of savedKeys) delete next[key];
      for (const [key, message] of Object.entries(failures)) {
        const row = next[key];
        if (row?.phase === 'ready') next[key] = { ...row, saveMessage: message };
      }
      return next;
    });
  }

  const term = search.trim().toLowerCase();
  const shown = projects.filter(
    (p) => !term || `${p.jiraProjectKey} ${p.name}`.toLowerCase().includes(term),
  );

  const chooseColumns: DataTableColumn<JiraProject>[] = [
    { key: 'key', title: 'Key', render: (_, p) => p.jiraProjectKey, width: 140 },
    { key: 'name', title: 'Name', render: (_, p) => p.name },
    { key: 'link', title: 'In T-Solve', render: (_, p) => LINK_LABELS[p.link], width: 170 },
  ];

  const settingsColumns: DataTableColumn<ChosenRow>[] = [
    {
      key: 'project',
      title: 'Project',
      ellipsis: false,
      render: (_, { key }) => {
        const row = rows[key];
        return (
          <Flex vertical gap="small">
            <Flex vertical>
              <Typography.Text strong>{key}</Typography.Text>
              <Typography.Text type="secondary">{names.get(key)}</Typography.Text>
            </Flex>
            {(row === undefined || row.phase === 'testing') && (
              <Spin size="small" aria-label={`Testing ${key}`} />
            )}
            {row?.phase === 'failed' && (
              <Typography.Text type="danger">{row.message}</Typography.Text>
            )}
            {row?.phase === 'ready' && row.saveMessage && (
              <Typography.Text type="danger">{row.saveMessage}</Typography.Text>
            )}
          </Flex>
        );
      },
    },
    {
      key: 'reviewRange',
      title: (
        <Flex vertical>
          <span>{DEADLINE_LABEL}</span>
          <Typography.Text type="secondary">{DEADLINE_HELP}</Typography.Text>
        </Flex>
      ),
      width: 320,
      ellipsis: false,
      render: (_, { key }) => {
        const row = rows[key];
        if (row?.phase !== 'ready') return null;
        return (
          <FormField
            validateStatus={row.errors.reviewRange ? 'error' : undefined}
            help={row.errors.reviewRange}
          >
            <InputNumber
              aria-label={`Review deadline of ${key}`}
              value={row.reviewRange}
              disabled={isBusy}
              onChange={(value) => updateReady(key, { reviewRange: value, errors: {} })}
            />
          </FormField>
        );
      },
    },
    {
      key: 'remove',
      title: '',
      width: 100,
      render: (_, { key }) => (
        <Button
          type="text"
          aria-label={`Remove ${key}`}
          disabled={isBusy}
          onClick={() => remove(key)}
        >
          Remove
        </Button>
      ),
    },
  ];

  const footer =
    step === 0
      ? [
          <Typography.Text key="count" type="secondary">
            {selected.length} selected
          </Typography.Text>,
          <Button key="cancel" onClick={close}>
            Cancel
          </Button>,
          <Button
            key="next"
            type="primary"
            disabled={selected.length === 0 || isBusy}
            onClick={goToSettings}
          >
            {selected.length === 0 ? 'Next' : `Next (${selected.length})`}
          </Button>,
        ]
      : [
          <Button key="back" disabled={isBusy} onClick={() => setStep(0)}>
            Back
          </Button>,
          <Button
            key="save"
            type="primary"
            loading={isSaving}
            disabled={readyKeys.length === 0 || isBusy}
            onClick={() => void handleSave()}
          >
            {`Save ${readyKeys.length} projects`}
          </Button>,
        ];

  return (
    <DetailModal isOpen title="Add projects" width={960} onClose={close} footer={footer}>
      <Flex vertical gap="middle">
        <Steps
          size="small"
          current={step}
          items={[{ title: 'Choose projects' }, { title: 'Settings' }]}
        />
        {step === 0 ? (
          <>
            <Input.Search
              allowClear
              aria-label="Search"
              placeholder="Search by key or name"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
            />
            <DataTable<JiraProject>
              label="Jira projects"
              columns={chooseColumns}
              rows={list.isPending ? undefined : shown}
              rowKey={(p) => p.jiraProjectKey}
              loading={list.isPending}
              error={list.isError ? list.error : null}
              onRetry={() => void list.refetch()}
              rowSelection={{
                selectedRowKeys: selected,
                preserveSelectedRowKeys: true,
                onChange: (keys) => setSelected(keys.map(String)),
                getCheckboxProps: (p) => ({
                  disabled: !isSelectable(p) || isBusy,
                  'aria-label': `Select ${p.jiraProjectKey}`,
                }),
              }}
            />
          </>
        ) : (
          <AppForm component={false}>
            <Flex vertical gap="middle">
              <Flex gap="small" align="center">
                <Typography.Text>{DEADLINE_LABEL}</Typography.Text>
                <InputNumber
                  aria-label="Review deadline for all"
                  value={rangeForAll}
                  disabled={isBusy}
                  onChange={(value) => setRangeForAll(value)}
                />
                <Button disabled={isBusy || readyKeys.length === 0} onClick={applyToAll}>
                  Apply to all
                </Button>
              </Flex>
              <DataTable<ChosenRow>
                label="Project settings"
                columns={settingsColumns}
                rows={chosen.map((key) => ({ key }))}
                rowKey={(row) => row.key}
              />
            </Flex>
          </AppForm>
        )}
      </Flex>
    </DetailModal>
  );
}
