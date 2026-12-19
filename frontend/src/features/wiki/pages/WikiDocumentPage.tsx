/** 11.2 Wiki Document — SRS III.11.2, Report3 UC-49. */
import { Button, Descriptions, Flex, Space, Typography } from 'antd';
import { useState } from 'react';
import { useNavigate, useParams } from 'react-router';
import { formatDateTime } from '@/shared/lib';
import { paths } from '@/shared/routing';
import {
  ConfirmDialog,
  EmptyState,
  ErrorState,
  LoadingState,
  SectionCard,
  StatusTag,
} from '@/shared/ui';
import { ConfluenceTags, OpenInConfluence } from '../components/ConfluenceSource';
import { WikiFileView } from '../components/WikiFileView';
import { documentTypeLabels } from '../documentTypes';
import { useWikiDocument, wikiDocumentFileUrl } from '../hooks/useWikiDocument';
import { useWikiTrashMutations } from '../hooks/useWikiTrashMutations';
import { WikiIndexState } from '../components/WikiIndexState';
import styles from './WikiDocumentPage.module.css';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function WikiDocumentPage() {
  const { documentId = '' } = useParams();
  const isValidId = UUID_PATTERN.test(documentId);
  const document = useWikiDocument(isValidId ? documentId : '');
  const navigate = useNavigate();
  const [isDeleteOpen, setDeleteOpen] = useState(false);
  const { trash } = useWikiTrashMutations(document.data?.spaceId ?? '');
  if (!isValidId) return <EmptyState code="MSG110" />;
  if (document.isPending) return <LoadingState />;
  if (document.isError) {
    if (document.error.status === 404 && document.error.code === 'MSG110')
      return <EmptyState code="MSG110" />;
    return <ErrorState error={document.error} onRetry={() => void document.refetch()} />;
  }
  const data = document.data;
  const plainText = (
    <section aria-label="Content" className={styles.content}>
      {data.content}
    </section>
  );
  return (
    <SectionCard>
      <div className={styles.layout}>
        <Flex vertical gap="middle" className={styles.main}>
          <Space>
            <Typography.Title level={2}>{data.title}</Typography.Title>
            {data.inTrash && <StatusTag status="IN_TRASH" />}
            <ConfluenceTags document={data} />
          </Space>
          {data.inTrash || data.fileName === null ? (
            plainText
          ) : (
            <WikiFileView
              key={data.documentId}
              documentId={data.documentId}
              fileName={data.fileName}
              title={data.title}
              fallback={plainText}
            />
          )}
        </Flex>
        <Flex vertical gap="large" className={styles.rail}>
          <Descriptions
            column={1}
            layout="vertical"
            items={[
              { key: 'space', label: 'Space', children: data.spaceName },
              { key: 'folder', label: 'Folder', children: data.folderName ?? '—' },
              {
                key: 'visibility',
                label: 'Visibility',
                children: data.visibility === 'COMPANY_WIDE' ? 'Company-wide' : 'Department',
              },
              { key: 'type', label: 'Type', children: documentTypeLabels[data.documentType] },
              { key: 'owner', label: 'Owner', children: data.owner },
              { key: 'updated', label: 'Updated', children: formatDateTime(data.updatedAt) },
              {
                key: 'index',
                label: 'Index',
                children: <WikiIndexState status={data.indexStatus} error={data.indexError} />,
              },
            ]}
          />
          <Space>
            {data.sourceUrl !== null && <OpenInConfluence url={data.sourceUrl} />}
            {!data.inTrash && data.source === 'UPLOAD' && (
              <Button
                href={wikiDocumentFileUrl(data.documentId)}
                download={data.fileName ?? undefined}
              >
                Download
              </Button>
            )}
            {data.canDelete && !data.inTrash && (
              <Button danger disabled={trash.isPending} onClick={() => setDeleteOpen(true)}>
                Delete
              </Button>
            )}
          </Space>
        </Flex>
      </div>
      {isDeleteOpen && (
        <ConfirmDialog
          isOpen
          code="MSG100"
          params={{ title: data.title }}
          isDanger
          isConfirming={trash.isPending}
          onCancel={() => {
            if (!trash.isPending) setDeleteOpen(false);
          }}
          onConfirm={() => {
            if (trash.isPending) return;
            trash.mutate(
              { documentId },
              {
                onSuccess: () => {
                  void navigate(`${paths.wikiHome}?space=${data.spaceId}`);
                },
              },
            );
          }}
        />
      )}
    </SectionCard>
  );
}

export default WikiDocumentPage;
