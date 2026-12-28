import { Button, DatePicker, Flex, Input, Select, Typography } from 'antd';
import dayjs from 'dayjs';
import { useSearchParams } from 'react-router';
import { msg } from '@/shared/messages';
import { ACTION_LABELS, auditRange, isKnownAction, vietnamToday } from '../hooks/audit-filters';
import styles from './OperatorAuditToolbar.module.css';

/**
 * Filters of the Operator Audit (AC-010.4), kept in the URL: action, Operator (exact actor), Workspace or Sign-up
 * (set when opened from a row) and a date range. Every change goes back to the first page.
 */
export function OperatorAuditToolbar() {
  const [params, setParams] = useSearchParams();
  const from = params.get('from');
  const to = params.get('to');
  const range = auditRange(from, to);
  const rawAction = params.get('action');
  const action = isKnownAction(rawAction) ? rawAction : undefined;
  const actor = params.get('actor') ?? '';
  const workspaceId = params.get('workspaceId');
  const signupId = params.get('signupId');

  function update(changes: Record<string, string | null>) {
    setParams((current) => {
      const next = new URLSearchParams(current);
      next.delete('page');
      for (const [name, value] of Object.entries(changes)) {
        if (value) next.set(name, value);
        else next.delete(name);
      }
      return next;
    });
  }

  return (
    <Flex align="start" gap="middle" wrap>
      <Flex vertical gap="small" className={styles.group}>
        <label htmlFor="operator-audit-action">Action</label>
        <Select
          id="operator-audit-action"
          virtual={false}
          className={styles.action}
          value={action ?? ''}
          onChange={(value) => update({ action: value })}
          options={[
            { value: '', label: 'All actions' },
            ...Object.entries(ACTION_LABELS).map(([value, label]) => ({ value, label })),
          ]}
        />
      </Flex>
      <Flex vertical gap="small" className={styles.actor}>
        <label htmlFor="operator-audit-actor">Operator</label>
        <Input.Search
          key={actor}
          id="operator-audit-actor"
          placeholder="Exact email or ops-script:user"
          defaultValue={actor}
          allowClear
          onSearch={(value) => update({ actor: value.trim() })}
        />
      </Flex>
      <Flex vertical gap="small" className={styles.dates}>
        <label htmlFor="operator-audit-from">Date range</label>
        <label htmlFor="operator-audit-to" className={styles.visuallyHidden}>
          To date
        </label>
        <DatePicker.RangePicker
          id={{ start: 'operator-audit-from', end: 'operator-audit-to' }}
          format="DD/MM/YYYY"
          placeholder={['From date', 'To date']}
          value={range.valid && from && to ? [dayjs(from), dayjs(to)] : null}
          status={range.valid ? undefined : 'error'}
          aria-describedby={range.valid ? undefined : 'operator-audit-date-error'}
          disabledDate={(date) => date.format('YYYY-MM-DD') > vietnamToday()}
          onChange={(dates) => {
            update({
              from: dates?.[0]?.format('YYYY-MM-DD') ?? null,
              to: dates?.[1]?.format('YYYY-MM-DD') ?? null,
            });
          }}
        />
        {!range.valid && (
          <>
            <Typography.Text id="operator-audit-date-error" type="danger" role="alert">
              {msg('MSG39')}
            </Typography.Text>
            <Button onClick={() => update({ from: null, to: null })}>Clear date range</Button>
          </>
        )}
      </Flex>
      {(workspaceId || signupId) && (
        <Flex vertical gap="small" className={styles.group}>
          <Typography.Text>{workspaceId ? 'One Workspace' : 'One Sign-up'}</Typography.Text>
          <Button onClick={() => update({ workspaceId: null, signupId: null })}>
            {workspaceId ? 'Show all Workspaces' : 'Show all Sign-ups'}
          </Button>
        </Flex>
      )}
    </Flex>
  );
}
