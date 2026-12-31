import { DownloadOutlined } from '@ant-design/icons';
import { Button, Flex, Typography } from 'antd';
import { useNavigate } from 'react-router';
import { formatDateTime } from '@/shared/lib';
import { paths } from '@/shared/routing';
import { EmptyState, ErrorState, LoadingState } from '@/shared/ui';
import { documentTypeLabels } from '../documentTypes';
import { useWikiDocument, wikiDocumentFileUrl } from '../hooks/useWikiDocument';
import { WikiIndexState } from './WikiIndexState';
import styles from '../pages/WikiHomePage.module.css';
import { ConfluenceTags } from './ConfluenceSource';
import { WikiFileView } from './WikiFileView';

type WikiPreviewProps = {
  /** The previewed row; undefined when the list is empty (MSG04) or not loaded yet. */
  documentId: string | undefined;
  isListPending: boolean;
};

/** 11.1 preview pane (AC-002.24, AC-002.25, AC-002.27). */
export function WikiPreview({ documentId, isListPending }: WikiPreviewProps) {
  const navigate = useNavigate();
  const document = useWikiDocument(documentId ?? '');
  if (isListPending) return <LoadingState />;
  if (!documentId) return <EmptyState />;
  if (document.isPending) return <LoadingState />;
  if (document.isError) {
    if (document.error.status === 404 && document.error.code === 'MSG110')
      return <EmptyState code="MSG110" />;
    return (
      <ErrorState
        sectionName="Preview"
        error={document.error}
        onRetry={() => void document.refetch()}
      />
    );
  }
  const data = document.data;
  return (
    <>
      <div className={styles.previewHead}>
        <Typography.Title level={3} className={styles.previewTitle}>
          {data.title}
        </Typography.Title>
        <Flex gap="small" wrap align="center">
          <Typography.Text type="secondary">
            {data.visibility === 'COMPANY_WIDE' ? 'Company-wide' : 'Department'}
          </Typography.Text>
          <ConfluenceTags document={data} />
        </Flex>
        <div className={styles.previewActions}>
          <Button
            type="primary"
            block
            onClick={() => void navigate(paths.wikiDocument(data.documentId))}
          >
            Open
          </Button>
          {data.sourceUrl !== null ? (
            <Button block href={data.sourceUrl} target="_blank" rel="noopener noreferrer">
              Open in Confluence
            </Button>
          ) : (
            <Button
              block
              icon={<DownloadOutlined aria-hidden />}
              href={wikiDocumentFileUrl(data.documentId)}
              download={data.fileName ?? undefined}
            >
              Download
            </Button>
          )}
        </div>
      </div>
      <div className={styles.previewBody}>
        <dl className={styles.details}>
          <dt>Type</dt>
          <dd>{documentTypeLabels[data.documentType]}</dd>
          <dt>Space</dt>
          <dd>{data.spaceName}</dd>
          <dt>Folder</dt>
          <dd>{data.folderName ?? '—'}</dd>
          <dt>Owner</dt>
          <dd>{data.owner}</dd>
          <dt>Updated</dt>
          <dd>{formatDateTime(data.updatedAt)}</dd>
          {data.fileName !== null && data.fileSize !== null && (
            <>
              <dt>File</dt>
              <dd>{data.fileName}</dd>
              <dt>Size</dt>
              <dd>{`${Math.max(1, Math.round(data.fileSize / 1024))} KB`}</dd>
            </>
          )}
          <dt>Index</dt>
          <dd>
            <WikiIndexState status={data.indexStatus} error={data.indexError} />
          </dd>
        </dl>
        {data.fileName === null ? (
          <div className={styles.excerpt}>{data.content.slice(0, 420)}</div>
        ) : (
          <WikiFileView
            key={data.documentId}
            documentId={data.documentId}
            fileName={data.fileName}
            title={data.title}
            variant="preview"
            fallback={<div className={styles.excerpt}>{data.content.slice(0, 420)}</div>}
          />
        )}
      </div>
    </>
  );
}
