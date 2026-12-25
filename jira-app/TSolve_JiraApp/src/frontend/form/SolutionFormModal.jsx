// 4.1 Solution Form and 4.2 AI Rewrite Preview (jira-app STORY-002, STORY-004, STORY-005, STORY-007, STORY-012), in one
// UI Kit Modal. Closing it keeps a Draft and never submits (AC-005.1, AC-005.5, AC-012.6).
import React, { useEffect, useRef, useState } from 'react';
import {
  Box,
  Button,
  ButtonGroup,
  ErrorMessage,
  Inline,
  Label,
  Link,
  List,
  ListItem,
  Modal,
  ModalBody,
  ModalFooter,
  ModalHeader,
  ModalTitle,
  ModalTransition,
  SectionMessage,
  Spinner,
  Stack,
  Text,
  TextArea,
  xcss,
} from '@forge/react';
import {
  checkSolution,
  rewriteSolution,
  saveSolutionDraft,
  submitSolution,
  useExistingSolution as recordExistingSolution,
} from '../api/tsolveClient';
import { message } from '../messages';
import { EMPTY_SECTIONS, normalize, SECTIONS, validateSections } from './sections';

// Screen and button names of SRS screens 4.1 and 4.2 (jira-app spec, English labels — user, 2026-11-11).
export const LABELS = {
  formTitle: 'Solution Form',
  rewriteTitle: 'AI Rewrite Preview',
  finish: 'Finish',
  close: 'Close',
  rewrite: 'Rewrite with AI',
  accept: 'Accept',
  discard: 'Discard',
  current: 'Current',
  rewritten: 'Rewritten',
  // Shown after Close; a Jira App label, not an SRS message (AC-005.1 — user, 2026-11-14).
  savedAsDraft: 'Saved as draft',
  // The checks on Finish and the other way out (AC-004.11, AC-004.12, AC-004.14; Jira App texts).
  openIt: 'Open it',
  solvedWithThis: 'Solved with this Solution',
  solvedWithExisting: 'Solved with an existing Solution',
  submitAnyway: 'Submit anyway',
  back: 'Back',
  sensitive: 'This text may hold sensitive data:',
  aiNotChecked: 'AI could not check this text',
  confirmExisting: 'No Solution is submitted and your draft is deleted.',
};

const KINDS = {
  PASSWORD: 'password',
  API_KEY_OR_TOKEN: 'API key or token',
  PRIVATE_KEY: 'private key',
  CONNECTION_STRING: 'connection string',
  EMAIL: 'email address',
  PHONE_NUMBER: 'phone number',
  NATIONAL_ID: 'national ID',
  CARD_NUMBER: 'card number',
  INTERNAL_IP: 'internal IP address',
  HOST_NAME: 'host name',
};

/** One finding of the check, worded as in the web app's import: "Possible password in Root cause: Ab***45". */
function findingText({ kind, label, section, maskedExcerpt }) {
  const field = String(section).toLowerCase().replace(/_(\w)/g, (_, letter) => letter.toUpperCase());
  const place = SECTIONS.find((candidate) => candidate.field === field)?.label ?? 'the Solution';
  return `Possible ${KINDS[kind] ?? label ?? 'sensitive data'} in ${place}: ${maskedExcerpt}`;
}


/**
 * The Jira flag shown once the form is gone: MSG66 after Finish (AC-004.2), "Saved as draft" after Close (AC-005.1), or
 * the `title` of the existing Solution that solved the issue (AC-004.14).
 */
export function doneFlag(issueKey, outcome, title) {
  if (outcome === 'solved') {
    return {
      id: `tsolve-solved-${issueKey}`,
      title: `Recorded as solved with ${title}.`,
      type: 'success',
      isAutoDismiss: true,
    };
  }
  const closed = outcome === 'closed';
  return {
    id: `tsolve-${closed ? 'draft' : 'submitted'}-${issueKey}`,
    title: closed ? LABELS.savedAsDraft : message('MSG66'),
    type: closed ? 'info' : 'success',
    isAutoDismiss: true,
  };
}

/**
 * The form for `issueKey`. `form` is the answer of openSolutionForm (`sections`, `message`); `onDone(outcome)` is
 * called with 'submitted' after Finish (the caller shows MSG66) or 'closed' once Close has kept the Draft (the
 * caller shows "Saved as draft"), or with 'solved' and the title of the existing Solution that solved the issue; the
 * caller then removes the Modal. `resubmit` makes Finish resubmit the ticket
 * in Changes requested, and `feedback` (MSG64) is shown above the sections (STORY-012).
 */
