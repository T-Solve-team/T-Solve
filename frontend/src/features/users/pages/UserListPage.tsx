/** 1.3.1 User List — SRS III.1.3.1, field table 98. */
import { Flex } from 'antd';
import { useGetUserDepartments, UserAccountStatus, type UserAccount } from '@/shared/api';
import { isRole, ROLE_LABELS } from '@/shared/auth';
import { paths, useListSearchParams } from '@/shared/routing';
import {
  cells,
  DataTable,
  ErrorState,
  LoadingState,
  StatusTag,
  type DataTableColumn,
} from '@/shared/ui';
import { UserListToolbar } from '../components/UserListToolbar';
import { UserMarks } from '../components/UserMarks';
import { UserListTabs } from '../components/UserListTabs';
import { useUsers } from '../hooks/useUsers';
import styles from '../components/UserScreens.module.css';

const COLUMNS: DataTableColumn<UserAccount>[] = [
  {
    key: 'fullName',
    title: 'Full name',
    width: 145,
    sortable: true,
    render: (_, user) =>
      user.fullName ? cells.link(paths.userDetail(user.id), user.fullName) : null,
  },
  {
    key: 'email',
    title: 'Email',
    width: 210,
    className: styles.wide,
    sortable: true,
    render: (_, user) => cells.link(paths.userDetail(user.id), user.email),
  },
  {
    key: 'department',
    title: 'Department',
    width: 105,
    className: styles.wide,
    ellipsis: false, // a tooltip cannot be opened on a phone: long names wrap (BUG-764)
    render: (_, user) => user.departments.map((department) => department.name).join(', '),
  },
  {
    key: 'roles',
    title: 'Roles',
    width: 250,
    className: styles.wide,
    ellipsis: false, // every Role is read in full: the list wraps (BUG-761)
    render: (_, user) => user.roles.map((role) => ROLE_LABELS[role]).join(', '),
  },
  {
    key: 'status',
    title: 'Status',
    width: 205,
    ellipsis: false,
    render: (_, user) => (
      <Flex gap="small" align="center" wrap>
        <StatusTag status={user.status} />
        <UserMarks user={user} />
      </Flex>
    ),
  },
  {
    key: 'lastSignInAt',
    title: 'Last sign-in',
    width: 145,
    sortable: true,
    render: (_, user) => cells.dateTime(user.lastSignInAt),
  },
];

export function UserListPage() {
  const list = useListSearchParams({ field: 'fullName', order: 'asc' });
  const q = list.getFilter('q') ?? '';
  const rawRole = list.getFilter('role');
  const role = rawRole && isRole(rawRole) ? rawRole : undefined;
  const rawStatus = list.getFilter('status');
  const status =
    rawStatus === UserAccountStatus.ACTIVE || rawStatus === UserAccountStatus.DEACTIVATED
      ? rawStatus
      : undefined;
  const departmentId = list.getFilter('departmentId') || undefined;
  const departments = useGetUserDepartments();
  const users = useUsers({
    q: q || undefined,
    role,
    status,
    departmentId,
    ...list.apiPaging,
  });

  return (
    <UserListTabs active={paths.userList}>
      <Flex vertical>
        <UserListToolbar
          key={q}
          list={list}
          q={q}
          role={role}
          status={status}
          departmentId={departmentId}
          departments={departments.data}
          departmentsPending={departments.isPending}
          departmentsError={departments.isError}
        />
        {/* One error box: when the list failed too, its Try again reloads both (BUG-803). */}
        {departments.isError && !users.isError && (
          <ErrorState
            sectionName="Department"
            error={departments.error}
            onRetry={() => void departments.refetch()}
          />
        )}
        {users.isPending ? (
          <LoadingState />
        ) : (
          <DataTable<UserAccount>
            label="Workspace users"
            columns={COLUMNS}
            rows={users.data?.content}
            loading={users.isFetching}
            rowKey={(user) => user.id}
            error={users.isError ? users.error : null}
            onRetry={() => {
              void users.refetch();
              if (departments.isError) void departments.refetch();
            }}
            pagination={{
              page: list.page,
              total: users.data?.page.totalElements ?? 0,
              onChange: list.setPage,
            }}
            sort={list.sort}
            onSortChange={list.setSort}
            scrollX={1060}
            stacked
          />
        )}
      </Flex>
    </UserListTabs>
  );
}

export default UserListPage;
