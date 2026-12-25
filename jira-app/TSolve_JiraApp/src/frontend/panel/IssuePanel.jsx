// 3.3 Issue Panel (jira-app STORY-001, STORY-008, STORY-012): the issue's Solution status (Pending review, Changes
// requested, Rejected, Published) and the way into the Solution Form, including "Edit and resubmit" for the writer's
// ticket in Changes requested.
// No Published-ticket search in Jira (spec change 2026-11-14): search is on the T-Solve web app.
import React, { useCallback, useEffect, useState } from 'react';
import { Button, Inline, SectionMessage, Spinner, Stack, Text, useProductContext } from '@forge/react';
import { events, requestJira, showFlag } from '@forge/bridge';
import { getIssuePanel, getReviewFeedback, openSolutionForm } from '../api/tsolveClient';
import { DONE, readIssue } from '../background/watchDone';
import { doneFlag, SolutionFormModal } from '../form/SolutionFormModal';
import { message } from '../messages';
import { AskLogModal } from './AskLogModal';
import { IssueAssistPart } from './IssueAssistPart';
import { ReporterQuestion } from './ReporterQuestion';
import { emptyText, publishedText, statusNotice } from './panelTexts';

export const PANEL_LABELS = {
  writeSolution: 'Write Solution',
  continueDraft: 'Continue draft',
  // A Jira App label, not an SRS message (AC-012.1 — user, 2026-11-14).
  editAndResubmit: 'Edit and resubmit',
  // A Jira App text, not an SRS message (AC-008.1 — user, 2026-12-06).
  notMatched: 'Your Jira account is not matched to a T-Solve account. Ask your T-Solve Admin if you need access.',
};

// The statuses whose review feedback the panel reads (ticket-review AC-009.13).
const FEEDBACK_STATUSES = ['CHANGES_REQUESTED', 'REJECTED', 'NEEDS_UPDATE', 'UNPUBLISHED'];
// The feedback the writer acts on; the other codes are worded by statusNotice.
const WRITER_FEEDBACK = ['MSG64', 'REJECTED'];

/** A suspended Workspace is named (AC-008.18); every other failure is MSG06. */
function failureCode(failure) {
  return failure?.code === 'MSG150' ? 'MSG150' : 'MSG06';
}

