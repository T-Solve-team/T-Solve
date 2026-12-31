// The only place the Jira App talks to the T-Solve backend (jira-app/AGENTS.md rule 5). Calls go through the
// manifest's endpoint to the tsolve-backend remote; Forge adds the FIT. Nothing here logs: questions, answers, issue
// text and Solutions are personal text (AC-010.12, NF 3).
import { invokeRemote } from '@forge/bridge';
import { MOCK_DELAY_MS, mockAnswer } from './mockAnswers';
import { USE_MOCK } from './mode';
import { SECTIONS } from '../form/sections';

/** Per-call limit (AC-010.8, NF 2): the answer runs as a job, so no call waits for the AI. */
export const ASK_TIMEOUT_MS = 20000;

/** Ask and rewrite jobs share this cadence and total deadline (AC-010.3, AC-010.8, AC-007.1, AC-007.4). */
export const ASK_POLL_MS = 1500;
export const ASK_DEADLINE_MS = 75000;

/** The earlier turns sent with a question (AC-010.3). */
export const MAX_HISTORY = 10;

/** Waits before the 3 automatic retries of a Solution submission (AC-004.4). */
export const SUBMIT_RETRY_DELAYS_MS = [1000, 2000, 4000];

const QUESTIONS = '/api/v1/jira-app/questions';
const JIRA_APP = '/api/v1/jira-app';
const JSON_HEADERS = { 'Content-Type': 'application/json' };

/**
 * A failure shown as one SRS message. `status` is the HTTP status (0 when T-Solve could not be reached), `field`
 * the form field of a field error (MSG01), `params` the message's values.
 */
export class TsolveError extends Error {
  constructor(code, { status = 0, field = null, params = {} } = {}) {
    super(code);
    this.name = 'TsolveError';
    this.code = code;
    this.status = status;
    this.field = field;
    this.params = params;
  }

  /** T-Solve could not be reached or failed itself: worth another try (AC-004.4). A 4xx never is. */
  get retryable() {
    return this.status === 0 || this.status >= 500;
  }
}

const STATUSES = ['CONNECTED', 'SITE_NOT_CONNECTED', 'PROJECT_NOT_CONNECTED'];

/**
 * Whether the page can answer in this Jira project: `CONNECTED`, `SITE_NOT_CONNECTED` or `PROJECT_NOT_CONNECTED`
 * (AC-010.2, AC-010.14). No T-Solve sign-in is needed; an unknown answer counts as connected, as the question itself
 * is refused anyway (AC-010.11).
 */
export async function getEligibility(useMock = USE_MOCK) {
  if (useMock) {
    return { status: 'CONNECTED' };
  }
  const response = await call({ path: `${QUESTIONS}/eligibility`, method: 'GET' });
  const status = response.body?.status;
  return { status: STATUSES.includes(status) ? status : 'CONNECTED' };
}

/** "Solved" rates the last answer HELPFUL, "Not solved, create ticket" NOT_HELPFUL (AC-010.15). */
/** AC-010.20: links the conversation to the issues Jira's Create dialog returned; nothing without an issue. */
export async function linkConversationIssues(conversationId, issueIds, useMock = USE_MOCK) {
  if (useMock || issueIds.length === 0) {
    return;
  }
  await call({
    path: `${QUESTIONS}/conversations/${encodeURIComponent(conversationId)}/issues`,
    method: 'POST',
    headers: JSON_HEADERS,
    body: { issueIds },
  });
}

