/** One Review screen with tabs — STORY-019 (AC-019.1–AC-019.3). */
import { Tabs } from 'antd';
import { Navigate, useLocation, useSearchParams } from 'react-router';
import { paths } from '@/shared/routing';
import { ExpiredTicketsPage } from './ExpiredTicketsPage';
import { NeedsUpdateTab } from './NeedsUpdateTab';
import { ReviewHistoryPage } from './ReviewHistoryPage';
import { ReviewQueuePage } from './ReviewQueuePage';
import { useReviewTabCounts } from '../hooks/useReviewTabCounts';
import styles from './ReviewPage.module.css';

type ReviewTabKey = 'queue' | 'expired' | 'needs-update' | 'history';

const TAB_KEYS: readonly ReviewTabKey[] = ['queue', 'expired', 'needs-update', 'history'];

function parseReviewTab(value: string | null): ReviewTabKey {
  return TAB_KEYS.find((key) => key === value) ?? 'queue';
}

function tabLabel(text: string, count: number | undefined) {
  if (!count) return text;
  return (
    <>
      {text} <span className={styles.count}>{count}</span>
    </>
  );
}

export function ReviewPage() {
  const counts = useReviewTabCounts();
  const [searchParams, setSearchParams] = useSearchParams();
  const activeTab = parseReviewTab(searchParams.get('tab'));

  function handleTabChange(nextKey: string) {
    setSearchParams({ tab: parseReviewTab(nextKey) }, { replace: false });
  }

  return (
    <Tabs
      type="card"
      classNames={{ header: styles.header, item: styles.tab, body: styles.body }}
      activeKey={activeTab}
      onChange={handleTabChange}
      items={[
        {
          key: 'queue',
          label: tabLabel('Waiting for review', counts.queue),
          children: activeTab === 'queue' ? <ReviewQueuePage /> : null,
        },
        {
          key: 'expired',
          label: tabLabel('Expired', counts.expired),
          children: activeTab === 'expired' ? <ExpiredTicketsPage /> : null,
        },
        {
          key: 'needs-update',
          label: tabLabel('Needs update', counts.needsUpdate),
          children: activeTab === 'needs-update' ? <NeedsUpdateTab /> : null,
        },
        {
          key: 'history',
          label: 'History',
          children: activeTab === 'history' ? <ReviewHistoryPage /> : null,
        },
      ]}
    />
  );
}

function ReviewTabRedirect({ tab }: { tab: ReviewTabKey }) {
  const { search } = useLocation();
  const params = new URLSearchParams([['tab', tab]]);
  for (const [key, value] of new URLSearchParams(search)) {
    if (key !== 'tab') params.append(key, value);
  }
  return <Navigate to={`${paths.review}?${params.toString()}`} replace />;
}

export function ReviewQueueRedirect() {
  return <ReviewTabRedirect tab="queue" />;
}

export function ExpiredTicketsRedirect() {
  return <ReviewTabRedirect tab="expired" />;
}

export function ReviewHistoryRedirect() {
  return <ReviewTabRedirect tab="history" />;
}

export default ReviewPage;
