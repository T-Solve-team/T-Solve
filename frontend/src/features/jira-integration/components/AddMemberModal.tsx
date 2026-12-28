import { keepPreviousData } from '@tanstack/react-query';
import { Flex, Form, Input, Radio } from 'antd';
import { useEffect, useState } from 'react';
import { ProjectRole, useListMemberCandidates, type MemberCandidateResponse } from '@/shared/api';
import { DataTable, FormModal, type DataTableColumn } from '@/shared/ui';
import { useMemberChanges } from '../hooks/useMemberChanges';
import styles from './MembersTable.module.css';

const SEARCH_DELAY_MS = 300; // AC-023.16
const MAX_SELECTED = 50; // AC-023.5

const ROLE_OPTIONS = [
  { value: ProjectRole.MEMBER, label: 'Resolver' },
  { value: ProjectRole.PROJECT_MANAGER, label: 'Project Manager' },
];

const COLUMNS: DataTableColumn<MemberCandidateResponse>[] = [
  {
    key: 'fullName',
    title: 'Full name',
    width: 170,
    ellipsis: false,
    render: (_, row) => row.fullName,
  },
  { key: 'email', title: 'Email', width: 250, ellipsis: false, render: (_, row) => row.email },
];

type AddMemberModalProps = {
  projectId: string;
  /** Only an Admin adds a Project Manager (decision P17). */
  canAddManager: boolean;
  onClose: () => void;
};

/** 3.2 Project Detail — Add member popup (AC-023.16). Mounted only while open, so it always starts empty. */
export function AddMemberModal({ projectId, canAddManager, onClose }: AddMemberModalProps) {
  const [form] = Form.useForm();
  const [role, setRole] = useState<ProjectRole>(ProjectRole.MEMBER);
  const [search, setSearch] = useState('');
  const [q, setQ] = useState('');
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const candidates = useListMemberCandidates(
    projectId,
    { role, q },
    { query: { placeholderData: keepPreviousData } },
  );
  const { add } = useMemberChanges(projectId);

  useEffect(() => {
    const timer = setTimeout(() => setQ(search.trim()), SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [search]);

  return (
    <FormModal
      isOpen
      title="Add member"
      form={form}
      okText="Add"
      isOkDisabled={selectedIds.length === 0}
      isSubmitting={add.isPending}
      onSubmit={() =>
        add.mutate({ projectId, data: { role, userIds: selectedIds } }, { onSuccess: onClose })
      }
      onCancel={onClose}
    >
      <Flex vertical gap="middle">
        <Radio.Group
          aria-label="Role"
          options={canAddManager ? ROLE_OPTIONS : ROLE_OPTIONS.slice(0, 1)}
          value={role}
          onChange={(event) => {
            // The two roles have different candidates (AC-023.2).
            setRole(event.target.value as ProjectRole);
            setSelectedIds([]);
          }}
        />
        <Input
          aria-label="Search by name or email"
          placeholder="Search by name or email"
          allowClear
          maxLength={100}
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          onPressEnter={(event) => event.preventDefault()}
        />
        <div className={styles.candidates}>
          <DataTable
            label="Member candidates"
            scrollX={464}
            columns={COLUMNS}
            rows={candidates.data}
            rowKey={(row) => row.userId}
            loading={candidates.isPending}
            error={candidates.error}
            onRetry={() => void candidates.refetch()}
            rowSelection={{
              selectedRowKeys: selectedIds,
              preserveSelectedRowKeys: true, // the selection survives a new search
              hideSelectAll: true,
              onChange: (keys) => setSelectedIds(keys.map(String)),
              getCheckboxProps: (row) => ({
                'aria-label': `Select ${row.fullName ?? row.email}`,
                disabled: selectedIds.length >= MAX_SELECTED && !selectedIds.includes(row.userId),
              }),
            }}
          />
        </div>
      </Flex>
    </FormModal>
  );
}