export function IssuePanel() {
  const context = useProductContext();
  const issueKey = context?.extension?.issue?.key;
  const [panel, setPanel] = useState(null);
  const [issue, setIssue] = useState(null);
  const [feedback, setFeedback] = useState(null);
  const [failed, setFailed] = useState(null);
  const [form, setForm] = useState(null);
  const [askLogOpen, setAskLogOpen] = useState(false);

  const load = useCallback(async () => {
    if (!issueKey) {
      return;
    }
    try {
      const [state, issueRead] = await Promise.all([getIssuePanel(issueKey), readIssue(requestJira, issueKey)]);
      // A change request (MSG64, AC-008.7), a Reject reason (AC-008.9), or why the ticket is no longer usable as it is
      // (AC-008.12, AC-008.13).
      const reviewed = FEEDBACK_STATUSES.includes(state.ticketStatus);
      const review = reviewed ? await getReviewFeedback(issueKey).catch(() => null) : null;
      setPanel(state);
      setIssue(issueRead);
      setFeedback(review);
      setFailed(null);
    } catch (failure) {
      setFailed(failureCode(failure));
    }
  }, [issueKey]);

  useEffect(() => {
    load();
  }, [load]);

  // The status read on load goes stale when the issue moves (BUG-231): reload when Jira reports a change.
  useEffect(() => {
    const subscription = events.on('JIRA_ISSUE_CHANGED', () => load());
    return () => {
      Promise.resolve(subscription)
        .then((handle) => handle?.unsubscribe?.())
        .catch(() => {});
    };
  }, [load]);

  const openForm = async () => {
    try {
      // The button may be stale (BUG-231): Write Solution and Continue draft only while the issue is still Done
      // (AC-001.4, AC-008.3); the Draft itself is kept (AC-008.11).
      const current = await readIssue(requestJira, issueKey);
      if (current.category !== DONE) {
        setIssue(current);
        return;
      }
      const opened = await openSolutionForm(issueKey, { summary: current.summary, description: current.description });
      if (opened?.mayOpen) {
        setForm(opened);
      } else {
        load();
      }
    } catch (failure) {
      setFailed(failureCode(failure));
    }
  };

  // The writer's ticket in Changes requested: the form opens with the Draft or the ticket's Solution (AC-012.2).
  const openResubmission = async () => {
    try {
      const current = await readIssue(requestJira, issueKey);
      const opened = await openSolutionForm(issueKey, {
        summary: current.summary,
        description: current.description,
        resubmit: true,
      });
      if (opened?.mayOpen) {
        setForm({ ...opened, resubmit: true });
      } else {
        load();
      }
    } catch (failure) {
      setFailed(failureCode(failure));
    }
  };

  if (failed) {
    return (
      <SectionMessage appearance="error">
        <Text>{message(failed)}</Text>
      </SectionMessage>
    );
  }
  if (!panel) {
    return <Spinner label="loading" />;
  }
  const reporterQuestion = panel.suggestionQuestion && (
    <ReporterQuestion key={issueKey} issueKey={issueKey} question={panel.suggestionQuestion} />
  );
  if (!panel.linked) {
    // Identity's Jira synchronisation links matched accounts; the app offers no linking (AC-008.1, AC-008.16).
    return (
      <Stack space="space.200">
        {reporterQuestion}
        <Text>{PANEL_LABELS.notMatched}</Text>
      </Stack>
    );
  }

  const done = issue?.category === DONE;
  const notice = statusNotice(panel.ticketStatus, feedback);
  const writerFeedback = WRITER_FEEDBACK.includes(feedback?.code) ? feedback : null;
  // Whether the panel already says what the state of the Solution is, or offers a next step.
  const says = notice || writerFeedback || ['PENDING_REVIEW', 'PUBLISHED'].includes(panel.ticketStatus);
  const offers = panel.mayResubmit || (done && (panel.hasDraft || panel.mayOpenForm));
  const empty = !says && (panel.ticketStatus || (!offers && !reporterQuestion && !panel.issueAssist));
  return (
    <Stack space="space.200">
      {reporterQuestion}
      {empty && <Text>{emptyText(panel.ticketStatus, done)}</Text>}
      {panel.ticketStatus === 'PENDING_REVIEW' && (
        <SectionMessage appearance="information">
          <Text>{message('MSG65')}</Text>
        </SectionMessage>
      )}
      {panel.ticketStatus === 'PUBLISHED' && (
        <SectionMessage appearance="success">
          <Text>{publishedText(panel.solutionScope)}</Text>
        </SectionMessage>
      )}
      {notice && (
        <SectionMessage appearance="warning">
          <Text>{notice}</Text>
        </SectionMessage>
      )}
      {writerFeedback && (
        <SectionMessage appearance="warning">
          <Stack space="space.100">
            <Text>{message(writerFeedback.code, writerFeedback.params)}</Text>
            {panel.mayResubmit && (
              <Inline>
                <Button appearance="primary" onClick={openResubmission}>
                  {PANEL_LABELS.editAndResubmit}
                </Button>
              </Inline>
            )}
          </Stack>
        </SectionMessage>
      )}
      {!writerFeedback && panel.mayResubmit && (
        <Inline>
          <Button appearance="primary" onClick={openResubmission}>
            {PANEL_LABELS.editAndResubmit}
          </Button>
        </Inline>
      )}
      {panel.hasDraft && done && (
        <SectionMessage appearance="information">
          <Stack space="space.100">
            <Text>{message('MSG77')}</Text>
            <Inline>
              <Button appearance="primary" onClick={openForm}>
                {PANEL_LABELS.continueDraft}
              </Button>
            </Inline>
          </Stack>
        </SectionMessage>
      )}
      {!panel.hasDraft && panel.mayOpenForm && done && (
        <Inline>
          <Button appearance="primary" onClick={openForm}>
            {PANEL_LABELS.writeSolution}
          </Button>
        </Inline>
      )}
      {panel.issueAssist && (
        <IssueAssistPart
          issueKey={issueKey}
          part={panel.issueAssist}
          timeZone={context?.timezone}
          onViewLog={() => setAskLogOpen(true)}
        />
      )}
      {askLogOpen && (
        <AskLogModal issueKey={issueKey} timeZone={context?.timezone} onClose={() => setAskLogOpen(false)} />
      )}
      {form && (
        <SolutionFormModal
          issueKey={issueKey}
          summary={issue?.summary ?? ''}
          form={form}
          resubmit={form.resubmit === true}
          feedback={form.resubmit ? feedback : null}
          onDone={(outcome, title) => {
            setForm(null);
            showFlag(doneFlag(issueKey, outcome, title));
            load();
          }}
        />
      )}
    </Stack>
  );
}

