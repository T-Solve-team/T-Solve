import { DownOutlined } from '@ant-design/icons';
import { useQueryClient } from '@tanstack/react-query';
import { Button, Dropdown, Flex, Typography, type MenuProps } from 'antd';
import { useRef, useState } from 'react';
import {
  getListMyTicketTransitionsQueryKey,
  useListMyTicketTransitions,
  type MyTicket,
} from '@/shared/api';
import { msg } from '@/shared/messages';
import { useMyTicketStatusChange } from '../hooks/useMyTicketStatusChange';

type MyTicketStatusCellProps = {
  issue: MyTicket;
};

export function MyTicketStatusCell({ issue }: MyTicketStatusCellProps) {
  const [open, setOpen] = useState(false);
  const submitting = useRef(false);
  const queryClient = useQueryClient();
  const transitions = useListMyTicketTransitions(issue.key, {
    query: { enabled: open, staleTime: 0, gcTime: 0 },
  });
  const changeStatus = useMyTicketStatusChange();

  function handleOpenChange(nextOpen: boolean) {
    if (submitting.current) return;
    if (nextOpen) {
      queryClient.removeQueries({
        queryKey: getListMyTicketTransitionsQueryKey(issue.key),
        exact: true,
      });
    }
    setOpen(nextOpen);
  }

  let items: MenuProps['items'];
  if (transitions.isPending || transitions.isFetching) {
    items = [{ key: 'loading', label: 'Loading ...', disabled: true }];
  } else if (transitions.isError) {
    items = [
      {
        key: 'error',
        label: msg(transitions.error.code, transitions.error.params),
        disabled: true,
      },
    ];
  } else if (!transitions.data?.length) {
    items = [{ key: 'empty', label: msg('MSG_NEW_MT_2'), disabled: true }];
  } else {
    items = transitions.data.map((transition) => ({
      key: transition.id,
      disabled: transition.blocked,
      label: transition.blocked ? (
        <Flex vertical>
          <span>{transition.status.name}</span>
          <Typography.Text type="secondary">{msg('MSG_NEW_MT_3')}</Typography.Text>
        </Flex>
      ) : (
        transition.status.name
      ),
    }));
    if (transitions.data.some((transition) => transition.blocked)) {
      items.push({
        key: 'jira',
        label: (
          <a href={issue.url} target="_blank" rel="noreferrer">
            Open in Jira
          </a>
        ),
      });
    }
  }

  const handleSelect: MenuProps['onClick'] = ({ key }) => {
    if (key === 'jira') {
      setOpen(false);
      return;
    }
    const transition = transitions.data?.find((item) => item.id === key);
    if (!transition || transition.blocked || transitions.isFetching || submitting.current) return;
    submitting.current = true;
    setOpen(false);
    changeStatus.mutate(
      { issueKey: issue.key, data: { transitionId: key } },
      {
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  };

  return (
    <Dropdown
      trigger={['click']}
      open={open}
      onOpenChange={handleOpenChange}
      menu={{ items, onClick: handleSelect }}
      autoFocus
      destroyOnHidden
    >
      <Button
        aria-label={`Change status of ${issue.key}: ${issue.status.name}`}
        disabled={changeStatus.isPending}
        loading={changeStatus.isPending}
      >
        {issue.status.name} <DownOutlined />
      </Button>
    </Dropdown>
  );
}