/** AC-015.16: the Ask T-Solve conversation the issue was created from, oldest first. */
export async function getAskLog(issueKey) {
  const response = await call({ path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/ask-log`, method: 'GET' });
  return response.body;
}

export async function rateAnswer(answerId, rating, useMock = USE_MOCK) {
  if (useMock || !answerId) {
    return;
  }
  await call({
    path: `${QUESTIONS}/${encodeURIComponent(answerId)}/rating`,
    method: 'PUT',
    headers: JSON_HEADERS,
    body: { rating },
  });
}

/**
 * The Knowledge Chatbot's answer `{answerId, outcome, text, citations}` to `question`, sent with the last 10 of the
 * earlier `{question, answer}` turns (AC-010.3, AC-010.4). The POST starts a job; only DONE returns its answer.
 */
export async function askQuestion(
  question,
  history = [],
  useMock = USE_MOCK,
  { signal, sleep = wait, now = Date.now, conversationId } = {},
) {
  if (useMock) {
    await new Promise((resolve) => setTimeout(resolve, MOCK_DELAY_MS));
    const answer = mockAnswer(question);
    if (!answer) {
      throw new TsolveError('MSG06');
    }
    return answer;
  }
  let job;
  try {
    // AC-010.3: the page's conversation id ties its answers to the issues created from it (AC-010.20).
    const body = { question, history: history.slice(-MAX_HISTORY), ...(conversationId ? { conversationId } : {}) };
    job = await pollJob(QUESTIONS, body, { signal, sleep, now });
  } catch (failure) {
    // Keep POST validation/eligibility errors. Every GET failure is already MSG06 in pollJob.
    if (failure.status === 404 || failure.status >= 500) {
      throw new TsolveError('MSG06', { status: failure.status });
    }
    throw failure;
  }
  if (!job.answer || typeof job.answer !== 'object') {
    throw new TsolveError('MSG06');
  }
  return job.answer;
}

/**
 * Start a job and return only its DONE result. Payload validation belongs to the caller. POST refusals are left
 * to the caller too; poll failures always use failCode, so eligibility errors cannot change a page mid-poll.
 */
async function pollJob(path, body, { signal, sleep = wait, now = Date.now, failCode = 'MSG06', jobsPath = path } = {}) {
  // Count from the POST, including its duration and all waits/calls. Each operation is bounded by the time left,
  // so a GET started near the deadline cannot extend the job by another 20 seconds.
  const deadline = now() + ASK_DEADLINE_MS;
  const remaining = () => {
    if (signal?.aborted) {
      throw abortError();
    }
    const ms = deadline - now();
    if (ms <= 0) {
      throw new TsolveError(failCode);
    }
    return ms;
  };
  const response = await call(
    { path, method: 'POST', headers: JSON_HEADERS, body },
    { signal, timeoutMs: remaining() },
  );
  remaining();
  const jobId = response.body?.jobId;
  if (typeof jobId !== 'string' || !jobId.trim()) {
    throw new TsolveError(failCode);
  }

  for (;;) {
    let job;
    try {
      await within(() => sleep(Math.min(ASK_POLL_MS, remaining()), signal), remaining(), signal);
      // remaining() is checked after the wait and before invoking Forge: no GET at or after the deadline.
      const poll = await call(
        { path: `${jobsPath}/${encodeURIComponent(jobId)}`, method: 'GET' },
        { signal, timeoutMs: remaining() },
      );
      remaining();
      job = poll.body;
    } catch (failure) {
      if (failure?.name === 'AbortError') throw failure;
      throw new TsolveError(failCode, { status: failure?.status });
    }
    if (job?.status === 'DONE') {
      return job;
    }
    // The job's own refusal (e.g. MSG08: the Project was deactivated meanwhile) keeps its code, as on the POST.
    if (job?.status === 'FAILED' && typeof job.code === 'string' && /^MSG\d+$/.test(job.code)) {
      throw new TsolveError(job.code);
    }
    if (job?.status !== 'PENDING') {
      throw new TsolveError(failCode);
    }
  }
}

/**
 * Whether the Solution Form may open for the issue and its content `{mayOpen, origin, sections, message}`; with
 * `resubmit`, the resubmission form of the viewer's ticket in Changes requested (AC-012.2). `automatic` says that the
 * app asks by itself, so an issue solved by T-Solve's suggestion opens no form (AC-001.6).
 */
export async function openSolutionForm(
  issueKey,
  { summary, description, resubmit = false, automatic = false },
) {
  const response = await call({
    path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/solution-form`,
    method: 'POST',
    headers: JSON_HEADERS,
    body: {
      summary,
      description,
      ...(resubmit && { resubmit: true }),
      ...(automatic && { automatic: true }),
    },
  });
  return response.body;
}