export function SolutionFormModal({ issueKey, summary, form, onDone, resubmit = false, feedback = null, submit = submitSolution, check = checkSolution }) {
  const [sections, setSections] = useState(normalize(form?.sections ?? EMPTY_SECTIONS));
  // Jira can still call the previous render's buttons while the last edit crosses the bridge (BUG-626, BUG-633).
  const latestSections = useRef(sections);
  const [step, setStep] = useState('form');
  const [rewritten, setRewritten] = useState(null);
  const [busy, setBusy] = useState(false);
  // Set at once, unlike `busy`, whose re-render reaches Forge later: Finish and Close never both run (BUG-237).
  const leaving = useRef(false);
  // The rewrite or the checks of Finish that run now; Close may stop either.
  const running = useRef(null);
  const [checks, setChecks] = useState(null);
  const [chosen, setChosen] = useState(null);
  const [fieldError, setFieldError] = useState(null);
  const [notice, setNotice] = useState(form?.message ? { appearance: 'warning', code: form.message.code } : null);

  // Forge cannot cancel an invokeRemote call, but the signal stops polling and makes any late result irrelevant.
  useEffect(() => () => running.current?.abort(), []);

  const updateSections = (next) => {
    latestSections.current = next;
    setSections(next);
  };

  const edit = (field, value) => {
    if (typeof value !== 'string' || value === latestSections.current[field]) return;
    updateSections({ ...latestSections.current, [field]: value });
    if (fieldError?.field === field || fieldError?.field === null) {
      setFieldError(null);
    }
  };

  const send = async (content) => {
    if (leaving.current) {
      return;
    }
    leaving.current = true;
    setBusy(true);
    try {
      await submit(issueKey, resubmit ? { summary, sections: content, resubmit: true } : { summary, sections: content });
      onDone('submitted');
    } catch (failure) {
      if (failure.code === 'MSG01' || failure.code === 'MSG02') {
        setFieldError({ field: failure.field, code: failure.code, params: failure.params });
      } else {
        setNotice({ appearance: 'error', code: failure.code === 'MSG69' ? 'MSG69' : 'MSG06' });
      }
      setStep('form');
      leaving.current = false;
    } finally {
      setBusy(false);
    }
  };

  // Nothing found, or the checks failed: submit at once (AC-004.13). Otherwise only "Submit anyway" submits.
  const finish = async () => {
    if (leaving.current) {
      return;
    }
    const content = latestSections.current;
    const invalid = validateSections(content);
    setFieldError(invalid);
    if (invalid) {
      return;
    }
    running.current?.abort();
    const controller = new AbortController();
    running.current = controller;
    setBusy(true);
    setNotice(null);
    let found;
    try {
      found = await check(issueKey, { summary, sections: content }, { signal: controller.signal });
    } catch {
      return; // Closed, or started again: the checks are stopped and nothing is sent.
    }
    if (controller.signal.aborted) {
      return;
    }
    running.current = null;
    if (!found.merge && found.findings.length === 0) {
      await send(content);
      return;
    }
    setBusy(false);
    setChecks(found);
    setStep('checks');
  };

  // The issue was solved with a Solution that exists already: no ticket (AC-004.14). A refusal changes nothing and the
  // form stays open (AC-004.15).
  const solveWith = async ({ id, title }) => {
    if (leaving.current) {
      return;
    }
    leaving.current = true;
    setBusy(true);
    try {
      await recordExistingSolution(issueKey, id);
      onDone('solved', title);
    } catch (failure) {
      setNotice({ appearance: 'error', code: failure.code === 'MSG08' ? 'MSG08' : 'MSG06' });
      setStep('form');
      setBusy(false);
      leaving.current = false;
    }
  };

  // Close and the dialog's own close control keep what was typed as the Draft (AC-005.1); on failure the form stays
  // open with its content (AC-005.4).
  const close = async () => {
    if (leaving.current || (busy && !running.current)) {
      return;
    }
    running.current?.abort();
    running.current = null;
    leaving.current = true;
    setBusy(true);
    try {
      await saveSolutionDraft(issueKey, latestSections.current);
      onDone('closed');
    } catch {
      setNotice({ appearance: 'error', code: 'MSG06' });
      setStep('form');
      setBusy(false);
      leaving.current = false;
    }
  };

  const rewrite = async () => {
    if (leaving.current) return;
    running.current?.abort();
    const controller = new AbortController();
    running.current = controller;
    setBusy(true);
    try {
      const result = await rewriteSolution(latestSections.current, { signal: controller.signal });
      if (controller.signal.aborted) return;
      setRewritten(normalize(result));
      setStep('rewrite');
      setNotice(null);
    } catch (failure) {
      if (controller.signal.aborted || failure?.name === 'AbortError') return;
      setNotice({ appearance: 'error', code: 'MSG68' });
    } finally {
      // An older rewrite must not clear a newer rewrite's spinner, or the draft-save state after Close.
      if (!controller.signal.aborted) {
        running.current = null;
        setBusy(false);
      }
    }
  };

  // Never on a resubmission: the issue has its own ticket then (AC-004.21).
  const suggested = resubmit ? null : (form?.suggested ?? null);

  const choose = (solution) => {
    setChosen(solution);
    setNotice(null);
    setStep('existing');
  };

  const accept = () => {
    updateSections(rewritten);
    setStep('form');
  };

  return (
    <ModalTransition>
      <Modal onClose={close} width="x-large">
        <ModalHeader>
          <ModalTitle>{step === 'rewrite' ? LABELS.rewriteTitle : `${LABELS.formTitle} · ${issueKey}`}</ModalTitle>
        </ModalHeader>
        <ModalBody>
          <Stack space="space.200">
            {feedback && step !== 'rewrite' && (
              <SectionMessage appearance="warning">
                <Text>{message(feedback.code, feedback.params)}</Text>
              </SectionMessage>
            )}
            {notice && (
              <SectionMessage appearance={notice.appearance}>
                <Text>{message(notice.code)}</Text>
              </SectionMessage>
            )}
            {fieldError && fieldError.field === null && (
              <ErrorMessage>{message(fieldError.code, fieldError.params)}</ErrorMessage>
            )}
            {busy && <Spinner label="loading" />}
            {step === 'rewrite' && <RewritePreview current={sections} rewritten={rewritten} />}
            {step === 'checks' && <CheckAnswer checks={checks} />}
            {step === 'existing' && (
              <Stack space="space.100">
                <SolutionLink solution={chosen} />
                <Text>{LABELS.confirmExisting}</Text>
              </Stack>
            )}
            {step === 'form' && suggested && (
              <Inline space="space.100" alignBlock="center" shouldWrap>
                <Button onClick={() => choose(suggested)} isDisabled={busy}>
                  {LABELS.solvedWithExisting}
                </Button>
                <Text>{suggested.title}</Text>
              </Inline>
            )}
            {step === 'form' &&
              SECTIONS.map(({ field, label, required }) => (
                <Stack key={field} space="space.050">
                  <Label labelFor={`solution-${field}`}>{required ? `${label} *` : label}</Label>
                  {/* Uncontrolled: a value sent back through the Forge bridge arrives late and undoes what a
                       Vietnamese input method rewrites (BUG-332). The boxes remount with the rewrite on Accept.
                       A box loses focus before a button gets its click, so onBlur passes along the latest text
                       even if the change event arrives late (BUG-626, BUG-633). Atlassian does not document
                       when Jira sends onChange. */}
                  <TextArea
                    id={`solution-${field}`}
                    defaultValue={sections[field]}
                    onChange={(event) => edit(field, event.target.value)}
                    onBlur={(event) => edit(field, event.target.value)}
                    isDisabled={busy}
                    isInvalid={fieldError?.field === field}
                    minimumRows={3}
                    resize="smart"
                  />
                  {fieldError?.field === field && (
                    <ErrorMessage>{message(fieldError.code, fieldError.params)}</ErrorMessage>
                  )}
                </Stack>
              ))}
          </Stack>
        </ModalBody>
        <ModalFooter>
          {step === 'form' && (
            <Inline space="space.100" shouldWrap>
              <Button onClick={rewrite} isDisabled={busy}>
                {LABELS.rewrite}
              </Button>
              <Button onClick={close} isDisabled={busy && !running.current}>
                {LABELS.close}
              </Button>
              <Button appearance="primary" onClick={finish} isDisabled={busy}>
                {LABELS.finish}
              </Button>
            </Inline>
          )}
          {step === 'checks' && (
            <Inline space="space.100" shouldWrap>
              <Button onClick={() => setStep('form')} isDisabled={busy}>
                {LABELS.back}
              </Button>
              {checks.merge?.canUse && !resubmit && (
                <Button onClick={() => solveWith(checks.merge)} isDisabled={busy}>
                  {LABELS.solvedWithThis}
                </Button>
              )}
              <Button appearance="primary" onClick={() => send(latestSections.current)} isDisabled={busy}>
                {LABELS.submitAnyway}
              </Button>
            </Inline>
          )}
          {step === 'existing' && (
            <Inline space="space.100" shouldWrap>
              <Button onClick={() => setStep('form')} isDisabled={busy}>
                {LABELS.back}
              </Button>
              <Button appearance="primary" onClick={() => solveWith(chosen)} isDisabled={busy}>
                {LABELS.solvedWithThis}
              </Button>
            </Inline>
          )}
          {step === 'rewrite' && (
            <ButtonGroup>
              <Button onClick={() => setStep('form')}>{LABELS.discard}</Button>
              <Button appearance="primary" onClick={accept}>
                {LABELS.accept}
              </Button>
            </ButtonGroup>
          )}
        </ModalFooter>
      </Modal>
    </ModalTransition>
  );
}

