/** 11.1 Wiki Home — SRS III.11.1, Report3 UC-44. Navigator | list | preview (KAN-372). */
import {
  BookOutlined,
  FileTextOutlined,
  PlusOutlined,
  SearchOutlined,
  SettingOutlined,
  UploadOutlined,
} from '@ant-design/icons';
import { Button, Input, Tooltip, Typography } from 'antd';
import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { useGetWikiSpaceSettings } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { EmptyState, ErrorState, FormField, LoadingState } from '@/shared/ui';
import { ConfluenceTags } from '../components/ConfluenceSource';
import { FolderModal } from '../components/FolderModal';
import { FolderTree } from '../components/FolderTree';
import { WikiPreview } from '../components/WikiPreview';
import { documentTypeLabels } from '../documentTypes';
import { useWikiHome, WIKI_QUERY_MAX } from '../hooks/useWikiHome';
import { WikiIndexState } from '../components/WikiIndexState';
import styles from './WikiHomePage.module.css';

export function WikiHomePage() {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const home = useWikiHome();
  const [newFolderSpaceId, setNewFolderSpaceId] = useState<string | null>(null);
  const space = home.selectedSpace;
  const isManager = space?.accessLevel === 'KNOWLEDGE_MANAGER';
  const settings = useGetWikiSpaceSettings(home.spaceId, { query: { enabled: isManager } });
  // A Space linked to Confluence changes only through its synchronisation (AC-009.20); the server re-checks.
  const canChange = isManager && !settings.data?.confluence;
  const uploadParams = new URLSearchParams({ space: home.spaceId });
  if (home.folderId) uploadParams.set('folder', home.folderId);
  const folderName = home.folders.data?.find((f) => f.folderId === home.folderId)?.name;
  const title = home.isSearching
    ? `Search results for “${home.q}”`
    : space
      ? folderName
        ? `${space.name} / ${folderName}`
        : space.name
      : 'Company-wide';
  const withParams = (changes: Record<string, string | null>) => {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (value === null) next.delete(key);
      else next.set(key, value);
    }
    return { pathname: paths.wikiHome, search: next.toString() };
  };

  return (
    <section className={styles.explorer}>
      <nav aria-label="Wiki" className={styles.navigator}>
        <Link
          to={paths.wikiHome}
          className={styles.entry}
          aria-current={home.isCompanyWide ? 'page' : undefined}
        >
          <BookOutlined aria-hidden />
          Company-wide
        </Link>
        {home.spaces.isPending ? (
          <LoadingState />
        ) : home.spaces.isError ? (
          <ErrorState
            sectionName="Spaces"
            error={home.spaces.error}
            onRetry={() => void home.spaces.refetch()}
          />
        ) : (
          home.spaces.data.length > 0 && (
            <section aria-label="Spaces" className={`${styles.group} ${styles.spaces}`}>
              <span role="heading" aria-level={2} className={styles.label}>
                Spaces
              </span>
              {home.spaces.data.map((item) => (
                <div key={item.spaceId} className={styles.group}>
                  <Link
                    to={{
                      pathname: paths.wikiHome,
                      search: new URLSearchParams({ space: item.spaceId }).toString(),
                    }}
                    className={`${styles.entry} ${styles.spaceEntry}`}
                    aria-current={
                      item.spaceId === space?.spaceId && !home.folderId ? 'page' : undefined
                    }
                    aria-label={item.name}
                    aria-describedby={`wiki-access-${item.spaceId}`}
                  >
                    <span>{item.name}</span>
                    <span id={`wiki-access-${item.spaceId}`} className={styles.access}>
                      {item.accessLevel === 'KNOWLEDGE_MANAGER' ? 'Knowledge Manager' : 'View'}
                    </span>
                  </Link>
                  {item.spaceId === space?.spaceId &&
                    (home.folders.isPending ? (
                      <LoadingState />
                    ) : home.folders.isError ? (
                      <ErrorState
                        sectionName="Folders"
                        error={home.folders.error}
                        onRetry={() => void home.folders.refetch()}
                      />
                    ) : (
                      <FolderTree
                        key={home.spaceId}
                        folders={home.folders.data}
                        folderId={home.folderId}
                        onSelect={home.selectFolder}
                        managedSpaceId={canChange ? home.spaceId : undefined}
                      />
                    ))}
                </div>
              ))}
            </section>
          )
        )}
      </nav>
      <div className={styles.listPane}>
        <div className={styles.toolbar}>
          <WikiSearch key={home.q} q={home.q} onSearch={home.search} />
          {isManager && (
            <div className={styles.actions}>
              {canChange && (
                <Tooltip title="New folder">
                  <Button
                    aria-label="New folder"
                    icon={<PlusOutlined />}
                    disabled={!home.folders.isSuccess}
                    onClick={() => setNewFolderSpaceId(home.spaceId)}
                  />
                </Tooltip>
              )}
              <Tooltip title="Space Settings">
                <Button
                  aria-label="Space Settings"
                  icon={<SettingOutlined />}
                  onClick={() => void navigate(paths.spaceSettings(home.spaceId))}
                />
              </Tooltip>
              {canChange && (
                <Button
                  type="primary"
                  className={styles.upload}
                  icon={<UploadOutlined aria-hidden />}
                  onClick={() =>
                    void navigate({ pathname: paths.wikiUpload, search: uploadParams.toString() })
                  }
                >
                  Upload documents
                </Button>
              )}
            </div>
          )}
        </div>
        <div className={styles.listTitle}>
          <Typography.Title level={2} id="wiki-list-title">
            {title}
          </Typography.Title>
          {home.q ? (
            <Link to={withParams({ q: null, doc: null })} className={styles.nowrap}>
              Clear search
            </Link>
          ) : (
            home.rows && (
              <Typography.Text type="secondary" className={styles.nowrap}>
                {home.rows.length} {home.rows.length === 1 ? 'document' : 'documents'}
              </Typography.Text>
            )
          )}
        </div>
        <div className={styles.rows}>
          {home.isListPending ? (
            <LoadingState />
          ) : home.list.isError ? (
            <ErrorState
              sectionName={title}
              error={home.list.error}
              onRetry={() => void home.list.refetch()}
            />
          ) : !home.rows?.length ? (
            <EmptyState />
          ) : (
            <ul aria-labelledby="wiki-list-title" className={styles.list}>
              {home.rows.map((row) => (
                <li key={row.documentId}>
                  <Link
                    to={withParams({ doc: row.documentId })}
                    className={styles.row}
                    // The title alone names the link, like every document link in the app; the rest describes it.
                    aria-labelledby={`wiki-row-${row.documentId}`}
                    aria-describedby={`wiki-row-sub-${row.documentId} wiki-row-end-${row.documentId}`}
                    aria-current={row.documentId === home.previewId ? 'true' : undefined}
                  >
                    <span className={styles.fileIcon} aria-hidden>
                      <FileTextOutlined />
                    </span>
                    <span className={styles.rowMain}>
                      <span
                        id={`wiki-row-${row.documentId}`}
                        className={styles.rowTitle}
                        title={row.title}
                      >
                        {row.title}
                      </span>
                      <span id={`wiki-row-sub-${row.documentId}`} className={styles.rowSub}>
                        <span>{documentTypeLabels[row.documentType]}</span>
                        <span>
                          {row.spaceId === space?.spaceId
                            ? (row.folderName ?? 'Top level')
                            : row.spaceName}
                        </span>
                        <span>{row.owner}</span>
                      </span>
                      <span id={`wiki-row-end-${row.documentId}`} className={styles.rowEnd}>
                        <span>
                          {row.visibility === 'COMPANY_WIDE' ? 'Company-wide' : 'Department'}
                        </span>
                        <span>{formatDateTime(row.updatedAt)}</span>
                        <WikiIndexState status={row.indexStatus} error={row.indexError} compact />
                        <ConfluenceTags document={row} />
                      </span>
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>
      <aside aria-label="Preview" className={styles.preview}>
        {!home.list.isError && (
          <WikiPreview documentId={home.previewId} isListPending={home.isListPending} />
        )}
      </aside>
      {canChange && newFolderSpaceId === home.spaceId && home.folders.isSuccess && (
        <FolderModal
          spaceId={home.spaceId}
          folders={home.folders.data}
          parentId={home.folderId}
          onClose={() => setNewFolderSpaceId(null)}
        />
      )}
    </section>
  );
}

/** Only the unsubmitted draft is local; submitted Search is URL state. */
function WikiSearch({ q, onSearch }: { q: string; onSearch: (value: string) => void }) {
  const [draft, setDraft] = useState(q);
  const isTooLong = draft.length > WIKI_QUERY_MAX;
  return (
    <FormField
      className={styles.search}
      validateStatus={isTooLong ? 'error' : undefined}
      help={
        isTooLong ? msg('MSG02', { field_name: 'Search', max_length: WIKI_QUERY_MAX }) : undefined
      }
    >
      <Input
        type="search"
        aria-label="Search"
        placeholder="Search"
        prefix={<SearchOutlined aria-hidden />}
        value={draft}
        onChange={(event) => setDraft(event.target.value)}
        onPressEnter={() => onSearch(draft)}
      />
    </FormField>
  );
}

export default WikiHomePage;
