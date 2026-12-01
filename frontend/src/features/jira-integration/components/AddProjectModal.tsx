import { Button, Flex, Input, InputNumber, Select, Spin, Steps, Typography } from 'antd';
import { useState } from 'react';
import {
  useListJiraProjects,
  type ApiError,
  type JiraProject,
  type JiraProjectLink,
  type ProjectConnectionTest,
  type TrackerStatus,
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

/** AC-009.2: what the "In T-Solve" column says for each link state. */
const LINK_LABELS: Record<JiraProjectLink, string> = {
  AVAILABLE: '—',
  REMOVED: 'Removed',
  THIS_DEPARTMENT: 'This Department',
  LINKED: 'Already linked',
};

const isSelectable = (project: JiraProject) =>
  project.link === 'AVAILABLE' || project.link === 'REMOVED';

type RowErrors = { doneStatusIds?: string; reviewRange?: string };

/** One chosen project on the Settings step: its connection test, then its settings or message. */
type Row =
  | { phase: 'testing' }
  | { phase: 'failed'; message: string }
  | {
      phase: 'ready';
      test: ProjectConnectionTest;
      doneStatusIds: string[];
      reviewRange: number | null;
      errors: RowErrors;
      saveMessage?: string;
    };

type ReadyRow = Extract<Row, { phase: 'ready' }>;

/** A Settings-step table row: the chosen project's key. */
type ChosenRow = { key: string };

/** Value = status id, label = name; statuses that share a name show `name (id)` (AC-009.7). */
function statusOptions(statuses: TrackerStatus[]) {
  return statuses.map((s) => ({
    value: s.id,
    label: statuses.filter((o) => o.name === s.name).length > 1 ? `${s.name} (${s.id})` : s.name,
  }));
}

const messageOf = (error: ApiError) => msg(error.code, error.params);

/** AC-009.11: the checks of one row before any Save request. */
function checkRow(row: ReadyRow): RowErrors {
  const errors: RowErrors = {};
  if (row.doneStatusIds.length === 0)
    errors.doneStatusIds = msg('MSG01', { field_name: 'Done statuses' });
  if (row.reviewRange === null) errors.reviewRange = msg('MSG01', { field_name: 'Review range' });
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
          doneStatusIds: result.doneStatusIds,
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
      if (errors.doneStatusIds || errors.reviewRange) isValid = false;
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
            doneStatusIds: row.doneStatusIds,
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
      width: 220,
      render: (_, { key }) => (
        <Flex vertical>
          <Typography.Text strong>{key}</Typography.Text>
          <Typography.Text type="secondary">{names.get(key)}</Typography.Text>
        </Flex>
      ),
    },
    {
      key: 'doneStatusIds',
      title: 'Done statuses',
      ellipsis: false,
      render: (_, { key }) => {
        const row = rows[key];
        if (row === undefined || row.phase === 'testing')
          return <Spin size="small" aria-label={`Testing ${key}`} />;
        if (row.phase === 'failed')
          return <Typography.Text type="danger">{row.message}</Typography.Text>;
        return (
          <Flex vertical gap="small">
            <FormField
              validateStatus={row.errors.doneStatusIds ? 'error' : undefined}
              help={row.errors.doneStatusIds}
            >
              <Select
                mode="multiple"
                virtual={false}
                aria-label={`Done statuses of ${key}`}
                value={row.doneStatusIds}
                options={statusOptions(row.test.statuses)}
                disabled={isBusy}
                onChange={(ids: string[]) =>
                  updateReady(key, {
                    doneStatusIds: ids,
                    errors: { ...row.errors, doneStatusIds: undefined },
                  })
                }
              />
            </FormField>
            {row.saveMessage && <Typography.Text type="danger">{row.saveMessage}</Typography.Text>}
          </Flex>
        );
      },
    },
    {
      key: 'reviewRange',
      title: 'Review range',
      width: 170,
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
              aria-label={`Review range of ${key}`}
              value={row.reviewRange}
              disabled={isBusy}
              onChange={(value) =>
                updateReady(key, {
                  reviewRange: value,
                  errors: { ...row.errors, reviewRange: undefined },
                })
              }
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
                <Typography.Text>Review range</Typography.Text>
                <InputNumber
                  aria-label="Review range for all"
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