/** The title of a Solution and, when the site address is known, a link that opens it in T-Solve. */
function SolutionLink({ solution }) {
  return (
    <Inline space="space.100" shouldWrap>
      <Text weight="semibold">{solution.title}</Text>
      {solution.ticketUrl && (
        <Text>
          <Link href={solution.ticketUrl} openNewTab>
            {LABELS.openIt}
          </Link>
        </Text>
      )}
    </Inline>
  );
}

/** What the checks on Finish found: the very close Solution (AC-004.11) and the sensitive texts (AC-004.12). */
function CheckAnswer({ checks: { merge, findings, aiChecked } }) {
  return (
    <Stack space="space.200">
      {merge && (
        <SectionMessage appearance="information">
          <Text>{`Very close to ${merge.title} (${merge.similarity}%).`}</Text>
          {merge.ticketUrl && (
            <Text>
              <Link href={merge.ticketUrl} openNewTab>
                {LABELS.openIt}
              </Link>
            </Text>
          )}
        </SectionMessage>
      )}
      {findings.length > 0 && (
        <SectionMessage appearance="warning">
          <Text>{LABELS.sensitive}</Text>
          <List type="unordered">
            {findings.map((finding, index) => (
              // Two findings can read the same, so the position is part of the key.
              <ListItem key={`${index}-${finding.section}`}>{findingText(finding)}</ListItem>
            ))}
          </List>
        </SectionMessage>
      )}
      {!aiChecked && <Text>{LABELS.aiNotChecked}</Text>}
    </Stack>
  );
}

