import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { ReviewTicketDetail, TicketVersionSummary } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { renderApp } from '@/test/render';

const V1_ID = '00000000-0037-4000-8000-000000000201';
const V2_ID = '00000000-0037-4000-8000-000000000202';
const V3_ID = '00000000-0037-4000-8000-000000000203';
const PROJECT_ID = '00000000-0000-4000-8000-000000000101';
const TIMEOUT = { timeout: 5000 };

const VERSIONS: TicketVersionSummary[] = [
  {
    ticketId: V1_ID,
    version: 1,
    status: 'UNPUBLISHED',
    writer: 'Alice Writer',
    createdAt: '2026-10-01T08:00:00Z',
  },
  {
    ticketId: V2_ID,
    version: 2,
    status: 'UNPUBLISHED',
    writer: 'Lan Manager',
    createdAt: '2026-11-01T08:00:00Z',
  },
  {
    ticketId: V3_ID,
    version: 3,
    status: 'PUBLISHED',
    writer: 'Bob Updater',
    createdAt: '2026-12-01T08:00:00Z',
  },
];

function detailFor(
  ticketId: string,
  version: number,
  solution: ReviewTicketDetail['solution'],
  versions: TicketVersionSummary[],
): ReviewTicketDetail {
  return {
    ticketId,
    sourceTicketId: 'CMP-201',
    title: 'Login restored',
    description: 'Description',
    project: { projectId: PROJECT_ID, name: 'ITSUP' },
    department: { id: PROJECT_ID, name: 'IT Support' },
    source: version === 1 ? 'SOLUTION_FORM' : 'UPDATE',
    status: version === versions.length ? 'PUBLISHED' : 'UNPUBLISHED',
    authorId: null,
    authorName: versions[version - 1]?.writer ?? null,
    resolvedDate: '2026-12-01',
    sourceLink: null,
    reviewDueDate: null,
    solution,
    evidence: [],
    lastReviewComment: null,
    useCount: 0,
    canDecide: false,
    version,
    replacesTicketId: version > 1 ? (versions[version - 2]?.ticketId ?? null) : null,
    replacedByTicketId: version < versions.length ? (versions[version]?.ticketId ?? null) : null,
    versions,
  };
}

function mockChain(versions: TicketVersionSummary[]) {
  const details: Record<string, ReviewTicketDetail> = {
    [V1_ID]: detailFor(
      V1_ID,
      1,
      {
        symptoms: 'Users see 401 on login',
        rootCause: 'Old token expired',
        resolutionSteps: 'Refresh the auth token',
        workaround: null,
        scope: 'Web clients',
      },
      versions,
    ),
    [V2_ID]: detailFor(
      V2_ID,
      2,
      {
        symptoms: 'Users see 401 on login',
        rootCause: 'Signing key expired',
        resolutionSteps: 'Rotate the signing key',
        workaround: 'Re-login once',
        scope: 'Web clients',
      },
      versions,
    ),
    [V3_ID]: detailFor(
      V3_ID,
      3,
      {
        symptoms: 'Users see 401 on login',
        rootCause: 'Signing key rotated without cache flush',
        resolutionSteps: 'Rotate the signing key and flush cache',
        workaround: 'Re-login once',
        scope: 'Web and mobile clients',
      },
      versions,
    ),
  };

  server.use(
    http.get('*/api/v1/tickets/:ticketId', ({ params }) => {
      const ticket = details[String(params.ticketId)];
      return ticket ? HttpResponse.json(ticket) : new HttpResponse(null, { status: 404 });
    }),
  );
}

/** Picks `label` in the select named `name`; antd's role="option" nodes are hidden a11y copies, so click the visible item. */
async function chooseVersion(
  user: ReturnType<typeof userEvent.setup>,
  card: HTMLElement,
  name: string,
  label: string,
) {
  await user.click(within(card).getByRole('combobox', { name }));
  // A dropdown that was just closed stays in the DOM while it animates out; use the open one.
  const option = await waitFor(() => {
    const el = document.querySelector(
      `.ant-select-dropdown:not(.ant-select-dropdown-hidden):not(.ant-slide-up-leave) .ant-select-item-option[title="${label}"]`,
    );
    if (!(el instanceof HTMLElement)) throw new Error(`no option ${label}`);
    return el;
  });
  await user.click(option);
}

