import { DownOutlined } from '@ant-design/icons';
import { useQueryClient } from '@tanstack/react-query';
import { Button, Dropdown, Flex, Typography, type MenuProps } from 'antd';
import { useEffect, useId, useRef, useState } from 'react';
import {
  getListMyTicketsQueryKey,
  getListMyTicketTransitionsQueryKey,
  useListMyTicketTransitions,
  type MyTicket,
} from '@/shared/api';
import { msg, showMessage } from '@/shared/messages';
import { useMyTicketStatusChange } from '../hooks/useMyTicketStatusChange';

type MyTicketStatusCellProps = {
  issue: MyTicket;
};

export function MyTicketStatusCell({ issue }: MyTicketStatusCellProps) {
  const [open, setOpen] = useState(false);
  const submitting = useRef(false);
  const returnFocusAfterSettle = useRef(false);
  const handledError = useRef<unknown>(null);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const menuId = useId();
  const queryClient = useQueryClient();
  const transitions = useListMyTicketTransitions(issue.key, {
    query: {
      enabled: open,
      staleTime: 0,
      gcTime: 0,
      refetchOnWindowFocus: false,
      refetchOnReconnect: false,
    },
  });
  const changeStatus = useMyTicketStatusChange();

  const isNotAssignedError =
    transitions.isError &&
    transitions.error.status === 409 &&
    transitions.error.code === 'MSG_NEW_MT_4';
  // Close for real, so that the next click opens the list again with a new read.
  if (open && isNotAssignedError) setOpen(false);
  const menuReady = open && !transitions.isPending && !transitions.isFetching;

  useEffect(() => {
    if (!transitions.isError || handledError.current === transitions.error) return;
    const { status, code, params } = transitions.error;
    if (status !== 409 || (code !== 'MSG_NEW_MT_4' && code !== 'MSG_NEW_MT_5')) return;
    handledError.current = transitions.error;
    if (code === 'MSG_NEW_MT_4') {
      showMessage(code, { issue_key: issue.key, ...params });
    }
    void queryClient.invalidateQueries({ queryKey: getListMyTicketsQueryKey() });
  }, [transitions.isError, transitions.error, issue.key, queryClient]);

  useEffect(() => {
    if (!menuReady) return;
    const menu = document.getElementById(menuId);
    if (!menu) return;
    const firstEnabled = menu.querySelector<HTMLElement>(
      '[role="menuitem"]:not([aria-disabled="true"])',
    );
    (firstEnabled ?? menu).focus();
  }, [menuReady, menuId]);

  useEffect(() => {
    if (!changeStatus.isPending && returnFocusAfterSettle.current) {
      returnFocusAfterSettle.current = false;
      const active = document.activeElement;
      const isFocusElsewhere =
        active && active !== document.body && !document.getElementById(menuId)?.contains(active);
      if (!isFocusElsewhere) buttonRef.current?.focus();
    }
  }, [changeStatus.isPending, menuId]);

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
        label: msg(transitions.error.code, { issue_key: issue.key, ...transitions.error.params }),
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
          <div>{transition.status.name}</div>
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
    returnFocusAfterSettle.current = true;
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

  const handleMenuKeyDown: MenuProps['onKeyDown'] = (event) => {
    if (event.key === 'Escape') {
      handleOpenChange(false);
      buttonRef.current?.focus();
    }
  };

  return (
    <Flex vertical align="start" gap="small">
      <Dropdown
        trigger={['click']}
        open={open}
        onOpenChange={handleOpenChange}
        menu={{ id: menuId, items, onClick: handleSelect, onKeyDown: handleMenuKeyDown }}
        destroyOnHidden
      >
        <Button
          ref={buttonRef}
          aria-label={`Change status of ${issue.key}: ${issue.status.name}`}
          disabled={changeStatus.isPending}
          loading={changeStatus.isPending}
        >
          {issue.status.name} <DownOutlined />
        </Button>
      </Dropdown>
      {issue.hasOpenDraft && (
        <Typography.Link
          href={issue.url}
          target="_blank"
          rel="noreferrer"
          aria-label={`Write the Solution for ${issue.key}`}
        >
          Write the Solution
        </Typography.Link>
      )}
    </Flex>
  );
}
