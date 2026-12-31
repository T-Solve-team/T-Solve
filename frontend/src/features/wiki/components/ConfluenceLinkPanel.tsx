/** 11.5 Confluence link of a Space — wiki STORY-009 (AC-009.13, AC-009.20, AC-009.22, AC-009.30). */
import { Alert, Button, Descriptions, Flex, Form, Input, Typography } from 'antd';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  getGetWikiSpaceSettingsQueryKey,
  getListWikiDocumentsQueryKey,
  getListWikiFoldersQueryKey,
  getListWikiTrashQueryKey,
  isUnauthorizedError,
  useLinkWikiSpaceToConfluence,
  useListWikiDocuments,
  useListWikiFolders,
  useListWikiTrash,
  useReplaceWikiConfluenceCredential,
  useSyncWikiSpaceFromConfluence,
  useUnlinkWikiSpaceFromConfluence,
  type ApiError,
  type LinkWikiConfluenceRequest,
  type WikiConfluenceLink,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { formatDateTime } from '@/shared/lib';
import { showMessage } from '@/shared/messages';
import { AppForm, ConfirmDialog, FormField, FormModal, SectionCard } from '@/shared/ui';
import { ConfluencePagesModal } from './ConfluencePagesModal';

const MANAGE_API_TOKENS_URL = 'https://id.atlassian.com/manage-profile/security/api-tokens';

type ConfluenceLinkPanelProps = {
  spaceId: string;
  spaceName: string;
  link: WikiConfluenceLink | null;
};

export function ConfluenceLinkPanel({ spaceId, spaceName, link }: ConfluenceLinkPanelProps) {
  // Held here so that it survives the change from the link form to the linked Space.
  const [isChoosing, setChoosing] = useState(false);
  return (
    <SectionCard title="Confluence">
      {link ? (
        <LinkedSpace
          spaceId={spaceId}
          spaceName={spaceName}
          link={link}
          isChoosing={isChoosing}
          onChoosingChange={setChoosing}
        />
      ) : (
        <LinkWhenEmpty spaceId={spaceId} onLinked={() => setChoosing(true)} />
      )}
    </SectionCard>
  );
}

/** A rejected request shows its message; Confluence failures are MSG50 (AC-009.20). */
function showFailure<T>(failure: ApiError, form?: Parameters<typeof applyApiErrors<T>>[0]) {
  if (isUnauthorizedError(failure)) return;
  if (form && applyApiErrors(form, failure)) return;
  if (failure.code === 'MSG50')
    showMessage('MSG50', { ...failure.params, tracker_name: 'Confluence' });
  else showMessage(failure.code, failure.params);
}

function useRefreshSettings(spaceId: string) {
  const client = useQueryClient();
  return () => client.invalidateQueries({ queryKey: getGetWikiSpaceSettingsQueryKey(spaceId) });
}

type LinkFormProps = { spaceId: string; onLinked: () => void };

/** "Link to Confluence" only on an empty Space: no folder, no top-level document, empty trash (AC-009.20). */
function LinkWhenEmpty({ spaceId, onLinked }: LinkFormProps) {
  const folders = useListWikiFolders(spaceId);
  const documents = useListWikiDocuments(spaceId, {});
  // The trash is read only when nothing else is in the Space, so the Trash tab stays lazy.
  const isEmptyOutsideTrash = folders.data?.length === 0 && documents.data?.length === 0;
  const trash = useListWikiTrash(spaceId, { query: { enabled: isEmptyOutsideTrash } });
  const isEmpty = isEmptyOutsideTrash && trash.data?.length === 0;
  if (!isEmpty) return <Typography.Text type="secondary">Not linked.</Typography.Text>;
  return <LinkForm spaceId={spaceId} onLinked={onLinked} />;
}

function LinkForm({ spaceId, onLinked }: LinkFormProps) {
  const [form] = Form.useForm<LinkWikiConfluenceRequest>();
  const refresh = useRefreshSettings(spaceId);
  const linkSpace = useLinkWikiSpaceToConfluence({
    mutation: { meta: { handlesOwnErrors: true } },
  });
  return (
    <AppForm<LinkWikiConfluenceRequest>
      form={form}
      layout="vertical"
      aria-label="Link to Confluence"
      onFinish={(data) => {
        if (linkSpace.isPending) return;
        linkSpace.mutate(
          { spaceId, data },
          {
            onSuccess: () => {
              showMessage('MSG05');
              onLinked();
              void refresh();
            },
            onError: (failure) => showFailure(failure, form),
          },
        );
      }}
    >
      <Alert
        type="info"
        showIcon
        title="Everyone who can view this Space will read the pages that have no restrictions in Confluence."
      />
      <FormField<LinkWikiConfluenceRequest>
        name="spaceKey"
        label="Space key"
        rules={[rules.required('Space key'), rules.maxLength('Space key', 255)]}
      >
        <Input />
      </FormField>
      <CredentialFields />
      <Button type="primary" htmlType="submit" loading={linkSpace.isPending}>
        Link to Confluence
      </Button>
    </AppForm>
  );
}