// After a retry, a resubmission answered 409 MSG06 may mean an earlier try got through: the panel tells (AC-012.4).
async function earlierResubmissionGotThrough(issueKey) {
  try {
    return (await getIssuePanel(issueKey))?.ticketStatus === 'PENDING_REVIEW';
  } catch {
    return false;
  }
}

/**
 * Finish: creates the issue's ticket `{id, ticketId, status}`. Retries 3 times when T-Solve cannot be
 * reached or fails, then gives MSG69 (AC-004.4). A 409 MSG31 after a retry means an earlier try got through; any other
 * 409 (MSG40: the Project is no longer active) is given back (BUG-233). With `resubmit` it puts the viewer's ticket in
 * Changes requested back into Pending review (AC-012.4); its 409 MSG06 (no longer resubmittable, AC-012.5) is given back
 * unless, after a retry, the panel shows the ticket already back in Pending review.
 */
export async function submitSolution(issueKey, { summary, sections, resubmit = false }, { sleep = wait } = {}) {
  const request = {
    path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/solution`,
    method: 'POST',
    headers: JSON_HEADERS,
    body: resubmit ? { summary, sections, resubmit: true } : { summary, sections },
  };
  for (let attempt = 0; ; attempt += 1) {
    try {
      return (await call(request)).body;
    } catch (failure) {
      if (attempt > 0 && failure.status === 409 && failure.code === 'MSG31' && !resubmit) {
        return { ticketId: issueKey, status: 'PENDING_REVIEW' };
      }
      if (
        attempt > 0 &&
        resubmit &&
        failure.status === 409 &&
        failure.code === 'MSG06' &&
        (await earlierResubmissionGotThrough(issueKey))
      ) {
        return { ticketId: issueKey, status: 'PENDING_REVIEW' };
      }
      if (!failure.retryable) {
        throw failure;
      }
      if (attempt === SUBMIT_RETRY_DELAYS_MS.length) {
        throw new TsolveError('MSG69', { status: failure.status });
      }
      await sleep(SUBMIT_RETRY_DELAYS_MS[attempt]);
    }
  }
}

/** Keeps the Draft when the form is closed (AC-005.1). */
export async function saveSolutionDraft(issueKey, sections) {
  await call({
    path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/solution-draft`,
    method: 'PUT',
    headers: JSON_HEADERS,
    body: sections,
  });
}

/** The AI rewrite of the five sections (AC-007.1); MSG68 when it fails (AC-007.4). */
export async function rewriteSolution(sections, { signal, sleep, now } = {}) {
  try {
    const job = await pollJob(`${JIRA_APP}/solution-rewrites`, sections, { signal, sleep, now, failCode: 'MSG68' });
    // Do not normalize an incomplete result into empty fields: Accept would silently erase the user's Solution.
    if (!SECTIONS.every(({ field }) => typeof job.sections?.[field] === 'string')) {
      throw new TsolveError('MSG68');
    }
    return job.sections;
  } catch (failure) {
    if (failure?.name === 'AbortError') throw failure;
    throw new TsolveError('MSG68', { status: failure?.status });
  }
}

/**
 * The checks before Finish submits: `{merge, findings, aiChecked}` (AC-004.11, AC-004.12). A failed or slow check never
 * blocks Finish, so it answers as if nothing was found (AC-004.13, AC-004.20); only an abort is thrown.
 */
export async function checkSolution(issueKey, { summary, sections }, { signal, sleep, now } = {}) {
  try {
    const job = await pollJob(
      `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/solution-checks`,
      { summary, sections },
      { signal, sleep, now, jobsPath: `${JIRA_APP}/solution-checks` },
    );
    return {
      merge: job.merge ?? null,
      findings: Array.isArray(job.findings) ? job.findings : [],
      aiChecked: job.aiChecked !== false,
    };
  } catch (failure) {
    if (failure?.name === 'AbortError') throw failure;
    return { merge: null, findings: [], aiChecked: true };
  }
}

/** Records that an existing Solution solved the issue; the server deletes the viewer's Draft (AC-004.14). */
export async function useExistingSolution(issueKey, solutionId) {
  await call({
    path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/solution-use`,
    method: 'POST',
    headers: JSON_HEADERS,
    body: { solutionId },
  });
}

/** What the Issue Panel shows `{linked, ticketStatus, hasDraft, mayOpenForm}` (STORY-001, STORY-008). */
export async function getIssuePanel(issueKey) {
  const response = await call({ path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/panel`, method: 'GET' });
  return response.body;
}

