/** 11.5 "Choose pages" (popup) — wiki STORY-009 (AC-009.30). */
import { Alert, Button, Checkbox, Flex, Form, Tree, Typography, type TreeDataNode } from 'antd';
import { useMemo, useState } from 'react';
import {
  useChooseWikiConfluencePages,
  useListWikiConfluencePages,
  type ApiError,
  type WikiConfluencePages,
} from '@/shared/api';
import { msg, showMessage } from '@/shared/messages';
import { ConfirmDialog, FormModal, LoadingState } from '@/shared/ui';

type ConfluencePagesModalProps = {
  spaceId: string;
  /** False for a new link: nothing is stored yet, so a save removes nothing. */
  hasSavedSelection: boolean;
  onSaved: () => void;
  onFailure: (failure: ApiError) => void;
  onClose: () => void;
};

export function ConfluencePagesModal({
  spaceId,
  hasSavedSelection,
  onSaved,
  onFailure,
  onClose,
}: ConfluencePagesModalProps) {
  const [form] = Form.useForm();
  // Read once per opening: a refetch would change the tree under the user's ticks.
  const pages = useListWikiConfluencePages(spaceId, {
    query: { staleTime: Infinity, gcTime: 0 },
  });
  const tree = useMemo(() => buildTree(pages.data ?? NO_PAGES), [pages.data]);
  const { items, defaultSelected } = pages.data ?? NO_PAGES;
  // Null until the user changes something: the saved selection shows.
  const [edited, setEdited] = useState<Selection | null>(null);
  const { isAllPages, ticked } = edited ?? { isAllPages: defaultSelected, ticked: tree.saved };
  const [isConfirmOpen, setConfirmOpen] = useState(false);
  const choose = useChooseWikiConfluencePages({ mutation: { meta: { handlesOwnErrors: true } } });
  const isNothingTicked = items.length === 0 ? !isAllPages : ticked.size === 0;
  const removesPages =
    hasSavedSelection &&
    items.some(
      ({ contentId, type }) =>
        type === 'page' && tree.saved.has(contentId) && !ticked.has(contentId),
    );

  function tick(contentId: string, isTicked: boolean) {
    const next = new Set(ticked);
    const pending = [contentId];
    for (let id = pending.pop(); id !== undefined; id = pending.pop()) {
      if (isTicked) next.add(id);
      else next.delete(id);
      pending.push(...(tree.children.get(id) ?? []));
    }
    setEdited({ isAllPages, ticked: next });
  }

  function save() {
    if (choose.isPending) return;
    // An item needs a mark only where it differs from what it inherits (AC-009.28).
    const marks = items
      .map(({ contentId, parentId }) => ({
        contentId,
        selected: ticked.has(contentId),
        inherited: parentId === null ? isAllPages : ticked.has(parentId),
      }))
      .filter(({ selected, inherited }) => selected !== inherited)
      .map(({ contentId, selected }) => ({ contentId, selected }));
    choose.mutate(
      { spaceId, data: { defaultSelected: isAllPages, marks } },
      {
        onSuccess: () => {
          showMessage('MSG05');
          onSaved();
          onClose();
        },
        onError: (failure) => {
          setConfirmOpen(false);
          onFailure(failure);
        },
      },
    );
  }

  return (
    <>
      <FormModal
        isOpen
        title="Choose Pages"
        form={form}
        okText="Save"
        isOkDisabled={!pages.data || isNothingTicked}
        isSubmitting={choose.isPending}
        onSubmit={() => {
          if (removesPages) setConfirmOpen(true);
          else save();
        }}
        onCancel={() => {
          if (!choose.isPending) onClose();
        }}
      >
        {pages.isPending && <LoadingState />}
        {pages.isError && (
          <Alert
            type="error"
            showIcon
            role="alert"
            title={msg(pages.error.code, { ...pages.error.params, tracker_name: 'Confluence' })}
            action={<Button onClick={() => void pages.refetch()}>Try again</Button>}
          />
        )}
        {pages.data && (
          <Flex vertical gap="small">
            <Typography.Text type="secondary">
              Pages added later below a ticked item are synchronised too.
            </Typography.Text>
            <Checkbox
              checked={isAllPages}
              indeterminate={ticked.size > 0 && ticked.size < items.length}
              onChange={({ target }) => {
                setEdited({
                  isAllPages: target.checked,
                  ticked: new Set(target.checked ? items.map((item) => item.contentId) : []),
                });
              }}
            >
              All pages
            </Checkbox>
            <Tree
              aria-label="Confluence pages"
              checkable
              checkStrictly
              selectable={false}
              height={400}
              treeData={tree.nodes}
              defaultExpandedKeys={tree.nodes.map((node) => node.key)}
              checkedKeys={[...ticked]}
              onCheck={(_keys, { node, checked }) => tick(String(node.key), checked)}
            />
          </Flex>
        )}
      </FormModal>
      {isConfirmOpen && (
        <ConfirmDialog
          isOpen
          code="MSG_NEW_WIKI_2"
          isDanger
          okText="Save"
          isConfirming={choose.isPending}
          onConfirm={save}
          onCancel={() => {
            if (!choose.isPending) setConfirmOpen(false);
          }}
        />
      )}
    </>
  );
}

type Selection = { isAllPages: boolean; ticked: ReadonlySet<string> };

const NO_PAGES: WikiConfluencePages = { defaultSelected: true, marks: [], items: [] };

/** The items as tree nodes, and those ticked in the saved selection: own mark, else the parent's state. */
function buildTree({ items, marks, defaultSelected }: WikiConfluencePages) {
  const children = new Map<string | null, string[]>();
  const titles = new Map<string, string>();
  for (const { contentId, parentId, title } of items) {
    titles.set(contentId, title);
    const siblings = children.get(parentId);
    if (siblings) siblings.push(contentId);
    else children.set(parentId, [contentId]);
  }
  const markOf = new Map(marks.map((mark) => [mark.contentId, mark.selected]));
  const saved = new Set<string>();
  function nodes(parentId: string | null, isParentTicked: boolean): TreeDataNode[] {
    return (children.get(parentId) ?? []).map((contentId) => {
      const isTicked = markOf.get(contentId) ?? isParentTicked;
      if (isTicked) saved.add(contentId);
      return {
        key: contentId,
        title: titles.get(contentId),
        children: nodes(contentId, isTicked),
      };
    });
  }
  return { nodes: nodes(null, defaultSelected), children, saved };
}