function CredentialFields() {
  return (
    <>
      <FormField<LinkWikiConfluenceRequest>
        name="email"
        label="Email"
        rules={[rules.required('Email'), rules.maxLength('Email', 255)]}
      >
        <Input type="email" autoComplete="off" />
      </FormField>
      <FormField<LinkWikiConfluenceRequest>
        name="apiToken"
        label="API token"
        rules={[rules.required('API token'), rules.maxLength('API token', 1000)]}
        extra={
          <a href={MANAGE_API_TOKENS_URL} target="_blank" rel="noopener noreferrer">
            Manage API tokens
          </a>
        }
      >
        <Input.Password autoComplete="new-password" />
      </FormField>
    </>
  );
}

function LinkedSpace({
  spaceId,
  spaceName,
  link,
  isChoosing,
  onChoosingChange,
}: {
  spaceId: string;
  spaceName: string;
  link: WikiConfluenceLink;
  isChoosing: boolean;
  onChoosingChange: (isChoosing: boolean) => void;
}) {
  const client = useQueryClient();
  const refresh = useRefreshSettings(spaceId);
  const [isReplaceOpen, setReplaceOpen] = useState(false);
  const [isUnlinkOpen, setUnlinkOpen] = useState(false);
  const sync = useSyncWikiSpaceFromConfluence({ mutation: { meta: { handlesOwnErrors: true } } });
  const unlink = useUnlinkWikiSpaceFromConfluence({
    mutation: { meta: { handlesOwnErrors: true } },
  });
  const isBusy = sync.isPending || unlink.isPending;
  const lastSync =
    link.lastSyncAt === null
      ? '—'
      : `${formatDateTime(link.lastSyncAt)} · ${
          link.lastSyncResult === 'FAILED'
            ? `Failed (${link.lastSyncErrorCode ?? '—'})`
            : 'Succeeded'
        }`;
  return (
    <Flex vertical gap="middle">
      <Descriptions
        column={1}
        items={[
          { key: 'space', label: 'Space key', children: link.spaceKey },
          { key: 'email', label: 'Email', children: link.email },
          {
            key: 'linked',
            label: 'Linked',
            children: `${formatDateTime(link.linkedAt)} · ${link.linkedBy}`,
          },
          { key: 'sync', label: 'Last synchronisation', children: lastSync },
        ]}
      />
      {!link.pagesChosen && (
        <Alert type="warning" showIcon title="No page is synchronised until you choose pages." />
      )}
      <Flex gap="small" wrap>
        <Button disabled={isBusy} onClick={() => onChoosingChange(true)}>
          Choose pages
        </Button>
        <Button
          type="primary"
          loading={sync.isPending}
          disabled={isBusy || !link.pagesChosen}
          onClick={() =>
            sync.mutate(
              { spaceId },
              { onSuccess: () => void refresh(), onError: (failure) => showFailure(failure) },
            )
          }
        >
          Sync now
        </Button>
        <Button disabled={isBusy} onClick={() => setReplaceOpen(true)}>
          Replace API token
        </Button>
        <Button danger disabled={isBusy} onClick={() => setUnlinkOpen(true)}>
          Unlink
        </Button>
      </Flex>
      {isChoosing && (
        <ConfluencePagesModal
          spaceId={spaceId}
          hasSavedSelection={link.pagesChosen}
          onSaved={() => void refresh()}
          onFailure={(failure) => showFailure(failure)}
          onClose={() => onChoosingChange(false)}
        />
      )}
      {isReplaceOpen && (
        <ReplaceCredentialModal spaceId={spaceId} onClose={() => setReplaceOpen(false)} />
      )}
      {isUnlinkOpen && (
        <ConfirmDialog
          isOpen
          code="MSG_NEW_WIKI_1"
          params={{ space_name: spaceName }}
          isDanger
          okText="Unlink"
          isConfirming={unlink.isPending}
          onCancel={() => {
            if (!unlink.isPending) setUnlinkOpen(false);
          }}
          onConfirm={() => {
            if (unlink.isPending) return;
            unlink.mutate(
              { spaceId },
              {
                onSuccess: () => {
                  setUnlinkOpen(false);
                  showMessage('MSG05');
                  // Every page of the Space is gone with the link (AC-009.15).
                  void Promise.all([
                    refresh(),
                    client.invalidateQueries({ queryKey: getListWikiDocumentsQueryKey(spaceId) }),
                    client.invalidateQueries({ queryKey: getListWikiFoldersQueryKey(spaceId) }),
                    client.invalidateQueries({ queryKey: getListWikiTrashQueryKey(spaceId) }),
                  ]);
                },
                onError: (failure) => showFailure(failure),
              },
            );
          }}
        />
      )}
    </Flex>
  );
}

type CredentialValues = Omit<LinkWikiConfluenceRequest, 'spaceKey'>;

function ReplaceCredentialModal({ spaceId, onClose }: { spaceId: string; onClose: () => void }) {
  const [form] = Form.useForm<CredentialValues>();
  const refresh = useRefreshSettings(spaceId);
  const replace = useReplaceWikiConfluenceCredential({
    mutation: { meta: { handlesOwnErrors: true } },
  });
  return (
    <FormModal<CredentialValues>
      isOpen
      title="Replace API Token"
      form={form}
      okText="Save"
      isSubmitting={replace.isPending}
      onSubmit={(data) => {
        if (replace.isPending) return;
        replace.mutate(
          { spaceId, data },
          {
            onSuccess: () => {
              showMessage('MSG05');
              void refresh();
              onClose();
            },
            onError: (failure) => showFailure(failure, form),
          },
        );
      }}
      onCancel={() => {
        if (!replace.isPending) onClose();
      }}
    >
      <CredentialFields />
    </FormModal>
  );
}
