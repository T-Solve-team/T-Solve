import { useRef, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import type { FormInstance } from 'antd';
import {
  type ChatbotConversation,
  type ChatbotIssueAccess,
  type ChatbotIssueDraft,
  type ChatbotIssueRequest,
  getGetChatbotConversationQueryKey,
  getGetChatbotIssueAccessQueryKey,
  useCreateChatbotIssue,
  useDraftChatbotIssue,
  useGetChatbotIssueAccess,
} from '@/shared/api';
import { applyApiErrors } from '@/shared/forms';
import { showMessage, type MsgParams } from '@/shared/messages';

export type InlineIssueErrorCode = 'MSG148' | 'MSG149' | 'MSG157';

export type OpenIssueForm = {
  conversationId: string;
  answerId: string;
  draft: ChatbotIssueDraft;
  inlineError?: { code: InlineIssueErrorCode; params: MsgParams };
};

export type IssueFormValues = Omit<ChatbotIssueRequest, 'departmentId'> & {
  departmentId?: number;
};

const INLINE_ERROR_CODES = new Set<string>(['MSG148', 'MSG149', 'MSG157']);
const ISSUE_FIELDS = new Set<string>(['summary', 'description', 'departmentId']);

function isInlineIssueErrorCode(code: string): code is InlineIssueErrorCode {
  return INLINE_ERROR_CODES.has(code);
}

/**
 * Jira issue access, AI prefill draft and issue creation for 12.1 answers (STORY-016).
 * Only one inline form card may be open at a time (variant C).
 */
export function useChatbotIssue() {
  const client = useQueryClient();
  const [openForm, setOpenForm] = useState<OpenIssueForm | null>(null);
  const [draftingAnswerId, setDraftingAnswerId] = useState<string | null>(null);
  const drafting = useRef(false);
  const creating = useRef(false);
  const draftGeneration = useRef(0);

  // AC-016.1: call once per page open and reuse across answers; AC-016.4: query error shows no MSG06.
  const access = useGetChatbotIssueAccess({
    query: {
      staleTime: Infinity,
      refetchOnWindowFocus: false,
      refetchOnReconnect: false,
    },
  });

  const draftMutation = useDraftChatbotIssue({
    mutation: { meta: { handlesOwnErrors: true } },
  });
  const createMutation = useCreateChatbotIssue({
    mutation: { meta: { handlesOwnErrors: true } },
  });

  function close() {
    draftGeneration.current += 1;
    setOpenForm(null);
  }

  function markUnmatched() {
    close();
    client.setQueryData<ChatbotIssueAccess>(getGetChatbotIssueAccessQueryKey(), {
      jiraAccountMatched: false,
    });
  }

  function startDraft(conversationId: string, answerId: string) {
    if (drafting.current || creating.current) return;
    drafting.current = true;
    const generation = ++draftGeneration.current;
    setDraftingAnswerId(answerId);
    draftMutation.mutate(
      { answerId },
      {
        onSuccess: (draft) => {
          if (draftGeneration.current === generation) {
            setOpenForm({ conversationId, answerId, draft });
          }
        },
        onError: (error) => {
          if (error.status === 401) return;
          if (error.status === 409) {
            markUnmatched();
            return;
          }
          showMessage('MSG06');
        },
        onSettled: () => {
          drafting.current = false;
          setDraftingAnswerId(null);
        },
      },
    );
  }

  function createIssue(values: ChatbotIssueRequest, form: FormInstance<IssueFormValues>) {
    if (!openForm || creating.current) return;
    creating.current = true;
    const { conversationId, answerId } = openForm;
    setOpenForm((current) =>
      current?.answerId === answerId ? { ...current, inlineError: undefined } : current,
    );
    createMutation.mutate(
      { answerId, data: values },
      {
        onSuccess: (jiraIssue) => {
          const key = getGetChatbotConversationQueryKey(conversationId);
          void client.cancelQueries({ queryKey: key }).then(() => {
            client.setQueryData<ChatbotConversation>(key, (current) =>
              current
                ? {
                    ...current,
                    turns: current.turns.map((turn) =>
                      turn.answer.answerId === answerId
                        ? { ...turn, answer: { ...turn.answer, jiraIssue } }
                        : turn,
                    ),
                  }
                : undefined,
            );
            setOpenForm((current) => (current?.answerId === answerId ? null : current));
          });
        },
        onError: (error) => {
          if (error.status === 401) return;
          if (error.status === 409) {
            markUnmatched();
            return;
          }
          const code = error.code;
          if (isInlineIssueErrorCode(code)) {
            setOpenForm((current) =>
              current?.answerId === answerId
                ? { ...current, inlineError: { code, params: error.params } }
                : current,
            );
            return;
          }
          const hasKnownFieldError = error.fieldErrors.some((fieldError) =>
            ISSUE_FIELDS.has(fieldError.field),
          );
          if (hasKnownFieldError && applyApiErrors(form, error)) return;
          showMessage('MSG06');
        },
        onSettled: () => {
          creating.current = false;
        },
      },
    );
  }

  return {
    jiraAccountMatched: access.data?.jiraAccountMatched,
    openForm,
    draftingAnswerId,
    isCreating: createMutation.isPending,
    startDraft,
    createIssue,
    close,
  };
}