// One of the two columns of 4.2. Both ask for half of the row and give up the same share of the space between them, so
// they stay equal whatever their texts are (BUG-411). A word wider than the column (a long link) scrolls inside it
// instead of making it wider. UI Kit has no Grid component, only the type GridProps (BUG-623).
const columnStyle = xcss({ width: '50%', overflowX: 'auto' });

/** 4.2: the current and the rewritten Solution, section by section (AC-007.1). */
function RewritePreview({ current, rewritten }) {
  return (
    <Stack space="space.200">
      {SECTIONS.map(({ field, label }) => (
        <Stack key={field} space="space.050">
          <Text weight="semibold">{label}</Text>
          {/* Two equal columns, so Current and Rewritten line up in every section (BUG-411). */}
          <Inline space="space.200" alignBlock="start">
            <Box xcss={columnStyle}>
              <Stack space="space.025">
                <Text size="small" color="color.text.subtlest">
                  {LABELS.current}
                </Text>
                <Text>{current[field] || '—'}</Text>
              </Stack>
            </Box>
            <Box xcss={columnStyle}>
              <Stack space="space.025">
                <Text size="small" color="color.text.subtlest">
                  {LABELS.rewritten}
                </Text>
                <Text>{rewritten[field] || '—'}</Text>
              </Stack>
            </Box>
          </Inline>
        </Stack>
      ))}
    </Stack>
  );
}