describe('VersionList and VersionCompare', () => {
  it('AC-013.15 lists versions and shows side-by-side Solution diff with changed text marked', async () => {
    const user = userEvent.setup();
    mockChain(VERSIONS);
    renderApp(`/tickets/${V3_ID}`, { role: 'PROJECT_MANAGER' });

    const versionsHeading = await screen.findByText('Versions', {}, TIMEOUT);
    const card = versionsHeading.closest('.ant-card');
    expect(card).toBeInstanceOf(HTMLElement);
    if (!(card instanceof HTMLElement)) return;

    // Version list shows every visible version oldest first with links to other versions.
    expect(within(card).getByRole('link', { name: 'Version 1' })).toHaveAttribute(
      'href',
      `/tickets/${V1_ID}`,
    );
    expect(within(card).getByRole('link', { name: 'Version 2' })).toHaveAttribute(
      'href',
      `/tickets/${V2_ID}`,
    );
    expect(within(card).getByText('Alice Writer')).toBeInTheDocument();
    expect(within(card).getByText('Lan Manager')).toBeInTheDocument();
    expect(within(card).getByText('Bob Updater')).toBeInTheDocument();

    // Default comparison compares v2 (replacesTicketId) against v3 (current): changed words are marked.
    expect(within(card).queryByTestId('version-compare')).toBeNull();
    fireEvent.click(within(card).getByRole('button', { name: 'Compare versions' }));
    const compare = await within(card).findByTestId('version-compare', {}, TIMEOUT);
    await waitFor(() => expect(compare.querySelector('del')).not.toBeNull(), TIMEOUT);
    const removedBefore = compare.querySelectorAll('del');
    const addedBefore = compare.querySelectorAll('ins');
    expect(Array.from(removedBefore).map((el) => el.textContent?.trim())).toContain('expired');
    expect(Array.from(addedBefore).map((el) => el.textContent?.trim())).toContain(
      'and flush cache',
    );

    // Choosing Version 1 as the base version updates the side-by-side diff to v1 vs v3.
    await chooseVersion(user, card, 'Base version', 'Version 1');

    await waitFor(() => {
      expect(compare).toHaveTextContent('Old token expired');
    }, TIMEOUT);
    const removedAfter = Array.from(compare.querySelectorAll('del')).map((el) =>
      el.textContent?.trim(),
    );
    expect(removedAfter).toContain('Old');
    expect(removedAfter).toContain('token');
    expect(removedAfter).toContain('Refresh');

    // A version that fails to load shows its error with Try again, on either side; retrying after it recovers
    // shows the diff again.
    let v2Fails = true;
    server.use(
      http.get('*/api/v1/tickets/:ticketId', ({ params }) =>
        params.ticketId === V2_ID && v2Fails ? problem(500, 'MSG06') : undefined,
      ),
    );
    const retry = async () => {
      const button = await within(card).findByRole('button', { name: 'Try again' }, TIMEOUT);
      await waitFor(() => expect(within(card).queryByText('Loading ...')).not.toBeInTheDocument());
      await user.click(button);
    };
    await chooseVersion(user, card, 'Base version', 'Version 2');
    await retry();
    expect(await within(card).findByRole('button', { name: 'Try again' }, TIMEOUT)).toBeEnabled();
    await chooseVersion(user, card, 'Base version', 'Version 1');
    await waitFor(() => expect(compare).toHaveTextContent('Old token expired'), TIMEOUT);

    await chooseVersion(user, card, 'Compared version', 'Version 2');
    await retry();
    v2Fails = false;
    await retry();
    await waitFor(() => expect(compare).toHaveTextContent('Signing key expired'), TIMEOUT);

    // A section that the compared version leaves empty shows a dash.
    await chooseVersion(user, card, 'Base version', 'Version 2');
    await chooseVersion(user, card, 'Compared version', 'Version 1');
    await waitFor(() => expect(compare).toHaveTextContent('Refresh the auth token'), TIMEOUT);
    expect(within(compare).getByText('Workaround').closest('.ant-flex')).toHaveTextContent(
      'WorkaroundRe-login once—',
    );
  });

  it('AC-013.15 hides the Versions section when only one version is visible', async () => {
    mockChain(VERSIONS.slice(0, 1));
    renderApp(`/tickets/${V1_ID}`, { role: 'TICKET_RESOLVER' });

    await screen.findByText('Refresh the auth token', {}, TIMEOUT);
    expect(screen.queryByText('Versions')).not.toBeInTheDocument();
  });
});