/** The Reporter's answer is single-use. Return the panel message without retrying the POST (AC-016.2, AC-016.3). */
export async function answerSuggestion(issueKey, answer) {
  try {
    const response = await call({
      path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/suggestion-answer`,
      method: 'POST',
      headers: JSON_HEADERS,
      body: { answer },
    });
    const code = response.body?.code;
    return code === 'MSG82' || code === 'MSG83' ? code : 'MSG06';
  } catch (failure) {
    return failure.code === 'MSG08' ? 'MSG08' : 'MSG06';
  }
}

/** Decides the Possible duplicate; null when done, else the message code to show (AC-015.22 to AC-015.24). */
export async function decideDuplicate(issueKey, decision) {
  try {
    await call({
      path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/duplicate`,
      method: 'POST',
      headers: JSON_HEADERS,
      body: { decision },
    });
    return null;
  } catch (failure) {
    return failure.code === 'MSG08' ? 'MSG08' : 'MSG06';
  }
}

/** A Project Manager's change request on the viewer's ticket as `{code, params}` (MSG64), or null (AC-008.7). */
export async function getReviewFeedback(issueKey) {
  const response = await call({
    path: `${JIRA_APP}/issues/${encodeURIComponent(issueKey)}/review-feedback`,
    method: 'GET',
  });
  return response.body?.feedback ?? null;
}

function abortError() {
  return Object.assign(new Error('Aborted'), { name: 'AbortError' });
}

/** Abort the poll wait as well as the remote call; leaving the page never starts another GET. */
function wait(ms, signal) {
  return new Promise((resolve, reject) => {
    const cleanup = () => {
      clearTimeout(timer);
      signal?.removeEventListener('abort', abort);
    };
    const abort = () => {
      cleanup();
      reject(abortError());
    };
    const timer = setTimeout(() => {
      cleanup();
      resolve();
    }, ms);
    if (signal?.aborted) {
      abort();
    } else {
      signal?.addEventListener('abort', abort, { once: true });
    }
  });
}

/** Race an operation against its limit and cancellation, releasing listeners/timers on every exit path. */
async function within(operation, timeoutMs, signal) {
  if (signal?.aborted) {
    throw abortError();
  }
  if (timeoutMs <= 0) {
    throw new TsolveError('MSG06');
  }
  let timer;
  let abort;
  const stopped = new Promise((_, reject) => {
    timer = setTimeout(() => reject(new TsolveError('MSG06')), timeoutMs);
    abort = () => reject(abortError());
    signal?.addEventListener('abort', abort, { once: true });
  });
  try {
    return await Promise.race([operation(), stopped]);
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener('abort', abort);
  }
}

async function call(request, { signal, timeoutMs = ASK_TIMEOUT_MS } = {}) {
  let response;
  try {
    // Forge does not accept our AbortSignal: stop awaiting its result, and discard any late response.
    response = await within(() => invokeRemote(request), Math.min(timeoutMs, ASK_TIMEOUT_MS), signal);
  } catch (failure) {
    // A Forge rejection (network, timeout, 401, a non-JSON error body) carries no message code.
    throw failure instanceof TsolveError || failure?.name === 'AbortError' ? failure : new TsolveError('MSG06');
  }
  if (response.status >= 200 && response.status < 300) {
    return response;
  }
  throw errorOf(response);
}

// A refusal keeps its SRS code (MSG01, MSG02, MSG08, MSG62, MSG68 …); anything else is MSG06.
function errorOf(response) {
  const body = response.body ?? {};
  const known = typeof body.code === 'string' && /^MSG\d+$/.test(body.code);
  const keep = known && (response.status < 500 || body.code === 'MSG68');
  return new TsolveError(keep ? body.code : 'MSG06', {
    status: response.status,
    field: body.fieldErrors?.[0]?.field ?? body.field ?? null,
    params: body.params ?? {},
  });
}
