import { Flex, Form, Input, Select, Tabs, type FormRule, type TabsProps } from 'antd';
import { useEffect, useRef, useState } from 'react';
import {
  CloseKnowledgeGapRequestLinkType,
  isUnauthorizedError,
  type CloseKnowledgeGapRequest,
  type KnowledgeGapDetail,
  type TicketSearchResult,
  type WikiDocumentSummary,
} from '@/shared/api';
import { useSession } from '@/shared/auth';
import { rules } from '@/shared/forms';
import { msg, showMessage } from '@/shared/messages';
import { ErrorState, FormField, FormModal } from '@/shared/ui';
import {
  useCloseKnowledgeGapAction,
  useKnowledgeGapSolutionSearch,
  useKnowledgeGapWikiSearch,
} from '../hooks/useKnowledgeGapActions';

type CloseTab = 'SOLUTION' | 'WIKI_PAGE' | 'PASTE_LINK';

type CloseFormValues = {
  solutionId?: string;
  wikiDocumentId?: string;
  pastedLink?: string;
};

type LinkSelectOption = {
  value: string;
  label: string;
};

type CloseKnowledgeGapModalProps = {
  gap: Pick<KnowledgeGapDetail, 'id'>;
  isOpen: boolean;
  onClose: () => void;
};

const SEARCH_DELAY_MS = 300;
const UUID_PATTERN = '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}';
const TICKET_PATH_RE = new RegExp(`^/tickets/(${UUID_PATTERN})/?$`, 'i');
const WIKI_PATH_RE = new RegExp(`^/wiki/documents/(${UUID_PATTERN})/?$`, 'i');

function parseTSolveLink(raw: string): CloseKnowledgeGapRequest | null {
  const trimmed = raw.trim();
  if (!trimmed) return null;

  let pathname: string;
  if (trimmed.startsWith('/')) {
    if (trimmed.startsWith('//')) return null;
    try {
      const parsed = new URL(trimmed, 'https://tsolve.local');
      if (parsed.origin !== 'https://tsolve.local') return null;
      pathname = parsed.pathname;
    } catch {
      return null;
    }
  } else {
    try {
      const parsed = new URL(trimmed);
      if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return null;
      if (parsed.origin !== window.location.origin) return null;
      pathname = parsed.pathname;
    } catch {
      return null;
    }
  }

  const ticketMatch = TICKET_PATH_RE.exec(pathname);
  if (ticketMatch?.[1]) {
    return {
      linkType: CloseKnowledgeGapRequestLinkType.SOLUTION,
      linkId: ticketMatch[1],
    };
  }

  const wikiMatch = WIKI_PATH_RE.exec(pathname);
  if (wikiMatch?.[1]) {
    return {
      linkType: CloseKnowledgeGapRequestLinkType.WIKI_PAGE,
      linkId: wikiMatch[1],
    };
  }

  return null;
}

function solutionLabel(ticket: TicketSearchResult): string {
  return ticket.project.name ? `${ticket.title} (${ticket.project.name})` : ticket.title;
}

function wikiLabel(document: WikiDocumentSummary): string {
  return document.spaceName ? `${document.title} (${document.spaceName})` : document.title;
}

function activeFieldName(tab: CloseTab): keyof CloseFormValues {
  switch (tab) {
    case 'SOLUTION':
      return 'solutionId';
    case 'WIKI_PAGE':
      return 'wikiDocumentId';
    case 'PASTE_LINK':
      return 'pastedLink';
  }
}

function resolveLink(tab: CloseTab, values: CloseFormValues): CloseKnowledgeGapRequest | null {
  if (tab === 'SOLUTION') {
    return values.solutionId
      ? { linkType: CloseKnowledgeGapRequestLinkType.SOLUTION, linkId: values.solutionId }
      : null;
  }
  if (tab === 'WIKI_PAGE') {
    return values.wikiDocumentId
      ? { linkType: CloseKnowledgeGapRequestLinkType.WIKI_PAGE, linkId: values.wikiDocumentId }
      : null;
  }
  return values.pastedLink ? parseTSolveLink(values.pastedLink) : null;
}

const PASTE_LINK_RULES: FormRule[] = [
  rules.required('Paste a link'),
  {
    // A blank link is the required rule's error: the validator only sees pasted text.
    validator: (_rule, value: string) => {
      return parseTSolveLink(value)
        ? Promise.resolve()
        : Promise.reject(new Error(msg('MSG_NEW_KG_3')));
    },
  },
];

/**
 * Close Knowledge gap dialog (knowledge-gap STORY-005, OD4-C, AC-010.6, AC-010.7).
 * Searches Published Solutions (PM / TR only) and Wiki pages, or parses a pasted T-Solve link.
 */
export function CloseKnowledgeGapModal({ gap, isOpen, onClose }: CloseKnowledgeGapModalProps) {
  const { hasAnyRole } = useSession();
  const canSearchSolutions = hasAnyRole(['PROJECT_MANAGER', 'TICKET_RESOLVER']);

  const [form] = Form.useForm<CloseFormValues>();
  const [selectedTab, setSelectedTab] = useState<CloseTab | null>(null);
  const [solutionSearch, setSolutionSearch] = useState('');
  const [solutionQuery, setSolutionQuery] = useState('');
  const [wikiSearch, setWikiSearch] = useState('');
  const [wikiQuery, setWikiQuery] = useState('');
  const [pickedSolution, setPickedSolution] = useState<LinkSelectOption | null>(null);
  const [pickedWiki, setPickedWiki] = useState<LinkSelectOption | null>(null);
  const solutionDropdownOpen = useRef(false);
  const wikiDropdownOpen = useRef(false);
  const submitting = useRef(false);

  useEffect(() => {
    if (solutionSearch === '') return;
    const timer = setTimeout(() => setSolutionQuery(solutionSearch), SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [solutionSearch]);

  useEffect(() => {
    if (wikiSearch === '') return;
    const timer = setTimeout(() => setWikiQuery(wikiSearch), SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [wikiSearch]);

  const defaultTab: CloseTab = canSearchSolutions ? 'SOLUTION' : 'WIKI_PAGE';
  const activeTab: CloseTab =
    selectedTab === 'SOLUTION' && !canSearchSolutions ? 'WIKI_PAGE' : (selectedTab ?? defaultTab);

  const solutionId = Form.useWatch('solutionId', form);
  const wikiDocumentId = Form.useWatch('wikiDocumentId', form);
  const pastedLink = Form.useWatch('pastedLink', form);

  const solutions = useKnowledgeGapSolutionSearch(
    solutionQuery,
    isOpen && canSearchSolutions && activeTab === 'SOLUTION',
  );
  const wikiDocuments = useKnowledgeGapWikiSearch(wikiQuery, isOpen && activeTab === 'WIKI_PAGE');
  const close = useCloseKnowledgeGapAction();

  const fetchedSolutions: LinkSelectOption[] = solutionQuery
    ? (solutions.data?.content ?? []).map((ticket) => ({
        value: ticket.ticketId,
        label: solutionLabel(ticket),
      }))
    : [];
  const solutionOptions: LinkSelectOption[] =
    pickedSolution &&
    solutionId === pickedSolution.value &&
    !fetchedSolutions.some((option) => option.value === pickedSolution.value)
      ? [pickedSolution, ...fetchedSolutions]
      : fetchedSolutions;

  const fetchedWiki: LinkSelectOption[] = wikiQuery
    ? (wikiDocuments.data ?? []).map((document) => ({
        value: document.documentId,
        label: wikiLabel(document),
      }))
    : [];
  const wikiOptions: LinkSelectOption[] =
    pickedWiki &&
    wikiDocumentId === pickedWiki.value &&
    !fetchedWiki.some((option) => option.value === pickedWiki.value)
      ? [pickedWiki, ...fetchedWiki]
      : fetchedWiki;

  const chosenLink = resolveLink(activeTab, { solutionId, wikiDocumentId, pastedLink });

  function resetAndClose() {
    setSelectedTab(null);
    setSolutionSearch('');
    setSolutionQuery('');
    setWikiSearch('');
    setWikiQuery('');
    setPickedSolution(null);
    setPickedWiki(null);
    solutionDropdownOpen.current = false;
    wikiDropdownOpen.current = false;
    onClose();
  }

  // The tab keys are exactly the CloseTab values of tabItems.
  function handleTabChange(nextKey: string) {
    setSelectedTab(nextKey as CloseTab);
  }

  function handleSolutionSearch(value: string) {
    if (value === '' && !solutionDropdownOpen.current) return;
    const trimmed = value.trim();
    setSolutionSearch(trimmed);
    if (trimmed === '') setSolutionQuery('');
  }

  function handleWikiSearch(value: string) {
    if (value === '' && !wikiDropdownOpen.current) return;
    const trimmed = value.trim();
    setWikiSearch(trimmed);
    if (trimmed === '') setWikiQuery('');
  }

  function handleSubmit(values: CloseFormValues) {
    const target = resolveLink(activeTab, values);
    if (submitting.current || !target) return;
    submitting.current = true;
    close.mutate(
      {
        gapId: gap.id,
        data: target,
      },
      {
        onSuccess: resetAndClose,
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          if (error.fieldErrors.length > 0) {
            form.setFields([
              {
                name: activeFieldName(activeTab),
                errors: error.fieldErrors.map((item) => msg(item.code, item.params)),
              },
            ]);
            return;
          }
          if (error.code === 'MSG_NEW_KG_3') {
            form.setFields([{ name: activeFieldName(activeTab), errors: [msg('MSG_NEW_KG_3')] }]);
            return;
          }
          showMessage(error.code, error.params);
        },
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  }

  const solutionPanel = (
    <Flex vertical gap="middle">
      {solutionQuery !== '' && solutions.isError && (
        <ErrorState error={solutions.error} onRetry={() => void solutions.refetch()} />
      )}
      <FormField<CloseFormValues>
        name="solutionId"
        label="Solution"
        rules={[rules.required('Solution')]}
      >
        <Select<string, LinkSelectOption>
          aria-label="Solution"
          showSearch
          allowClear
          filterOption={false}
          onOpenChange={(open) => {
            solutionDropdownOpen.current = open;
          }}
          onSearch={handleSolutionSearch}
          onSelect={(value, option) => setPickedSolution({ value, label: option.label })}
          onClear={() => {
            setPickedSolution(null);
            setSolutionSearch('');
            setSolutionQuery('');
          }}
          loading={solutions.isFetching}
          disabled={close.isPending}
          notFoundContent={solutionQuery === '' || solutions.isFetching ? null : msg('MSG04')}
          virtual={false}
          options={solutionOptions}
        />
      </FormField>
    </Flex>
  );

  const wikiPanel = (
    <Flex vertical gap="middle">
      {wikiQuery !== '' && wikiDocuments.isError && (
        <ErrorState error={wikiDocuments.error} onRetry={() => void wikiDocuments.refetch()} />
      )}
      <FormField<CloseFormValues>
        name="wikiDocumentId"
        label="Wiki page"
        rules={[rules.required('Wiki page')]}
      >
        <Select<string, LinkSelectOption>
          aria-label="Wiki page"
          showSearch
          allowClear
          filterOption={false}
          onOpenChange={(open) => {
            wikiDropdownOpen.current = open;
          }}
          onSearch={handleWikiSearch}
          onSelect={(value, option) => setPickedWiki({ value, label: option.label })}
          onClear={() => {
            setPickedWiki(null);
            setWikiSearch('');
            setWikiQuery('');
          }}
          loading={wikiDocuments.isFetching}
          disabled={close.isPending}
          notFoundContent={wikiQuery === '' || wikiDocuments.isFetching ? null : msg('MSG04')}
          virtual={false}
          options={wikiOptions}
        />
      </FormField>
    </Flex>
  );

  const pastePanel = (
    <FormField<CloseFormValues> name="pastedLink" label="Paste a link" rules={PASTE_LINK_RULES}>
      <Input disabled={close.isPending} />
    </FormField>
  );

  const tabItems: NonNullable<TabsProps['items']> = [
    ...(canSearchSolutions
      ? [
          {
            key: 'SOLUTION',
            label: 'Solution',
            children: activeTab === 'SOLUTION' ? solutionPanel : null,
          },
        ]
      : []),
    {
      key: 'WIKI_PAGE',
      label: 'Wiki page',
      children: activeTab === 'WIKI_PAGE' ? wikiPanel : null,
    },
    {
      key: 'PASTE_LINK',
      label: 'Paste a link',
      children: activeTab === 'PASTE_LINK' ? pastePanel : null,
    },
  ];

  return (
    <FormModal<CloseFormValues>
      isOpen={isOpen}
      title="Close"
      form={form}
      okText="Save"
      isOkDisabled={chosenLink === null}
      isSubmitting={close.isPending}
      onSubmit={handleSubmit}
      onCancel={resetAndClose} // antd ignores Cancel and Escape while isSubmitting (confirmLoading)
    >
      <Tabs activeKey={activeTab} onChange={handleTabChange} items={tabItems} />
    </FormModal>
  );
}
